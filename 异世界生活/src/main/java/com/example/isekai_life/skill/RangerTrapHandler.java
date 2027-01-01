package com.example.isekai_life.skill;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RangerTrapPacket;
import com.example.isekai_life.network.SyncRangerPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 游侠 P2-2「陷阱大师」：选择 / 布置 / 巡检 / 结算五种陷阱。
 *
 * 可视化实体跟随服务端记录创建和移除，不参与触发与伤害判定。
 *
 * <h2>为什么巡检每 4 tick 而不是每 tick</h2>
 * 触发判定要遍历每个陷阱周围的实体，全服每秒多跑 15 次世界查询（{@code getEntitiesOfClass}
 * 会翻区块实体表）。4 tick = 200ms 的判定间隔，对 60 秒存续、1.6 格半径的触发点来说已经足够——
 * 以玩家 4.3 格/秒的走速，200ms 只走 0.86 格，不可能「穿过」陷阱。</p>
 *
 * <p>⚠ 但 200ms 足够让伤害与无敌帧打架，所以每种陷阱在打伤害前都清 {@code invulnerableTime}
 * （见 {@link #bearTrap} 注释）。</p>
 *
 * <h2>为什么用 ServerTickEvent 而不是复用 RangerHandler 的 PlayerTickEvent</h2>
 * 统一巡检各维度，主人登出时清除其陷阱。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RangerTrapHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/ranger_trap");

    /** 共享冷却：15s。实际值还要乘 {@link Config#GLOBAL_SKILL_COOLDOWN_MULTIPLIER}。 */
    public static final int TRAP_COOLDOWN_TICKS = 300;

    /** 场上共存上限：每个玩家 2 枚，超出时移除<b>该玩家最早部署</b>的那一枚。 */
    public static final int MAX_ACTIVE_TRAPS = 2;

    /** 存续时间：60s。 */
    public static final int TRAP_LIFETIME_TICKS = 1200;

    public static final float TRAP_BASE_DAMAGE = 8.0F;

    /** 触发半径：1.6 格。 */
    public static final double TRAP_TRIGGER_RADIUS = 1.6D;

    /** 震荡 / 荆棘的范围半径：4 格。 */
    public static final double TRAP_AOE_RADIUS = 4.0D;

    /** 误导陷阱的转火半径：8 格。 */
    public static final double MISDIRECT_RADIUS = 8.0D;

    /** 误导转火的强制维持时长：5s。 */
    public static final int MISDIRECT_FORCE_TICKS = 100;

    /** 狩猎陷阱易伤倍率：普通目标 150%，Boss 125%（任务卡口径）。 */
    public static final float HUNTING_VULN_MULTIPLIER = 1.5F;

    /** 狩猎陷阱易伤倍率（Boss）。 */
    public static final float HUNTING_VULN_MULTIPLIER_BOSS = 1.25F;

    /**
     * 注册网络包处理器。
     *
     * <p>放在 {@code static {}} 里而不是 init 方法：{@code @Mod.EventBusSubscriber} 的类会被 Forge
     * 在事件总线上扫描并加载，静态初始化随之触发，不需要再让别的类来调一个 init ——
     * 那样 Wave 1 的类就得反过来 import Wave 2，依赖方向会拧成环。</p>
     */
    static {
        RangerTrapPacket.registerHandler(RangerTrapHandler::handlePacket);
    }

    /** 玩家当前选中的陷阱（客户端轮盘滚动的结果缓存；登出即丢，客户端也有默认值）。 */
    private static final Map<UUID, RangerTrapType> SELECTED_TRAP = new HashMap<>();

    /** 共享冷却到期刻。 */
    private static final Map<UUID, Long> COOLDOWN_UNTIL = new HashMap<>();

    /** 全场活跃陷阱（按部署顺序追加，顺序即「谁是最早的那枚」）。 */
    private static final List<ActiveTrap> ACTIVE_TRAPS = new ArrayList<>();

    /** 误导陷阱的强制转火记录：被误导的怪 UUID → （目标 UUID, 维持到哪一 tick）。 */
    private static final Map<UUID, ForcedTarget> FORCED_TARGETS = new HashMap<>();

    /**
     * 一枚活跃陷阱及其可视化代理。
     *
     * @param owner      布置者（伤害归属、友军过滤、灵兽扑咬都要用）
     * @param dimension  所在维度（陷阱不在主世界时，巡检必须去对应 ServerLevel 查实体）
     * @param pos        世界坐标
     * @param type       种类
     * @param expiresAtTick 到期刻（按主世界 gameTime，见 {@link #serverTime}）
     */
    private record ActiveTrap(UUID owner, ResourceKey<Level> dimension, Vec3 pos,
                              RangerTrapType type, long expiresAtTick, com.example.isekai_life.entity.RangerTrapEntity visual) {
    }

    /** 一条强制转火记录。 */
    private record ForcedTarget(UUID targetUuid, long untilTick) {
    }

    private RangerTrapHandler() {
    }

    // ------------------------------------------------------------------
    // 网络包入口
    // ------------------------------------------------------------------

    /**
     * 处理客户端「选择 / 布置陷阱」意图。
     *
     * <p>所有输入都当不可信处理：{@code trapType()} 已经做过越界归一，这里只再校验一次职业技能；
     * 冷却与上限全部在服务端判定，客户端只负责表现。</p>
     */
    public static void handlePacket(ServerPlayer player, RangerTrapPacket packet) {
        if (player == null || packet == null) {
            return;
        }
        if (player.level().isClientSide || player.isSpectator()) {
            return;
        }
        if (!isTrapRanger(player)) {
            return;
        }
        RangerTrapType selected = packet.trapType();
        SELECTED_TRAP.put(player.getUUID(), selected);

        // ① 只切换选中项：轮盘逐格滚动会连续发包，此时不碰冷却也不落地。
        if (!packet.deployNow()) {
            syncRanger(player);
            player.displayClientMessage(Component.translatable(
                    "isekai.message.ranger_trap_selected", Component.translatable(selected.nameKey())), true);
            return;
        }

        // ② 立刻布置：先过共享冷却。
        long now = serverTime(player);
        long readyAt = COOLDOWN_UNTIL.getOrDefault(player.getUUID(), 0L);
        if (now < readyAt) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.ranger_trap_cooldown", RangerBeastHandler.seconds(readyAt - now)), true);
            return;
        }
        deploy(player, selected, now);
    }

    /**
     * 真正落地一枚陷阱。
     *
     * <p>上限处理：先移除<b>自己</b>最早部署的那枚，再追加新的。注意不能用「移除全局最早」——
     * 那会让 A 的布置挤掉 B 的陷阱，多人服里这是直接的 grief。</p>
     */
    private static void deploy(ServerPlayer player, RangerTrapType type, long now) {
        UUID owner = player.getUUID();
        Vec3 pos = player.position();
        var ground=player.level().clip(new net.minecraft.world.level.ClipContext(pos.add(0,.1,0),pos.add(0,-4,0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,player));
        if (ground.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            player.displayClientMessage(Component.translatable("isekai.message.ranger_trap_need_ground"), true);
            return;
        }
        pos = ground.getLocation();
        // 超上限：循环移除该玩家最早的那枚（正常情况只会转一次，循环是为了兼容上限被调小的存档）。
        while (countActive(owner, now) >= MAX_ACTIVE_TRAPS) {
            ActiveTrap oldest = null;
            for (ActiveTrap trap : ACTIVE_TRAPS) {
                if (trap.owner().equals(owner)) {
                    oldest = trap;
                    break;
                }
            }
            if (oldest == null) {
                break;
            }
            oldest.visual().discard();
            ACTIVE_TRAPS.remove(oldest);
        }

        var visual=new com.example.isekai_life.entity.RangerTrapEntity(com.example.isekai_life.registry.ModEntities.RANGER_TRAP.get(),player.level());
        visual.setPos(pos);
        visual.configure(owner,type);
        player.serverLevel().addFreshEntity(visual);
        ACTIVE_TRAPS.add(new ActiveTrap(owner, player.level().dimension(), pos, type,
                now + TRAP_LIFETIME_TICKS,visual));
        COOLDOWN_UNTIL.put(owner, now + effectiveCooldownTicks());

        syncRanger(player);
        player.displayClientMessage(Component.translatable(
                "isekai.message.ranger_trap_deployed", Component.translatable(type.nameKey())), true);

        // 放置表现：一次性音效 + 一圈本色粒子（实体模型之外的瞬时反馈）。
        player.level().playSound(null, pos.x, pos.y, pos.z,
                SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 0.8F, 1.1F);
        ServerLevel level = player.serverLevel();
        var allies = new net.minecraft.nbt.CompoundTag();
        for (ServerPlayer viewer : level.players()) {
            if (!isFriendly(player, viewer)) continue;
            allies.putBoolean(Integer.toString(viewer.getId()), true);
            level.sendParticles(viewer, dust(type, 1.0F), false, pos.x, pos.y + 0.15D, pos.z,
                    16, 0.35D, 0.12D, 0.35D, 0.01D);
        }
        visual.setAllies(allies);
        LOGGER.info("[ranger_trap] 布置 owner={} type={} pos=({}, {}, {}) dim={}",
                player.getGameProfile().getName(), type, pos.x, pos.y, pos.z,
                player.level().dimension().location());
    }

    // ------------------------------------------------------------------
    // 巡检
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        if (tick % 4L != 0L) {
            return;
        }
        long now = server.overworld().getGameTime();
        // 误导转火要按 4 tick 持续压制（原版 AI 下一拍就可能把目标改回去），所以先于陷阱跑。
        maintainForcedTargets(server, now);
        if (ACTIVE_TRAPS.isEmpty()) {
            return;
        }
        boolean particlePhase = tick % 12L == 0L;

        java.util.ListIterator<ActiveTrap> it = ACTIVE_TRAPS.listIterator();
        while (it.hasNext()) {
            ActiveTrap trap = it.next();
            ServerPlayer owner = server.getPlayerList().getPlayer(trap.owner());
            ServerLevel level = server.getLevel(trap.dimension());
            if (trap.expiresAtTick() <= now || level == null || owner == null) {
                trap.visual().discard();
                it.remove();
                if (owner != null) syncRanger(owner);
                continue;
            }
            if (trap.visual().isRemoved() && level.hasChunkAt(net.minecraft.core.BlockPos.containing(trap.pos()))) {
                var visual=new com.example.isekai_life.entity.RangerTrapEntity(com.example.isekai_life.registry.ModEntities.RANGER_TRAP.get(),level);
                visual.setPos(trap.pos());
                visual.configure(trap.owner(),trap.type());
                if (level.addFreshEntity(visual)) {
                    trap=new ActiveTrap(trap.owner(),trap.dimension(),trap.pos(),trap.type(),trap.expiresAtTick(),visual);
                    it.set(trap);
                }
            }
            if (particlePhase) {
                spawnIdleParticles(owner, level, trap);
            }
            LivingEntity victim = findVictim(owner, level, trap);
            if (victim == null) {
                continue;
            }
            // 先摘再从表里结算：结算里可能再触发灵兽 / 别的效果，不能让它被下一次巡检重复命中。
            trap.visual().discard();
            it.remove();
            syncRanger(owner);
            trigger(owner, level, trap, victim);
        }
    }

    /** 找触发者：1.6 格内最近的存活非友军。登出时清除陷阱。 */
    private static LivingEntity findVictim(ServerPlayer owner, ServerLevel level, ActiveTrap trap) {
        double radiusSq = TRAP_TRIGGER_RADIUS * TRAP_TRIGGER_RADIUS;
        LivingEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                AABB.ofSize(trap.pos(), TRAP_TRIGGER_RADIUS * 2.0D,
                        TRAP_TRIGGER_RADIUS * 2.0D, TRAP_TRIGGER_RADIUS * 2.0D))) {
            if (!candidate.isAlive() || candidate.isSpectator()) {
                continue;
            }
            if (isFriendly(owner, candidate)) {
                continue;
            }
            if (trap.type() == RangerTrapType.MISDIRECT_TRAP && RangerBeastHandler.isBoss(candidate)) {
                continue;
            }
            double distSq = candidate.position().distanceToSqr(trap.pos());
            if (distSq > radiusSq) {
                continue;
            }
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean isFriendly(ServerPlayer owner, LivingEntity target) {
        return BeastStableHandler.friendly(owner, target);
    }

    private static void spawnIdleParticles(ServerPlayer owner, ServerLevel level, ActiveTrap trap) {
        var dust = dust(trap.type(), 0.7F);
        var allies = new net.minecraft.nbt.CompoundTag();
        for (ServerPlayer viewer : level.players()) {
            if (!isFriendly(owner, viewer)) continue;
            allies.putBoolean(Integer.toString(viewer.getId()), true);
            level.sendParticles(viewer, dust, false, trap.pos().x, trap.pos().y + 0.1D, trap.pos().z,
                    4, 0.22D, 0.06D, 0.22D, 0.0D);
        }
        trap.visual().setAllies(allies);
    }

    /** 把陷阱类型色变成 DUST 粒子（RGB 拆三通道，scale 控粒子大小）。 */
    private static DustParticleOptions dust(RangerTrapType type, float scale) {
        int rgb = type.color();
        return new DustParticleOptions(new Vector3f(
                ((rgb >> 16) & 0xFF) / 255.0F,
                ((rgb >> 8) & 0xFF) / 255.0F,
                (rgb & 0xFF) / 255.0F), scale);
    }

    // ------------------------------------------------------------------
    // 五种陷阱结算
    // ------------------------------------------------------------------

    private static void trigger(ServerPlayer owner, ServerLevel level, ActiveTrap trap, LivingEntity victim) {
        switch (trap.type()) {
            case BEAR_TRAP -> bearTrap(owner, victim);
            case CONCUSSION_TRAP -> concussionTrap(owner, level, trap.pos());
            case THORN_VENOM_TRAP -> thornVenomTrap(owner, level, trap.pos());
            case HUNTING_TRAP -> huntingTrap(owner, victim);
            case MISDIRECT_TRAP -> misdirectTrap(owner, level, trap.pos(), victim);
        }
        level.playSound(null, trap.pos().x, trap.pos().y, trap.pos().z,
                SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.PLAYERS, 1.0F, 1.4F);
        for (ServerPlayer viewer : level.players()) {
            if (!isFriendly(owner, viewer)) continue;
            level.sendParticles(viewer, ParticleTypes.CRIT, false, victim.getX(), victim.getY() + 0.8D, victim.getZ(),
                    12, 0.3D, 0.3D, 0.3D, 0.05D);
        }
        LOGGER.info("[ranger_trap] 触发 owner={} type={} victim={}",
                owner.getGameProfile().getName(), trap.type(), victim.getType());
    }

    /**
     * 捕兽夹：单体重伤 + 3s 重度禁锢（缓慢 VI）。
     *
     * <p>⚠ 坑：每 4 tick 巡检意味着「同一 tick 里陷阱伤害 + 灵兽扑咬 + 玩家平A」很常见，
     * 不清 {@code invulnerableTime} 的话后两次结算会被原版无敌帧吃掉，表现是「夹住了但不疼」。</p>
     */
    private static void bearTrap(ServerPlayer owner, LivingEntity victim) {
        victim.invulnerableTime = 0;
        victim.hurt(owner.damageSources().indirectMagic(owner, owner), TRAP_BASE_DAMAGE * 1.5F);
        // 缓慢 VI = amplifier 5，3s。
        victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 5, false, true));
    }

    /** 震荡陷阱：4 格范围伤害 + 强力击退 + 2.5s 失明 & 缓慢 IV。 */
    private static void concussionTrap(ServerPlayer owner, ServerLevel level, Vec3 pos) {
        for (LivingEntity target : areaTargets(owner, level, pos)) {
            target.invulnerableTime = 0;
            target.hurt(owner.damageSources().indirectMagic(owner, owner), TRAP_BASE_DAMAGE);
            Vec3 push = target.position().subtract(pos);
            if (push.lengthSqr() > 1.0E-4D) {
                push = push.normalize().scale(1.2D);
            }
            target.setDeltaMovement(push.x, 0.45D, push.z);
            // 击退只有改了速度还不够，客户端得收到「这是被推的」——这个标记就是那一句。
            target.hurtMarked = true;
            // 2.5s = 50t；失明 I、缓慢 IV。
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0, false, true));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 3, false, true));
        }
    }

    /** 荆棘毒刺：4 格范围 6s 中毒 II + 缓慢 II + 陷阱基数 × 0.8 伤害。 */
    private static void thornVenomTrap(ServerPlayer owner, ServerLevel level, Vec3 pos) {
        for (LivingEntity target : areaTargets(owner, level, pos)) {
            target.invulnerableTime = 0;
            target.hurt(owner.damageSources().indirectMagic(owner, owner), TRAP_BASE_DAMAGE * 0.8F);
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 1, false, true));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120, 1, false, true));
        }
    }

    /**
     * 狩猎陷阱：给目标挂 6s 发光 + {@link ModEffects#HUNTING_TRAP_VULN}，并让契约灵兽冲锋扑咬。
     *
     * <p>易伤倍率不在这里乘：它是「受伤时」的口径，统一在 {@link #onHuntingTrapVuln} 里结算，
     * 这样同一发伤害无论来自陷阱、灵兽还是玩家本人，都只按一个倍率走。</p>
     */
    private static void huntingTrap(ServerPlayer owner, LivingEntity victim) {
        victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0, false, true));
        MobEffect vuln = ModEffects.HUNTING_TRAP_VULN.get();
        victim.addEffect(new MobEffectInstance(vuln, 120, 0, false, true));
        // 召唤契约灵兽 300% 冲刺扑咬（灵兽不在 24 格内时内部会静默跳过）。
        RangerBeastHandler.dashAttackTarget(owner, victim);
    }

    /**
     * 误导陷阱：把 8 格内非 Boss 敌怪的仇恨转到触发者身上。
     *
     * <p>⚠ 对 Boss <b>不生效</b>：任务卡明确要求。Boss 的 AI 与目标锁是特殊实现，
     * 让它转火不仅不成立，还可能让 Boss 直接脱战回血。</p>
     *
     * <p>只 setTarget 一次不够：原版 {@code NearestAttackableTargetGoal} 下一拍就会把目标改回去，
     * 所以同时写一条 {@link #FORCED_TARGETS}，由巡检每 4 tick 压一次，压满 5 秒。</p>
     */
    private static void misdirectTrap(ServerPlayer owner, ServerLevel level, Vec3 pos, LivingEntity victim) {
        if (RangerBeastHandler.isBoss(victim)) {
            return;
        }
        long now = serverTime(owner);
        AABB box = AABB.ofSize(pos, MISDIRECT_RADIUS * 2.0D,
                MISDIRECT_RADIUS * 2.0D, MISDIRECT_RADIUS * 2.0D);
        int redirected = 0;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box)) {
            if (!(mob instanceof Enemy) || !mob.isAlive()) {
                continue;
            }
            if (mob == victim || isFriendly(owner, mob) || RangerBeastHandler.isBoss(mob)) {
                continue;
            }
            if (mob.position().distanceToSqr(pos) > MISDIRECT_RADIUS * MISDIRECT_RADIUS) {
                continue;
            }
            mob.setTarget(victim);
            FORCED_TARGETS.put(mob.getUUID(),
                    new ForcedTarget(victim.getUUID(), now + MISDIRECT_FORCE_TICKS));
            redirected++;
        }
        if (redirected > 0) {
            for (ServerPlayer viewer : level.players()) {
                if (!isFriendly(owner, viewer)) continue;
                level.sendParticles(viewer, dust(RangerTrapType.MISDIRECT_TRAP, 1.0F), false,
                        victim.getX(), victim.getY() + 1.0D, victim.getZ(),
                        redirected * 3, 0.4D, 0.4D, 0.4D, 0.02D);
            }
        }
    }

    /** 4 格内非友军目标（震荡 / 荆棘共用；范围判定用平方距离，避免开方）。 */
    private static List<LivingEntity> areaTargets(ServerPlayer owner, ServerLevel level, Vec3 pos) {
        List<LivingEntity> targets = new ArrayList<>();
        double radiusSq = TRAP_AOE_RADIUS * TRAP_AOE_RADIUS;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                AABB.ofSize(pos, TRAP_AOE_RADIUS * 2.0D, TRAP_AOE_RADIUS * 2.0D, TRAP_AOE_RADIUS * 2.0D))) {
            if (!candidate.isAlive() || candidate.isSpectator()) {
                continue;
            }
            if (isFriendly(owner, candidate)) {
                continue;
            }
            if (candidate.position().distanceToSqr(pos) > radiusSq) {
                continue;
            }
            targets.add(candidate);
        }
        return targets;
    }

    // ------------------------------------------------------------------
    // 狩猎陷阱易伤
    // ------------------------------------------------------------------

    /**
     * 带 {@link ModEffects#HUNTING_TRAP_VULN} 的目标受伤放大：普通 150%，Boss 125%。
     *
     * <p>放默认优先级：它是一次纯乘算，与 {@code RangerHandler.onHurt} 里游侠自身的
     * 「输出 ×2 / 承受 ×2」互不依赖顺序（乘法可交换），不需要抢 HIGHEST。</p>
     */
    @SubscribeEvent
    public static void onHuntingTrapVuln(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        if (!victim.hasEffect(ModEffects.HUNTING_TRAP_VULN.get())) {
            return;
        }
        float multiplier = RangerBeastHandler.isBoss(victim)
                ? HUNTING_VULN_MULTIPLIER_BOSS
                : HUNTING_VULN_MULTIPLIER;
        event.setAmount(event.getAmount() * multiplier);
    }

    // ------------------------------------------------------------------
    // 误导转火的持续压制
    // ------------------------------------------------------------------

    /** 每 4 tick 把「被误导的怪」的目标重新压回触发者身上，到期删除。 */
    private static void maintainForcedTargets(MinecraftServer server, long now) {
        if (FORCED_TARGETS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ForcedTarget>> it = FORCED_TARGETS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ForcedTarget> entry = it.next();
            ForcedTarget forced = entry.getValue();
            if (forced.untilTick() <= now) {
                it.remove();
                continue;
            }
            if (!(findEntity(server, entry.getKey()) instanceof Mob mob) || !mob.isAlive()) {
                it.remove();
                continue;
            }
            if (!(findEntity(server, forced.targetUuid()) instanceof LivingEntity target)
                    || !target.isAlive() || mob.level() != target.level()) {
                it.remove();
                continue;
            }
            mob.setTarget(target);
        }
    }

    private static Entity findEntity(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntities().get(id);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 同步 / 生命周期
    // ------------------------------------------------------------------

    /**
     * 把游侠的资源状态推给本人。
     *
     * <p>{@code deadeyeTicks} 传 0：致命一箭（Deadeye）不在本任务卡范围内，字段先占位，
     * 免得 HUD 侧因为「没有包」而永远不刷新陷阱数。</p>
     */
    static void syncRanger(ServerPlayer player) {
        RangerTrapType selected = SELECTED_TRAP.getOrDefault(player.getUUID(), RangerTrapType.BEAR_TRAP);
        int active = countActive(player.getUUID(), serverTime(player));
        int sleepSeconds = RangerBeastHandler.getSleepRemainingSeconds(player);
        NetworkHandler.sendToPlayer(player, new SyncRangerPacket(selected.ordinal(), active, 0, sleepSeconds));
    }

    /** 这名玩家当前还未过期的陷阱数。 */
    private static int countActive(UUID owner, long now) {
        int count = 0;
        for (ActiveTrap trap : ACTIVE_TRAPS) {
            if (trap.owner().equals(owner) && trap.expiresAtTick() > now) {
                count++;
            }
        }
        return count;
    }

    public static void clearAndSync(ServerPlayer player) {
        UUID id = player.getUUID();
        boolean changed = SELECTED_TRAP.containsKey(id) || COOLDOWN_UNTIL.containsKey(id);
        clearPlayer(id);
        if (changed) syncRanger(player);
    }

    /** 把玩家从所有表里摘掉（登出 / 换职业）。误导记录不按玩家索引，让它们 5s 后自然失效。 */
    public static void clearPlayer(UUID owner) {
        SELECTED_TRAP.remove(owner);
        COOLDOWN_UNTIL.remove(owner);
        ACTIVE_TRAPS.removeIf(trap -> { if (!trap.owner().equals(owner)) return false; trap.visual().discard(); return true; });
    }

    /** 停服：全部清空（陷阱是内存态，gameTime 跟着存档走，留着只会误伤下一个存档）。 */
    public static void reset() {
        SELECTED_TRAP.clear();
        COOLDOWN_UNTIL.clear();
        ACTIVE_TRAPS.forEach(trap -> trap.visual().discard());
        ACTIVE_TRAPS.clear();
        FORCED_TARGETS.clear();
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        reset();
    }

    /**
     * 维度卸载：只清<b>该维度</b>的陷阱。
     *
     * <p>不能像其它模块那样直接 {@link #reset()} 全清——这里陷阱是按维度分开存的，
     * 下界卸载不该把主世界的陷阱一起抹掉。</p>
     */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ResourceKey<Level> dimension = level.dimension();
        ACTIVE_TRAPS.removeIf(trap -> { if (!trap.dimension().equals(dimension)) return false; trap.visual().discard(); return true; });
    }

    // ------------------------------------------------------------------
    // 查询 / 调试
    // ------------------------------------------------------------------

    /** 玩家是否「游侠 + 已学陷阱大师」。 */
    public static boolean isTrapRanger(ServerPlayer player) {
        return player != null
                && PlayerData.getOath(player) == BloodOath.RANGER
                && SkillTreeData.has(player, SkillNode.TRAP_MASTER);
    }

    /** 玩家选中的陷阱类型（HUD / 命令用）。 */
    public static RangerTrapType selectedTrap(ServerPlayer player) {
        return SELECTED_TRAP.getOrDefault(player.getUUID(), RangerTrapType.BEAR_TRAP);
    }

    /** 冷却剩余 tick（0 表示可用）。 */
    public static long cooldownRemaining(ServerPlayer player) {
        long readyAt = COOLDOWN_UNTIL.getOrDefault(player.getUUID(), 0L);
        return Math.max(0L, readyAt - serverTime(player));
    }

    /** 场上该玩家的陷阱数（HUD / 命令用）。 */
    public static int activeTrapCount(ServerPlayer player) {
        return countActive(player.getUUID(), serverTime(player));
    }

    /** 全服活跃陷阱总数（诊断用）。 */
    public static int totalActiveTraps() {
        return ACTIVE_TRAPS.size();
    }

    /** 实际冷却 tick = 基础值 × 全局冷却倍率（与刺客连招同一口径，见 AssassinComboHandler）。 */
    public static long effectiveCooldownTicks() {
        return Math.max(1L, Math.round(TRAP_COOLDOWN_TICKS * Config.GLOBAL_SKILL_COOLDOWN_MULTIPLIER.get()));
    }

    /** 统一时钟：主世界 gameTime（陷阱 / 冷却 / 灵兽休眠共用，跨维度不会错位）。 */
    private static long serverTime(ServerPlayer player) {
        MinecraftServer server = player.serverLevel().getServer();
        return server == null ? player.serverLevel().getGameTime() : server.overworld().getGameTime();
    }
}
