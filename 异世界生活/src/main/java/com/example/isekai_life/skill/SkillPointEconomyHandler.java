package com.example.isekai_life.skill;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 技能点经济的服务端入口：里程碑发点 + Boss 掉卷轴。
 *
 * <p>判定全部在 {@link SkillPointEconomy}（纯函数，可被 selfCheck 跑），这里只做 MC 侧的三件事：
 * 读等级、写点数、把结果说给玩家听 / 生成掉落物。</p>
 *
 * <h2>为什么在两个事件上都收（LevelChange + PlayerLoggedIn）</h2>
 * <ul>
 *   <li>{@code PlayerXpEvent.LevelChange} 覆盖正常游玩：升级瞬间就到账，界面上的点数立刻能花；</li>
 *   <li>{@code PlayerLoggedInEvent} 覆盖「等级是离线时变的」与「老档升级后第一次进来」：
 *       里程碑判定是增量式的（见 {@link SkillPointEconomy#milestoneGain}），重登补发不会重复。</li>
 * </ul>
 * 只挂 LevelChange 会漏掉老档（他们已经 30 级，永远触发不到升级事件）；只挂登录会漏掉
 * 「在线升到 15 级 → 想立刻点技能」的即时感。
 *
 * <h2>为什么死亡丢计数是最严重的坑</h2>
 * 里程碑与卷轴计数存在 ForgeData 上，而 ForgeData <b>不会</b>随死亡克隆自动复制。
 * 一旦忘了复制：玩家死一次，{@code milestone_granted} 归零 → 下次升级重复发点，
 * 等于「死亡可以刷技能点」。所以 {@code PlayerData.copyFrom} 必须一并复制这两个键。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SkillPointEconomyHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/skill-economy");

    private SkillPointEconomyHandler() {
    }

    /** 升级：到达 15 / 30 / 45 时补发里程碑点数。 */
    @SubscribeEvent
    public static void onLevelChange(PlayerXpEvent.LevelChange event) {
        grantMilestones(event.getEntity());
    }

    /** 登录：老档补发 + 离线跨级补发（幂等，重复调用增量为 0）。 */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlayerData.ensureInitialised(player);
            SkillTreeData.ensureDefaults(player);
            grantMilestones(player);
        }
    }

    /**
     * 结算里程碑。已有额度时什么都不做（每 tick 被调也不会产生额外开销）。
     *
     * <p>只处理 {@link ServerPlayer}：客户端玩家没有权威数据，写进去会被下一次同步覆盖，
     * 还会出现「本地显示有 3 点、服务端只有 1 点」的错位。</p>
     */
    private static void grantMilestones(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.level().isClientSide) {
            return;
        }
        int granted = PlayerData.getMilestoneGranted(serverPlayer);
        int gain = SkillPointEconomy.milestoneGain(serverPlayer.experienceLevel, granted,
                Config.MAX_MILESTONE_POINTS.get());
        if (gain <= 0) {
            return;
        }
        SkillTreeData.ensureDefaults(serverPlayer);
        int before = SkillTreeData.points(serverPlayer);
        SkillTreeData.setPoints(serverPlayer, before + gain);
        PlayerData.setMilestoneGranted(serverPlayer, granted + gain);
        SkillTreeHandler.sync(serverPlayer);
        serverPlayer.displayClientMessage(
                Component.translatable("isekai.message.skill_milestone_gain", gain), true);
        LOGGER.info("[skill] 里程碑发点 player={} level={} granted {}->{} points {}->{}",
                serverPlayer.getGameProfile().getName(), serverPlayer.experienceLevel,
                granted, granted + gain, before, before + gain);
    }

    /**
     * Boss 被玩家击杀时掉落 1 张技能点卷轴（受 {@code BOSS_DROPS_SKILL_SCROLL} 开关控制）。
     *
     * <p>Boss 口径与刺客处决完全一致：末影龙 / 凋灵，或最大生命 ≥ 100
     * （{@code AssassinRules.BOSS_HEALTH_THRESHOLD}）。用同一口径才不会出现
     * 「处决当 Boss 打、掉落却不算 Boss」的分叉。</p>
     *
     * <p>只认 {@link ServerPlayer} 击杀：掉落是奖励「玩家打死了 Boss」，被陷阱/生物打死不掉。</p>
     */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!Config.BOSS_DROPS_SKILL_SCROLL.get()) {
            return;
        }
        LivingEntity dead = event.getEntity();
        if (dead == null || dead.level().isClientSide || !isBoss(dead)) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)) {
            return;
        }
        ItemStack drop = new ItemStack(ModItems.SKILL_POINT_SCROLL.get());
        // spawnAtLocation 而不是塞背包：Boss 在哪死就掉在哪，玩家要自己去捡
        dead.spawnAtLocation(drop);
        LOGGER.info("[skill] Boss 掉落技能点卷轴：boss={} killer={}",
                dead.getType().toString(), killer.getGameProfile().getName());
    }

    /** Boss 判定（与 {@code AssassinRules.isBoss} 同一口径）。 */
    private static boolean isBoss(LivingEntity entity) {
        return entity instanceof EnderDragon
                || entity instanceof WitherBoss
                || AssassinRules.isBossByHealth(entity.getMaxHealth());
    }
}
