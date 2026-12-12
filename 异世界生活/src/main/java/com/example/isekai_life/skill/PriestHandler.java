package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

import java.util.UUID;

/**
 * 牧师两条流派的运行时逻辑。
 *
 * <p>法术侧的入口全部在 {@code compat.ArsNouveauListener}（新生魔艺的事件，没装就不加载）。
 * 这个类只做两件与第三方无关的事：</p>
 * <ol>
 *   <li><b>治疗强化</b>：新生魔艺的治疗部件内部调 {@code LivingEntity#heal(float)}，而 Forge 的
 *       {@link LivingHealEvent} 正好在那一步派发。所以「治愈流派治疗 +50%」的落点是：
 *       监听器在效果结算前把目标<b>标记</b>一下，这里在治疗事件里按倍率放大，然后清掉标记。</li>
 *   <li><b>状态查询</b>：给命令与其它模块一个统一入口，判断「这名玩家是不是某条流派的牧师」。</li>
 * </ol>
 *
 * <p>⚠ 为什么不在标记里传具体倍率：倍率是常量（1.5），传值等于把 {@link PriestEffects}
 * 的口径复制到第二个地方；将来调数值时两处必有一处漏改。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PriestHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/priest");

    /** 待放大的治疗：目标 UUID → 标记过期的游戏刻。 */
    private static final Map<UUID, Long> HEAL_BOOST = new HashMap<>();

    /** 标记有效期（tick）：一次效果结算内的治疗都在同一 tick，留 2 tick 余量防止事件顺序抖动。 */
    private static final int BOOST_TTL_TICKS = 2;

    private PriestHandler() {
    }

    public static PriestEffects.School school(ServerPlayer player) {
        if (PlayerData.getOath(player) != BloodOath.PRIEST) {
            return PriestEffects.School.NONE;
        }
        return PriestEffects.school(SkillTreeData.learned(player));
    }

    public static boolean hasSchool(ServerPlayer player) {
        return school(player) != PriestEffects.School.NONE;
    }

    /** 由新生魔艺监听器在治疗部件结算前调用（只有治愈流派会走到这里）。 */
    public static void markHealBoost(LivingEntity target) {
        if (target == null) {
            return;
        }
        HEAL_BOOST.put(target.getUUID(), target.level().getGameTime() + BOOST_TTL_TICKS);
    }

    /**
     * 治疗落地前放大。只放大被标记过的目标、只放大一次。
     *
     * <p>同一次结算里一个目标可能被治多次（AoE + 增幅），每次都放大才是对的口径——
     * 但标记只留 2 tick，所以不会把玩家十秒后喝的治疗药水也一起放大。</p>
     */
    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        // 客户端同样会收到 LivingHealEvent，而 HEAL_BOOST 只在服务端写入；
        // 单人存档里客户端与服务端同进程、共用这份静态表，不早退就会在客户端再放大一次。
        if (entity.level().isClientSide) {
            return;
        }
        Long expire = HEAL_BOOST.get(entity.getUUID());
        if (expire == null) {
            return;
        }
        long now = entity.level().getGameTime();
        if (now > expire) {
            HEAL_BOOST.remove(entity.getUUID());
            return;
        }
        float before = event.getAmount();
        event.setAmount((float) PriestEffects.healedAmountForHealingSchool(before));
        LOGGER.info("[priest] 治疗强化 target={} {} -> {}",
                entity.getName().getString(), before, event.getAmount());
    }

    /**
     * 技能树变化后重算：这名玩家自己没流派了，就只摘掉他自己的待放大标记。
     *
     * <p>⚠ 不要 {@code clear()} 整张表：{@code HEAL_BOOST} 的键是<b>被治疗目标</b>，
     * 表里可能有别的牧师队友刚在同一个 tick 打上的 2-tick 标记，清全表会让队友
     * 这一次的治疗强化悄悄失效（只在同一 tick 内洗点时出现，极难复现）。</p>
     */
    public static void reapplySkills(ServerPlayer player) {
        if (!hasSchool(player)) {
            HEAL_BOOST.remove(player.getUUID());
        }
    }

    /** 清掉这个 UUID 的待放大标记（登出时调用）。 */
    public static void clearPlayer(UUID id) {
        HEAL_BOOST.remove(id);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // 标记里的到期刻来自 getGameTime()，跨存档没有意义
        HEAL_BOOST.clear();
    }

    public static String statusLine(ServerPlayer player) {
        return String.format("school=%s pendingHealBoosts=%d",
                school(player), HEAL_BOOST.size());
    }
}
