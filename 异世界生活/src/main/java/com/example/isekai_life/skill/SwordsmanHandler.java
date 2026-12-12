package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 剑士「盾卫流派」与「盾牌反击」的运行时逻辑。
 *
 * <h2>挑衅（盾卫流派）</h2>
 * 每 {@link SwordsmanEffects#TAUNT_REFRESH_TICKS} tick 扫一次周围的 {@link Enemy}，
 * 把「目标不是你」的改成你。只改 {@code Mob#setTarget}，不碰阵营、不碰 AI 其它字段。
 *
 * <p>为什么不每 tick 扫：16 格内的实体查询是 O(实体数)，每 tick 对每个剑士都做一次没必要；
 * 0.5 秒一次足够让怪在接近过程中就锁定你。</p>
 *
 * <h2>盾牌反击</h2>
 * 判定链是三步，缺一不可：
 * <ol>
 *   <li><b>受伤</b>：{@link LivingDamageEvent}（护甲/吸收之后的最终伤害）里记下
 *       「受伤前血量 + 最终伤害 + 来源」；只记<b>防御形态</b>（举盾或用 EF 招架）下的伤害；</li>
 *   <li><b>按攻击</b>：{@link AttackEntityEvent}（原版路径）与「剑士造成伤害」
 *       （{@link LivingHurtEvent}，覆盖 EF 的攻击通道）任一触发都算；</li>
 *   <li><b>0.5 秒内</b>：超出 {@link SwordsmanEffects#COUNTER_WINDOW_TICKS} 就作废。</li>
 * </ol>
 *
 * <p>⚠ 为什么「使该伤害无效」用<b>回血</b>而不是取消事件：受伤时还不知道玩家会不会按攻击，
 * 事件早就过去了。回血到受伤前的那一刻，等价于这一下没打中；比「先取消再补算」稳，
 * 也不会让伤害数字/击退/音效消失（玩家看得见自己挨了一下、然后弹回去）。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SwordsmanHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/swordsman");

    /** 待反击的伤害：玩家 UUID → 记录。 */
    private static final Map<UUID, PendingCounter> PENDING = new HashMap<>();

    /** 上一次挑衅扫描的刻。 */
    private static final Map<UUID, Long> LAST_TAUNT = new HashMap<>();

    /**
     * 一次待反击的伤害。
     *
     * <p>⚠ 只存攻击者的<b>实体 id</b>，不存 {@link Entity} 引用：这张表会一直留到反击窗口过期
     * 或玩家登出，存强引用等于把「已经离开世界的目标」钉在内存里（目标换维度 / 被卸载后
     * 也不会被回收）。结算时按 id 从玩家所在世界重取，取不到就当作源已消失，只回血不反弹。</p>
     */
    private record PendingCounter(long hurtTick, float healthBefore, float amount, int sourceEntityId) {
    }

    private SwordsmanHandler() {
    }

    private static boolean isSwordsman(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.SWORDSMAN;
    }

    private static Set<String> learned(ServerPlayer player) {
        return SkillTreeData.learned(player);
    }

    // ------------------------------------------------------------------
    // 每 tick：挑衅
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (!isSwordsman(player) || !SwordsmanEffects.hasShieldGuard(learned(player))) {
            LAST_TAUNT.remove(player.getUUID());
            PENDING.remove(player.getUUID());
            return;
        }
        long now = player.level().getGameTime();
        Long last = LAST_TAUNT.get(player.getUUID());
        // now < last = 换了存档（getGameTime 每个存档独立，新存档从 0 起）。
        // 那种情况下差值恒为负，「等够 TAUNT_REFRESH_TICKS」永远不成立 → 挑衅长期失效，
        // 所以时间戳「比现在还晚」也要当作过期，直接覆盖。
        if (last != null && now >= last && now - last < SwordsmanEffects.TAUNT_REFRESH_TICKS) {
            return;
        }
        LAST_TAUNT.put(player.getUUID(), now);
        tauntNearby(player);
    }

    private static void tauntNearby(ServerPlayer player) {
        List<Mob> mobs = player.level().getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(SwordsmanEffects.TAUNT_RADIUS));
        int pulled = 0;
        for (Mob mob : mobs) {
            if (!(mob instanceof Enemy) || !mob.isAlive() || mob.isRemoved()) {
                continue;
            }
            if (SwordsmanEffects.shouldTaunt(true, mob.getTarget() == player)) {
                mob.setTarget(player);
                pulled++;
            }
        }
        if (pulled > 0) {
            LOGGER.info("[swordsman] 挑衅 player={} pulled={}",
                    player.getGameProfile().getName(), pulled);
        }
    }

    // ------------------------------------------------------------------
    // 盾牌反击
    // ------------------------------------------------------------------

    /**
     * 记录一次「防御形态下挨的伤害」。
     *
     * <p>用 {@code LivingDamageEvent}：{@code amount} 已经过护甲与吸收盾，是玩家血条上真正掉的那一截；
     * {@code entity.getHealth()} 在这一刻还是受伤前的值，正好一起存下来当还原目标。</p>
     */
    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || !isSwordsman(player)) {
            return;
        }
        if (!SwordsmanEffects.hasShieldCounter(learned(player))) {
            return;
        }
        if (!isGuarding(player)) {
            return;
        }
        if (event.getAmount() <= 0.0F) {
            return;
        }
        Entity source = event.getSource().getEntity();
        PENDING.put(player.getUUID(), new PendingCounter(
                player.level().getGameTime(), player.getHealth(), event.getAmount(),
                source == null ? -1 : source.getId()));
    }

    /** 原版攻击通道：按攻击键命中实体。 */
    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            tryCounter(player);
        }
    }

    /** EF 的攻击通道不一定走 {@link AttackEntityEvent}，所以「造成伤害」也算按了攻击。 */
    @SubscribeEvent
    public static void onDealDamage(LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player
                && player != event.getEntity()
                && !player.level().isClientSide) {
            tryCounter(player);
        }
    }

    private static void tryCounter(ServerPlayer player) {
        PendingCounter pending = PENDING.get(player.getUUID());
        if (pending == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (!SwordsmanEffects.withinCounterWindow(pending.hurtTick(), now)) {
            PENDING.remove(player.getUUID());
            return;
        }
        PENDING.remove(player.getUUID());
        if (!player.isAlive()) {
            return;
        }

        player.setHealth(Math.min(player.getMaxHealth(), pending.healthBefore()));

        // 按 id 重取：取不到（已卸载 / 换了维度 / 早已消失）就是没有反弹目标
        Entity source = pending.sourceEntityId() < 0
                ? null : player.level().getEntity(pending.sourceEntityId());
        double reflected = SwordsmanEffects.reflectedDamage(pending.amount());
        if (source instanceof LivingEntity living && living != player && living.isAlive()) {
            living.hurt(player.damageSources().playerAttack(player), (float) reflected);
        }
        player.displayClientMessage(
                Component.translatable("isekai.message.shield_counter", (int) Math.ceil(reflected)), true);
        LOGGER.info("[swordsman] 盾牌反击 player={} negated={} reflected={} source={}",
                player.getGameProfile().getName(), pending.amount(), reflected,
                source == null ? "无" : source.getType());
    }

    /** 防御形态：原版举盾，或 EF 的招架/防御姿态。 */
    private static boolean isGuarding(ServerPlayer player) {
        return player.isBlocking() || EpicFightBridge.isGuarding(player);
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    public static void reapplySkills(ServerPlayer player) {
        if (!isSwordsman(player) || !SwordsmanEffects.isActive(learned(player))) {
            PENDING.remove(player.getUUID());
            LAST_TAUNT.remove(player.getUUID());
        }
    }

    /** 清掉这名玩家在剑士侧留下的全部运行时状态（登出时调用）。 */
    public static void clearPlayer(UUID id) {
        PENDING.remove(id);
        LAST_TAUNT.remove(id);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // gameTime 按存档独立：留到下一个存档里就是「还剩几小时的冷却 / 很久没扫过的表」
        PENDING.clear();
        LAST_TAUNT.clear();
    }

    public static String statusLine(ServerPlayer player) {
        PendingCounter pending = PENDING.get(player.getUUID());
        long now = player.level().getGameTime();
        return String.format("guard=%s counter=%s pending=%s",
                SwordsmanEffects.hasShieldGuard(learned(player)),
                SwordsmanEffects.hasShieldCounter(learned(player)),
                pending == null ? "-"
                        : (now - pending.hurtTick()) + "t/" + pending.amount());
    }
}
