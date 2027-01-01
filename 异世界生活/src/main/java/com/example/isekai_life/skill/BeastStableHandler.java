package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestBeastActionPacket;
import com.example.isekai_life.network.SyncBeastStablePacket;
import com.example.isekai_life.skill.BeastRules.BeastSkill;
import com.example.isekai_life.skill.BeastStableState.BeastEntry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.OwnableEntity;
import com.example.isekai_life.guild.party.GuildPartyService;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleSupplier;

/**
 * 游侠契约兽的<b>服务端大脑</b>：收纳 / 出战 / 放生 / 学技能，以及战斗、跨维度、重登事件。
 *
 * <h2>状态分三层，别混</h2>
 * <ol>
 *   <li><b>持久层</b>（{@link BeastStableState}）：玩家 ForgeData 里的兽栏。这是唯一真相；</li>
 *   <li><b>实体层</b>：出战中的真实 {@link LivingEntity}，属性修饰器与 AI 都挂在它身上；</li>
 *   <li><b>内存表</b>（本类）：playerUUID ↔ entityUUID 的双向映射。它是缓存，
 *       <b>永远可以从持久层重建</b>——服务器重启后表是空的，靠 {@code active_slot} 重新召唤。</li>
 * </ol>
 *
 * <p>⚠ 因此所有「找当前出战兽」的代码都必须容忍内存表为空/实体已卸载：先查表，
 * 查不到再看持久层的 {@code active_slot}，两者都空才算「没有出战兽」。</p>
 *
 * <h2>为什么属性修饰器用「先摘再挂」</h2>
 * <p>升级 / 学技能 / 重召唤都要重算。直接 {@code addTransientModifier} 会叠成两份，
 * 20 级兽的实际血量会变成 4 倍；而每 tick 无脑摘挂又会让其它模组每 tick 收到属性脏标记
 * （整合包里表现为持续卡顿尖峰）。所以沿用本工程既有写法：先摘，再按「变化才挂」的
 * 幂等逻辑挂回去（与 {@code BerserkerP1Handler#applyModifier} 同一份实现口径）。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID)
public final class BeastStableHandler {

    /** 实体 ForgeData 上的主人标记（与灵魂契约物品共用）。 */
    public static final String KEY_BEAST_OWNER = "isekai:beast_owner";

    /** 灵魂休眠时长：45 秒（20 tick/s）。护主挡刀与濒死都进这个时长。 */
    public static final int SOUL_SLEEP_TICKS = 900;

    /** 出战兽参与击杀经验的距离（格）。超出视为「没参战」。 */
    private static final double XP_ATTEND_RANGE = 24.0D;

    /** 跟随 AI 的移动速度与「离太远直接拽回来」的距离。 */
    private static final double FOLLOW_SPEED = 1.25D;
    private static final double TELEPORT_DISTANCE = 28.0D;

    private static final TagKey<EntityType<?>> SOUL_BEAST_TARGETS = TagKey.create(
            Registries.ENTITY_TYPE, new ResourceLocation(IsekaiLife.MOD_ID, "soul_beast_targets"));

    private static final String MOD_HEALTH = "isekai:beast_health";
    private static final String MOD_ATTACK = "isekai:beast_attack";
    private static final String MOD_SPEED = "isekai:beast_speed";

    /** playerUUID → 出战实体 UUID。 */
    private static final Map<UUID, UUID> ACTIVE_ENTITY = new ConcurrentHashMap<>();
    /** 出战实体 UUID → playerUUID（反向表，伤害/死亡事件靠它 O(1) 认出契约兽）。 */
    private static final Map<UUID, UUID> ENTITY_OWNER = new ConcurrentHashMap<>();
    /** 被击杀实体 UUID → 下次可再给经验的游戏刻（单目标 30 秒冷却）。 */
    private static final Map<UUID, Long> TARGET_XP_CD = new ConcurrentHashMap<>();

    /**
     * Boss 魂兽的默认缩放与上限。默认值写死在这里，Wave 2 可以把 Config 的读取接上来
     * （{@code BOSS_SCALE = () -> Config.XXX.get()}），本类不因此依赖 Config。
     */
    public static volatile DoubleSupplier BOSS_SCALE = () -> 0.35D;
    public static volatile DoubleSupplier BOSS_HEALTH_CAP = () -> 120.0D;
    public static volatile DoubleSupplier BOSS_ATTACK_CAP = () -> 18.0D;

    static {
        // 包与 handler 双向解耦：包只认 HANDLER，handler 在自己的静态块里注册自己。
        // 这样 NetworkHandler 只需 register 一行，包类也不必 import 本类。
        RequestBeastActionPacket.HANDLER = BeastStableHandler::onRequest;
    }

    private BeastStableHandler() {
    }

    // ------------------------------------------------------------------
    // 包分发
    // ------------------------------------------------------------------

    private static void onRequest(ServerPlayer player, RequestBeastActionPacket packet) {
        if (player == null || packet == null) {
            return;
        }
        if (packet.action() != RequestBeastActionPacket.Action.REQUEST_SYNC
                && !RangerBeastHandler.isPactRanger(player)) {
            return;
        }
        switch (packet.action()) {
            case SUMMON -> summon(player, packet.slotIndex());
            case RECALL -> recall(player);
            case RELEASE -> release(player, packet.slotIndex(), packet.skillId());
            case LEARN_SKILL -> learnSkill(player, packet.slotIndex(), packet.skillId());
            case REQUEST_SYNC -> sync(player);
        }
    }

    // ------------------------------------------------------------------
    // 对外门面
    // ------------------------------------------------------------------

    /** 当前出战实体；内存表为空或实体未加载时返回 null。 */
    public static Entity getActiveBeast(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        UUID entityId = ACTIVE_ENTITY.get(player.getUUID());
        if (entityId == null) {
            return null;
        }
        return findEntityAnywhere(player, entityId);
    }

    /** 把整份兽栏推给本人（所有写操作之后都要调一次）。 */
    public static void sync(ServerPlayer player) {
        if (player == null) {
            return;
        }
        BeastStableState state = BeastStableState.load(player);
        RangerBeastHandler.syncSleep(player);
        NetworkHandler.sendToPlayer(player, new SyncBeastStablePacket(state.toNetworkTag(), now(player)));
    }

    // ------------------------------------------------------------------
    // 收纳
    // ------------------------------------------------------------------

    /** 收起当前出战兽；没有出战兽时只提示，不动存档。 */
    public static void recall(ServerPlayer player) {
        if (!RangerBeastHandler.isPactRanger(player)) return;
        BeastStableState state = BeastStableState.load(player);
        if (state.activeSlot() < 0 && !ACTIVE_ENTITY.containsKey(player.getUUID())) {
            notify(player, "当前没有出战中的契约兽");
            return;
        }
        stashActive(player, state, true);
        state.setActiveSlot(-1);
        BeastStableState.save(player, state);
        sync(player);
        notify(player, "契约兽已收入兽栏");
    }

    /**
     * 把出战实体写回快照并从世界移除。
     *
     * @param clearSlot true = 顺便把 {@code active_slot} 置 -1（收起/切换）；
     *                  false = 保留槽位（登出时「暂存」，重登要自动重新召唤）
     * @return 是否真的抓到了实体快照（实体已卸载时为 false）
     */
    private static boolean stashActive(ServerPlayer player, BeastStableState state, boolean clearSlot) {
        UUID ownerId = player.getUUID();
        UUID entityId = ACTIVE_ENTITY.remove(ownerId);
        if (entityId == null && state.getActiveEntry() != null) {
            // 重启后索引为空，只接管带本玩家归属标记的存量实体。
            Entity saved = findEntityAnywhere(player, state.getActiveEntry().uuid());
            if (saved != null && saved.getPersistentData().hasUUID(KEY_BEAST_OWNER)
                    && ownerId.equals(saved.getPersistentData().getUUID(KEY_BEAST_OWNER))) {
                entityId = saved.getUUID();
            }
        }
        if (entityId != null) {
            ENTITY_OWNER.remove(entityId);
        }

        boolean captured = false;
        if (entityId != null) {
            Entity entity = findEntityAnywhere(player, entityId);
            if (entity instanceof LivingEntity living) {
                BeastStableState.BeastEntry entry = state.getEntry(state.activeSlot());
                if (entry != null) {
                    // 先抓快照再 discard：discard 之后实体数据仍然可读，但顺序反过来更难排查
                    CompoundTag snapshot = new CompoundTag();
                    living.saveWithoutId(snapshot);
                    BeastStableState.stripSpatialTags(snapshot);
                    entry.setEntityNbt(snapshot);
                    entry.setEntityType(EntityType.getKey(living.getType()).toString());
                    if (living.hasCustomName() && living.getCustomName() != null) {
                        entry.setCustomName(living.getCustomName().getString());
                    }
                    captured = true;
                }
                living.discard();
            }
        }

        if (clearSlot) {
            state.setActiveSlot(-1);
        }
        return captured;
    }

    // ------------------------------------------------------------------
    // 出战 / 切换
    // ------------------------------------------------------------------

    /** 让指定槽位的契约兽出战；会先把上一只收起来。 */
    public static void summon(ServerPlayer player, int slot) {
        if (!RangerBeastHandler.isPactRanger(player)) return;
        BeastStableState state = BeastStableState.load(player);
        if (!state.isValidSlot(slot)) {
            notify(player, "兽栏槽位无效");
            return;
        }
        if (state.activeSlot() == slot) {
            notify(player, "这只契约兽已经在出战");
            return;
        }
        long now = now(player);
        BeastStableState.BeastEntry entry = state.getEntry(slot);
        long sleep = entry.sleepRemaining(now);
        if (sleep > 0) {
            notify(player, "灵魂休眠中，还需 " + ((sleep + 19) / 20) + " 秒");
            return;
        }

        ServerLevel level = player.serverLevel();
        CompoundTag snapshot = entry.entityNbt().copy();
        if (snapshot.isEmpty()) {
            notify(player, "灵魂数据已损坏，无法出战");
            return;
        }
        // 老档 / 极端情况下快照可能没有 id：用契约档案里的实体类型补上，否则 load 直接返回 null
        if (!snapshot.contains("id")) {
            snapshot.putString("id", entry.entityType());
        }

        Vec3 spot = spawnSpot(player, level);
        Entity restored = EntityType.loadEntityRecursive(snapshot, level, entity -> {
            entity.moveTo(spot.x, spot.y, spot.z, player.getYRot(), 0.0F);
            return entity;
        });
        if (!(restored instanceof LivingEntity living)) {
            notify(player, "灵魂复原失败（实体类型不可加载）");
            return;
        }

        living.getPersistentData().putUUID(KEY_BEAST_OWNER, player.getUUID());
        if (living instanceof TamableAnimal tamable) {
            tamable.setTame(true);
            tamable.setOwnerUUID(player.getUUID());
        }
        if (!level.addFreshEntity(living)) {
            notify(player, "此处无法召唤契约兽");
            return;
        }

        // 新实体成功入场后再收旧兽，避免召唤失败时丢失当前出战快照。
        stashActive(player, state, true);
        applyModifiers(living, entry);
        living.setHealth(living.getMaxHealth());
        takeOverAi(living, player);

        ACTIVE_ENTITY.put(player.getUUID(), living.getUUID());
        ENTITY_OWNER.put(living.getUUID(), player.getUUID());
        entry.setUuid(living.getUUID());
        state.setActiveSlot(slot);
        BeastStableState.save(player, state);
        sync(player);
        notify(player, "「" + entry.displayName() + "」已出战");
    }

    /**
     * 玩家身后 1.5 格的落点，向上找最多 3 格「脚 + 头都空」的位置。
     *
     * <p>不做碰撞检测的裸坐标会把兽召唤进墙里（客户端看到的是半截实体，服务端会把它挤出方块），
     * 而「脚/头两格都是空气」已经足以覆盖绝大多数情况；真正的卡位交还原版推挤逻辑。</p>
     */
    private static Vec3 spawnSpot(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle();
        double x = player.getX() - look.x * 1.5D;
        double z = player.getZ() - look.z * 1.5D;
        double y = player.getY();
        for (int i = 0; i < 3; i++) {
            BlockPos pos = BlockPos.containing(x, y + i, z);
            if (level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())) {
                // 对齐到方块中心：半格坐标会让实体在两个方块之间反复被推挤
                return new Vec3(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
            }
        }
        return new Vec3(x, y, z);
    }

    // ------------------------------------------------------------------
    // 放生 / 学技能
    // ------------------------------------------------------------------

    /** 放生：删除档案；若正在出战则同时移除世界里的实体。 */
    public static void release(ServerPlayer player, int slot, String expectedUuid) {
        if (!RangerBeastHandler.isPactRanger(player)) return;
        BeastStableState state = BeastStableState.load(player);
        BeastStableState.BeastEntry entry = state.getEntry(slot);
        if (entry == null || (expectedUuid != null && !expectedUuid.isEmpty()
                && !entry.uuid().toString().equals(expectedUuid))) {
            notify(player, "目标已变动，请重试");
            sync(player);
            return;
        }
        if (state.activeSlot() == slot) {
            UUID entityId = ACTIVE_ENTITY.remove(player.getUUID());
            if (entityId != null) {
                ENTITY_OWNER.remove(entityId);
                Entity active = findEntityAnywhere(player, entityId);
                if (active != null) {
                    active.discard();
                }
            }
        }
        state.removeEntry(slot);
        BeastStableState.save(player, state);
        sync(player);
        notify(player, "已放生「" + entry.displayName() + "」");
    }

    /** 学一级技能；正在出战的兽要立刻重算属性修饰器，否则新学的健壮体魄要等下次召唤才生效。 */
    public static void learnSkill(ServerPlayer player, int slot, String skillId) {
        if (!RangerBeastHandler.isPactRanger(player)) return;
        BeastStableState state = BeastStableState.load(player);
        BeastStableState.BeastEntry entry = state.getEntry(slot);
        if (entry == null) {
            notify(player, "兽栏槽位无效");
            return;
        }
        BeastRules.BeastSkill skill = BeastRules.byId(skillId);
        if (skill == null) {
            notify(player, "未知技能");
            return;
        }
        int rank = entry.rank(skill.id());
        if (rank >= skill.maxRank()) {
            notify(player, "「" + skill.displayName() + "」已达上限");
            return;
        }
        if (!BeastRules.canLearnSkill(skill, entry.entityType(), entry.isBossSoul(),
                rank, entry.skillPoints())) {
            notify(player, skill.universal() ? "技能点不足" : "该技能不属于这个物种");
            return;
        }

        entry.setSkillPoints(entry.skillPoints() - 1);
        entry.setRank(skill.id(), rank + 1);
        BeastStableState.save(player, state);

        if (state.activeSlot() == slot) {
            Entity active = getActiveBeast(player);
            if (active instanceof LivingEntity living) {
                applyModifiers(living, entry);
            }
        }
        sync(player);
        notify(player, "学会「" + skill.displayName() + "」 " + (rank + 1) + "/" + skill.maxRank());
    }

    // ------------------------------------------------------------------
    // 属性修饰器
    // ------------------------------------------------------------------

    /**
     * 按等级与技能重算三条属性。
     *
     * <p>顺序是「先全摘 → 读基准值 → 算目标 → 变化才挂」：基准值必须是<b>不含本系统</b>的
     * 属性值，否则每次重算都会在上一次的成果上再乘一次倍率。</p>
     */
    private static void applyModifiers(LivingEntity entity, BeastStableState.BeastEntry entry) {
        UUID id = modifierId(entity);
        removeModifier(entity, Attributes.MAX_HEALTH, id);
        removeModifier(entity, Attributes.ATTACK_DAMAGE, id);
        removeModifier(entity, Attributes.MOVEMENT_SPEED, id);

        int level = entry.level();
        int robust = entry.rank(BeastRules.BeastSkill.ROBUST_BODY.id());
        int swift = entry.rank(BeastRules.BeastSkill.SWIFT_POUNCE.id());
        boolean boss = entry.isBossSoul();

        AttributeInstance health = entity.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            double base = health.getValue();
            if (base > 1.0E-4D) {
                double mult = BeastRules.healthMultiplier(level, robust);
                double target = boss
                        ? BeastRules.clampBossStat(base * mult, bossScale(), bossHealthCap())
                        : base * mult;
                applyModifier(health, id, MOD_HEALTH, target / base - 1.0D);
            }
        }

        AttributeInstance attack = entity.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null) {
            double base = attack.getValue();
            if (base > 1.0E-4D) {
                double mult = BeastRules.attackMultiplier(level);
                double target = boss
                        ? BeastRules.clampBossStat(base * mult, bossScale(), bossAttackCap())
                        : base * mult;
                applyModifier(attack, id, MOD_ATTACK, target / base - 1.0D);
            }
        }

        AttributeInstance speed = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            double mult = BeastRules.speedMultiplier(level, swift);
            applyModifier(speed, id, MOD_SPEED, mult - 1.0D);
        }
    }

    /** 幂等挂修饰器：数值没变就什么都不做（与 BerserkerP1Handler 同一份口径）。 */
    private static void applyModifier(AttributeInstance instance, UUID id, String name, double amount) {
        if (Math.abs(amount) < 1.0E-9D) {
            return;
        }
        AttributeModifier existing = instance.getModifier(id);
        if (existing != null) {
            if (existing.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL
                    && Math.abs(existing.getAmount() - amount) < 1.0E-9D) {
                return;
            }
            instance.removeModifier(id);
        }
        instance.addTransientModifier(new AttributeModifier(
                id, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void removeModifier(LivingEntity entity, Attribute attribute, UUID id) {
        if (entity == null) {
            return;
        }
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null && instance.getModifier(id) != null) {
            instance.removeModifier(id);
        }
    }

    /** 每条实体一个稳定 UUID：重召唤后实体 UUID 会变，修饰器 ID 也跟着变，不会互相顶掉。 */
    private static UUID modifierId(LivingEntity entity) {
        return UUID.nameUUIDFromBytes(
                ("isekai:beast_stats:" + entity.getUUID()).getBytes(StandardCharsets.UTF_8));
    }

    private static double bossScale() {
        DoubleSupplier supplier = BOSS_SCALE;
        return supplier == null ? 0.35D : supplier.getAsDouble();
    }

    private static double bossHealthCap() {
        DoubleSupplier supplier = BOSS_HEALTH_CAP;
        return supplier == null ? 120.0D : supplier.getAsDouble();
    }

    private static double bossAttackCap() {
        DoubleSupplier supplier = BOSS_ATTACK_CAP;
        return supplier == null ? 18.0D : supplier.getAsDouble();
    }

    // ------------------------------------------------------------------
    // AI 安全接管
    // ------------------------------------------------------------------

    /**
     * 把契约兽的 AI 换成「跟随 + 护主」，并摘掉会破坏玩家建筑的目标。
     *
     * <p>摘 {@code BreakDoor / Grief / Destroy / Phase} 不是洁癖：僵尸类契约兽会拆门，
     * 苦力怕类会炸地形，末影人类会搬方块——玩家养一只兽把自己家拆了，这是实机里
     * 最容易被投诉的一类 bug。按<b>类名</b>匹配是为了同时覆盖原版与他模组的目标。</p>
     */
    private static void takeOverAi(LivingEntity entity, ServerPlayer owner) {
        if (!(entity instanceof Mob mob)) {
            return;
        }

        List<Goal> blocked = new ArrayList<>();
        for (WrappedGoal wrapped : new ArrayList<>(mob.goalSelector.getAvailableGoals())) {
            String name = wrapped.getGoal().getClass().getName().toLowerCase(Locale.ROOT);
            if (name.contains("breakdoor") || name.contains("grief")
                    || name.contains("destroy") || name.contains("phase")) {
                blocked.add(wrapped.getGoal());
            }
        }
        for (Goal goal : blocked) {
            mob.goalSelector.removeGoal(goal);
        }

        // 原生 FollowOwnerGoal 只接受 TamableAnimal；Boss 魂兽（末影龙/凋灵）不是，
        // 所以统一挂本类的轻量跟随（与原生 FollowOwnerGoal 同构）。
        mob.goalSelector.addGoal(1, new BeastFollowOwnerGoal(mob, owner.getUUID()));

        for (WrappedGoal wrapped : new ArrayList<>(mob.targetSelector.getAvailableGoals())) {
            mob.targetSelector.removeGoal(wrapped.getGoal());
        }
        mob.setTarget(null);
        mob.targetSelector.addGoal(1, new BeastAssistOwnerGoal(mob, owner.getUUID()));
    }

    /** 轻量跟随：目标为空时跟到主人 3 格外；离太远直接拽回来（跨维度另由维度事件处理）。 */
    private static final class BeastFollowOwnerGoal extends Goal {

        private final Mob mob;
        private final UUID ownerId;
        private int cooldown;

        private BeastFollowOwnerGoal(Mob mob, UUID ownerId) {
            this.mob = mob;
            this.ownerId = ownerId;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (this.mob.getTarget() != null && this.mob.getTarget().isAlive()) {
                return false;
            }
            if (--this.cooldown > 0) {
                return false;
            }
            this.cooldown = 10;
            Player owner = this.mob.level().getPlayerByUUID(this.ownerId);
            return owner != null && owner.isAlive() && this.mob.distanceToSqr(owner) > 9.0D;
        }

        @Override
        public boolean canContinueToUse() {
            Player owner = this.mob.level().getPlayerByUUID(this.ownerId);
            return owner != null && owner.isAlive()
                    && this.mob.distanceToSqr(owner) > 4.0D
                    && (this.mob.getTarget() == null || !this.mob.getTarget().isAlive());
        }

        @Override
        public void tick() {
            Player owner = this.mob.level().getPlayerByUUID(this.ownerId);
            if (owner == null) {
                return;
            }
            if (this.mob.distanceToSqr(owner) > TELEPORT_DISTANCE * TELEPORT_DISTANCE) {
                // 卡地形 / 掉队：直接拽到主人身边。契约兽本来就能随主人跨维度，
                // 这里只是补上「同维度但卡住」的情况。
                this.mob.moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot(), 0.0F);
                this.mob.getNavigation().stop();
                return;
            }
            this.mob.getNavigation().moveTo(owner, FOLLOW_SPEED);
        }

        @Override
        public void start() {
            this.mob.getNavigation().stop();
        }
    }

    /** 统一护主选敌、陷阱扑咬和伤害过滤。 */
    static boolean friendly(Player owner, LivingEntity candidate) {
        if (owner == candidate || owner.isAlliedTo(candidate) || TeamRules.isAlliedCompanion(owner, candidate)) {
            return true;
        }
        UUID id = ENTITY_OWNER.get(candidate.getUUID());
        if (id == null && candidate.getPersistentData().hasUUID(KEY_BEAST_OWNER)) {
            id = candidate.getPersistentData().getUUID(KEY_BEAST_OWNER);
        }
        if (id == null && candidate instanceof OwnableEntity pet) id = pet.getOwnerUUID();
        if (candidate instanceof Player) id = candidate.getUUID();
        if (id == null) return false;
        Player other = owner.level().getPlayerByUUID(id);
        return owner.getUUID().equals(id) || (other != null && owner.isAlliedTo(other))
                || (owner.level() instanceof ServerLevel level && GuildPartyService.sameParty(level, owner.getUUID(), id));
    }

    private static final class BeastAssistOwnerGoal extends Goal {

        private final Mob mob;
        private final UUID ownerId;
        private LivingEntity target;

        private BeastAssistOwnerGoal(Mob mob, UUID ownerId) {
            this.mob = mob;
            this.ownerId = ownerId;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (this.mob.getTarget() != null && this.mob.getTarget().isAlive()) {
                return false;
            }
            Player owner = this.mob.level().getPlayerByUUID(this.ownerId);
            if (owner == null || !owner.isAlive()) {
                return false;
            }
            LivingEntity candidate = owner.getLastHurtByMob();
            if (candidate == null || !candidate.isAlive() || friendly(owner, candidate)) {
                candidate = owner.getLastHurtMob();
            }
            if (candidate == null || !candidate.isAlive() || candidate == mob || friendly(owner, candidate)) {
                return false;
            }
            if (candidate.distanceToSqr(this.mob) > XP_ATTEND_RANGE * XP_ATTEND_RANGE) {
                return false;
            }
            this.target = candidate;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            Player owner = mob.level().getPlayerByUUID(ownerId);
            return owner != null && this.target != null && this.target.isAlive() && !friendly(owner, target)
                    && this.mob.getTarget() == this.target;
        }

        @Override
        public void start() {
            this.mob.setTarget(this.target);
        }

        @Override
        public void stop() {
            if (mob.getTarget() == target) mob.setTarget(null);
            this.target = null;
        }
    }

    // ------------------------------------------------------------------
    // 跨维度 / 重登 / 服务器生命周期
    // ------------------------------------------------------------------

    /**
     * 跨维度：旧实体留在旧维度会变成「没人管的世界实体」，而玩家在新维度看不到它。
     * 所以先抓快照、清内存表，再在新维度原地召唤同一只兽。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BeastStableState state = BeastStableState.load(player);
        int slot = state.activeSlot();
        if (slot < 0 && !ACTIVE_ENTITY.containsKey(player.getUUID())) {
            return;
        }
        stashActive(player, state, true);
        state.setActiveSlot(-1);
        BeastStableState.save(player, state);
        if (state.isValidSlot(slot)) {
            summon(player, slot);
        }
    }

    /**
     * 重登：{@code active_slot} 还指着某只兽就把它重新召出来。
     *
     * <p>延迟到下一 tick 执行：登录事件里世界/区块还没完全就绪，
     * 这一 tick 生成实体有概率被判定为「区块未加载」而丢弃。</p>
     */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        server.execute(() -> {
            if (!RangerBeastHandler.isPactRanger(player)) {
                stashIfIneligible(player);
                return;
            }
            migrateLegacy(player);
            sync(player);
            BeastStableState state = BeastStableState.load(player);
            int slot = state.activeSlot();
            if (slot < 0) {
                return;
            }
            Entity active = getActiveBeast(player);
            if (active != null && active.isAlive() && active.level() == player.level()
                    && active.distanceToSqr(player) < 64.0D * 64.0D) {
                return;
            }
            stashActive(player, state, true);
            state.setActiveSlot(-1);
            BeastStableState.save(player, state);
            summon(player, slot);
        });
    }

    /**
     * 登出：把出战实体抓成快照再 discard，防止区块卸载把它连同 NBT 一起丢掉。
     *
     * <p><b>保留</b> {@code active_slot}：玩家下次登录要自动重新召唤同一只，
     * 而不是「登出一次就等于收起」。</p>
     */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        HOWLS.remove(player.getUUID());
        BeastStableState state = BeastStableState.load(player);
        if (state.activeSlot() >= 0 || ACTIVE_ENTITY.containsKey(player.getUUID())) {
            stashActive(player, state, false);
            BeastStableState.save(player, state);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE_ENTITY.clear();
        ENTITY_OWNER.clear();
        TARGET_XP_CD.clear();
        HOWLS.clear();
    }

    // ------------------------------------------------------------------
    // 战斗事件
    // ------------------------------------------------------------------

    private static final ThreadLocal<Boolean> IN_SKILL_EFFECT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public static boolean isInSkillSideEffect() {
        return IN_SKILL_EFFECT.get();
    }

    private record Howl(UUID beast, long untilTick, float bonus) {}
    private static final Map<UUID, Howl> HOWLS = new ConcurrentHashMap<>();

    private static BeastSkill species(BeastEntry entry) {
        return BeastRules.speciesSkillFor(entry.entityType(), entry.isBossSoul());
    }

    private static void startCooldown(ServerPlayer owner, BeastStableState state, BeastSkill skill, long tick) {
        // 范围伤害可能同步触发死亡和经验写回，先保存冷却，之后不再写回旧快照。
        state.getActiveEntry().setSkillCooldownUntilTick(tick + BeastRules.cooldownTicks(skill));
        BeastStableState.save(owner, state);
        sync(owner);
    }

    private static void particles(LivingEntity at, SimpleParticleType type) {
        if (at.level() instanceof ServerLevel level) {
            level.sendParticles(type, at.getX(), at.getY(.5D), at.getZ(), 16, .5D, .4D, .5D, .06D);
        }
    }

    private static boolean tryDodge(LivingEntity victim) {
        ServerPlayer owner = activeOwner(victim);
        if (owner == null || getActiveBeast(owner) != victim) return false;
        BeastStableState state = BeastStableState.load(owner);
        BeastEntry entry = state.getActiveEntry();
        if (entry == null || species(entry) != BeastSkill.SPIRIT_AGILITY) return false;
        int rank = entry.rank(BeastSkill.SPIRIT_AGILITY.id());
        long tick = now(owner);
        if (rank <= 0 || entry.skillCooldownRemaining(tick) > 0
                || victim.getRandom().nextFloat() >= BeastRules.dodgeChance(rank)) return false;
        startCooldown(owner, state, BeastSkill.SPIRIT_AGILITY, tick);
        owner.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, BeastRules.SPIRIT_SPEED_DURATION));
        victim.playSound(SoundEvents.FOX_TELEPORT, .8F, 1.4F);
        particles(victim, ParticleTypes.HAPPY_VILLAGER);
        return true;
    }

    private static boolean bossTarget(LivingEntity target) {
        return target.getType().is(SOUL_BEAST_TARGETS) || RangerBeastHandler.isBoss(target);
    }

    private static boolean enemy(ServerPlayer owner, LivingEntity target) {
        return target.isAlive() && !(target instanceof Player)
                && (target instanceof Enemy || bossTarget(target)) && !friendly(owner, target);
    }

    private static void attack(LivingHurtEvent event, ServerPlayer owner, boolean beastHit) {
        LivingEntity target = event.getEntity();
        UUID ownerId = owner.getUUID();
        UUID beastId = ACTIVE_ENTITY.get(ownerId);
        Howl howl = HOWLS.get(ownerId);
        if (beastId == null && howl == null) return;
        long tick = now(owner);
        if (howl != null && tick >= howl.untilTick()) {
            HOWLS.remove(ownerId);
            howl = null;
        }
        if (howl != null && (!beastHit || howl.beast().equals(beastId)) && !friendly(owner, target)) {
            event.setAmount(event.getAmount() * (1F + howl.bonus()));
        }
        if (beastId == null || !enemy(owner, target)
                || !(getActiveBeast(owner) instanceof LivingEntity beast) || !beast.isAlive()) return;
        if (beastHit) {
            if (event.getSource().getEntity() != beast && event.getSource().getDirectEntity() != beast) return;
        } else if (owner.level() != beast.level()
                || owner.distanceToSqr(beast) > BeastRules.OWNER_LINK_RANGE * BeastRules.OWNER_LINK_RANGE) return;

        BeastStableState state = BeastStableState.load(owner);
        BeastEntry entry = state.getActiveEntry();
        if (entry == null) return;
        BeastSkill skill = species(entry);
        int rank = entry.rank(skill.id());
        if (rank <= 0 || skill == BeastSkill.SPIRIT_AGILITY) return;
        if (skill == BeastSkill.WILD_INSTINCT) {
            if (beastHit) {
                float bonus = BeastRules.wildBonus(rank, beast.getHealth(), beast.getMaxHealth());
                event.setAmount(event.getAmount() * (1F + bonus));
            }
            return;
        }
        if (entry.skillCooldownRemaining(tick) > 0) return;
        startCooldown(owner, state, skill, tick);
        switch (skill) {
            case PACK_HOWL -> {
                float bonus = BeastRules.howlBonus(rank);
                HOWLS.put(ownerId, new Howl(beastId, tick + BeastRules.PACK_HOWL_DURATION, bonus));
                if (howl == null || (beastHit && !howl.beast().equals(beastId))) {
                    event.setAmount(event.getAmount() * (1F + bonus));
                }
                for (LivingEntity ally : List.of(owner, beast)) {
                    ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, BeastRules.PACK_HOWL_DURATION));
                    particles(ally, ParticleTypes.HAPPY_VILLAGER);
                }
                beast.playSound(SoundEvents.WOLF_HOWL, 1F, 1F);
            }
            case SHADOW_PAW -> {
                event.setAmount(event.getAmount() + BeastRules.shadowDamage(rank, target.getHealth(),
                        bossTarget(target)));
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BeastRules.SHADOW_PAW_DURATION));
                target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, BeastRules.SHADOW_PAW_DURATION));
                particles(target, ParticleTypes.SQUID_INK);
                target.playSound(SoundEvents.CAT_HISS, 1F, .85F);
            }
            case WAR_TRAMPLE -> trample(owner, beast, target, rank);
            case SOUL_DOMINION -> dominion(owner, target, rank);
        }
    }

    private static List<LivingEntity> nearbyEnemies(ServerPlayer owner, LivingEntity center, double radius) {
        List<LivingEntity> targets = center.level().getEntitiesOfClass(LivingEntity.class,
                center.getBoundingBox().inflate(radius), other -> other != center
                        && center.distanceToSqr(other) <= radius * radius && enemy(owner, other));
        targets.add(center); // 主目标已通过 enemy，且只处理一次。
        return targets;
    }

    private static void trample(ServerPlayer owner, LivingEntity beast, LivingEntity center, int rank) {
        center.playSound(SoundEvents.RAVAGER_STEP, 1.5F, .85F);
        for (LivingEntity target : nearbyEnemies(owner, center, BeastRules.WAR_TRAMPLE_RADIUS)) {
            LivingEntity origin = target == center ? beast : center;
            target.knockback(1.25D, origin.getX() - target.getX(), origin.getZ() - target.getZ());
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, BeastRules.trampleSlowTicks(rank), 1));
            particles(target, ParticleTypes.CRIT);
            if (target == center) continue;
            int previous = target.invulnerableTime;
            IN_SKILL_EFFECT.set(true);
            try {
                target.invulnerableTime = 0;
                target.hurt(beast.damageSources().mobAttack(beast), BeastRules.trampleDamage(rank));
            } finally {
                target.invulnerableTime = previous;
                IN_SKILL_EFFECT.remove();
            }
        }
    }

    private static void dominion(ServerPlayer owner, LivingEntity center, int rank) {
        int duration = BeastRules.dominionTicks(rank);
        for (LivingEntity target : nearbyEnemies(owner, center, BeastRules.SOUL_DOMINION_RADIUS)) {
            target.addEffect(new MobEffectInstance(MobEffects.WITHER, duration, 1));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration));
            particles(target, ParticleTypes.SOUL);
        }
        owner.heal(BeastRules.dominionHeal(rank));
        center.playSound(SoundEvents.SOUL_ESCAPE, 1F, 1F);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (isInSkillSideEffect() || event.getEntity().level().isClientSide || event.getAmount() <= 0F) return;
        Entity source = event.getSource().getEntity();
        if (activeOwner(source) == null) source = event.getSource().getDirectEntity();
        ServerPlayer owner = activeOwner(source);
        if (owner == null || !(source instanceof LivingEntity beast) || !beast.isAlive()
                || getActiveBeast(owner) != beast || !enemy(owner, event.getEntity())) return;
        BeastEntry entry = BeastStableState.load(owner).getActiveEntry();
        if (entry == null || species(entry) != BeastSkill.WILD_INSTINCT) return;
        float ratio = BeastRules.wildRatio(entry.rank(BeastSkill.WILD_INSTINCT.id()));
        if (ratio > 0F) beast.heal(event.getAmount() * ratio);
    }

    /**
     * HIGHEST：免误伤 + 忠犬护主。
     *
     * <p>免误伤是双向的：主人打自己的兽、兽打主人都不结算。少了任何一边，
     * 玩家在混战里都会「一刀把自己养的兽砍死」。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        Entity attacker = event.getSource().getEntity();

        ServerPlayer master = activeOwner(attacker);
        if (master == null) master = activeOwner(event.getSource().getDirectEntity());
        if (master != null && friendly(master, victim)) {
            event.setCanceled(true);
            return;
        }
        if (attacker instanceof ServerPlayer owner && isOwnedBeastOf(victim, owner)) {
            event.setCanceled(true);
            return;
        }
        if (victim instanceof ServerPlayer owner && isOwnedBeastOf(attacker, owner)) {
            event.setCanceled(true);
            return;
        }

        if (!isInSkillSideEffect() && event.getAmount() > 0F) {
            if (tryDodge(victim)) {
                event.setCanceled(true);
                return;
            }
            if (master != null) {
                attack(event, master, true);
            } else if (attacker instanceof ServerPlayer player) {
                attack(event, player, false);
            }
        }

        if (!(victim instanceof ServerPlayer owner)) {
            return;
        }
        float amount = event.getAmount();
        if (amount < owner.getHealth()) {
            return;
        }

        BeastStableState state = BeastStableState.load(owner);
        int slot = state.activeSlot();
        if (slot < 0) {
            return;
        }
        BeastStableState.BeastEntry entry = state.getEntry(slot);
        if (entry == null || entry.rank(BeastRules.BeastSkill.LOYAL_GUARDIAN.id()) <= 0) {
            return;
        }
        long now = now(owner);
        if (entry.sleepRemaining(now) > 0) {
            return;
        }
        Entity active = getActiveBeast(owner);
        if (!(active instanceof LivingEntity beast) || !beast.isAlive()) {
            return;
        }

        // 挡下 30%：剩余 70% 仍可能致死——「护主」不是无敌，是替主人分摊
        event.setAmount(amount * (1.0F - BeastRules.LOYAL_GUARDIAN_BLOCK_RATIO));

        CompoundTag snapshot = new CompoundTag();
        beast.saveWithoutId(snapshot);
        BeastStableState.stripSpatialTags(snapshot);
        entry.setEntityNbt(snapshot);
        entry.setEntityType(EntityType.getKey(beast.getType()).toString());
        entry.setSleepUntilTick(now + SOUL_SLEEP_TICKS);

        UUID beastId = beast.getUUID();
        beast.discard();
        ACTIVE_ENTITY.remove(owner.getUUID());
        ENTITY_OWNER.remove(beastId);
        state.setActiveSlot(-1);
        BeastStableState.save(owner, state);
        sync(owner);
        notify(owner, "「" + entry.displayName() + "」替你挡下 30% 伤害，进入 45 秒灵魂休眠");
    }

    /**
     * HIGHEST：契约兽濒死 → 取消死亡、写快照、进入 45 秒灵魂休眠。
     *
     * <p>⚠ 必须同时 {@code setHealth(1.0F)}：{@code LivingDeathEvent} 是在伤害已经把血量
     * 打到 0 之后才发的，只取消事件的话实体下一 tick 会因为 0 血再次进入死亡路径。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBeastDying(LivingDeathEvent event) {
        LivingEntity dying = event.getEntity();
        if (dying.level().isClientSide) {
            return;
        }
        UUID ownerId = ENTITY_OWNER.get(dying.getUUID());
        if (ownerId == null && dying.getPersistentData().hasUUID(KEY_BEAST_OWNER)) {
            ownerId = dying.getPersistentData().getUUID(KEY_BEAST_OWNER);
        }
        if (ownerId == null || !dying.getUUID().equals(ACTIVE_ENTITY.get(ownerId))) {
            return;
        }
        MinecraftServer server = dying.getServer();
        ServerPlayer owner = server == null ? null : server.getPlayerList().getPlayer(ownerId);
        if (owner == null) {
            return;
        }

        // 不管能不能写回档案，都先阻止这次死亡：契约兽死了就是永久损失
        event.setCanceled(true);
        dying.setHealth(1.0F);

        BeastStableState state = BeastStableState.load(owner);
        BeastStableState.BeastEntry entry = state.getEntry(state.activeSlot());
        long now = now(owner);
        if (entry != null) {
            CompoundTag snapshot = new CompoundTag();
            dying.saveWithoutId(snapshot);
            BeastStableState.stripSpatialTags(snapshot);
            entry.setEntityNbt(snapshot);
            entry.setEntityType(EntityType.getKey(dying.getType()).toString());
            entry.setSleepUntilTick(now + SOUL_SLEEP_TICKS);
            state.setActiveSlot(-1);
            BeastStableState.save(owner, state);
            sync(owner);
            notify(owner, "「" + entry.displayName() + "」濒死，灵魂进入 45 秒休眠");
        }

        UUID beastId = dying.getUUID();
        dying.discard();
        ACTIVE_ENTITY.remove(ownerId);
        ENTITY_OWNER.remove(beastId);
    }

    /**
     * NORMAL：出战兽（或主人）击杀敌怪时给契约兽加经验。
     *
     * <p>「参战」的判定只看出战兽是否在主人 24 格内且存活——不做伤害归属统计，
     * 因为那需要逐 tick 记录伤害来源，收益是一个更精确的归属，代价是一张会泄漏的伤害表。
     * 30 秒单目标冷却负责挡住「拿一只刷经验的小怪反复刷」。</p>
     */
    @SubscribeEvent
    public static void onMonsterDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide) {
            return;
        }
        if (dead instanceof Player) {
            return;
        }
        if (ENTITY_OWNER.containsKey(dead.getUUID())) {
            return;
        }

        ServerPlayer owner = resolveOwner(event.getSource().getEntity());
        if (owner == null) {
            return;
        }
        long now = now(owner);
        Long ready = TARGET_XP_CD.get(dead.getUUID());
        if (ready != null && now < ready) {
            return;
        }

        BeastStableState state = BeastStableState.load(owner);
        int slot = state.activeSlot();
        if (slot < 0) {
            return;
        }
        Entity active = getActiveBeast(owner);
        if (!(active instanceof LivingEntity beast) || !beast.isAlive()) {
            return;
        }
        if (beast.distanceToSqr(owner) > XP_ATTEND_RANGE * XP_ATTEND_RANGE) {
            return;
        }
        BeastStableState.BeastEntry entry = state.getEntry(slot);
        if (entry == null) {
            return;
        }

        TARGET_XP_CD.put(dead.getUUID(), now + BeastRules.TARGET_XP_COOLDOWN_TICKS);
        if (TARGET_XP_CD.size() > 8192) {
            // 防御性清理：长跑服务器里被击杀实体 UUID 只增不减，超过阈值直接清空
            // （冷却丢失的代价只是少数怪可以早 30 秒再给经验）
            TARGET_XP_CD.clear();
        }

        boolean boss = dead.getType().is(SOUL_BEAST_TARGETS) || dead.getMaxHealth() >= 100.0F;
        int gain = boss ? 150 : 25;
        BeastRules.LevelProgress progress = BeastRules.addXp(
                entry.level(), entry.xp(), entry.skillPoints(), gain);
        entry.setLevel(progress.level());
        entry.setXp(progress.xp());
        entry.setSkillPoints(progress.skillPoints());
        BeastStableState.save(owner, state);
        // 经验条要实时动，所以每次都同步；整份兽栏 < 1KB，连续刷怪也可承受
        sync(owner);

        if (progress.levelsGained() > 0) {
            notify(owner, "「" + entry.displayName() + "」升到 Lv." + progress.level()
                    + "（+" + progress.levelsGained() + " 技能点）");
        }
    }

    /** 击杀者 → 主人：击杀者是玩家就是本人；是契约兽就查反向表。 */
    private static ServerPlayer resolveOwner(Entity killer) {
        if (killer instanceof ServerPlayer player) {
            return player;
        }
        if (killer == null) {
            return null;
        }
        UUID ownerId = ENTITY_OWNER.get(killer.getUUID());
        if (ownerId == null) {
            return null;
        }
        MinecraftServer server = killer.getServer();
        return server == null ? null : server.getPlayerList().getPlayer(ownerId);
    }

    public static boolean isOwnedBeastOf(Entity entity, ServerPlayer owner) {
        if (entity == null || owner == null) {
            return false;
        }
        return owner.getUUID().equals(ENTITY_OWNER.get(entity.getUUID()));
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    /** 当前维度优先，找不到再遍历所有维度（跨维度事件发生时旧维度实体还在旧 level 上）。 */
    private static Entity findEntityAnywhere(ServerPlayer player, UUID entityId) {
        if (player == null || entityId == null) {
            return null;
        }
        Entity local = player.serverLevel().getEntity(entityId);
        if (local != null) {
            return local;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level == player.serverLevel()) {
                continue;
            }
            Entity found = level.getEntity(entityId);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static long now(ServerPlayer player) {
        return player.serverLevel().getServer().overworld().getGameTime();
    }

    @SubscribeEvent
    public static void onChangeTarget(net.minecraftforge.event.entity.living.LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewTarget();
        if (target == null || event.getEntity().level().isClientSide) return;
        ServerPlayer owner = activeOwner(event.getEntity());
        if (owner != null && friendly(owner, target)) event.setNewTarget(null);
    }

    static ServerPlayer activeOwner(Entity entity) {
        if (entity == null || entity.getServer() == null) return null;
        UUID id = ENTITY_OWNER.get(entity.getUUID());
        return id == null ? null : entity.getServer().getPlayerList().getPlayer(id);
    }

    public static void stashIfIneligible(ServerPlayer player) {
        if (RangerBeastHandler.isPactRanger(player)) return;
        RangerBeastHandler.syncSleep(player);
        BeastStableState state = BeastStableState.load(player);
        if (state.activeSlot() < 0 && !ACTIVE_ENTITY.containsKey(player.getUUID())) return;
        stashActive(player, state, true);
        BeastStableState.save(player, state);
        sync(player);
    }

    static void migrateLegacy(ServerPlayer player) {
        UUID id = RangerBeastHandler.legacyId(player);
        if (id == null || !RangerBeastHandler.isPactRanger(player)) return;
        BeastStableState state = BeastStableState.load(player);
        for (var entry : state.entries()) {
            if (id.equals(entry.uuid())) {
                RangerBeastHandler.clearLegacy(player);
                return;
            }
        }
        if (state.canFit(false) && findEntityAnywhere(player, id) instanceof TamableAnimal pet) {
            enrollTamedPet(player, pet);
        }
    }

    public static void enrollTamedPet(ServerPlayer player, TamableAnimal pet) {
        if (!RangerBeastHandler.isPactRanger(player) || !pet.isAlive() || !pet.isTame()
                || !player.getUUID().equals(pet.getOwnerUUID()) || isOwnedBeastOf(pet, player)) return;
        BeastStableState state = BeastStableState.load(player);
        for (var existing : state.entries()) {
            if (existing.uuid().equals(pet.getUUID())) return;
        }
        if (!state.canFit(false)) {
            notify(player, "兽栏已满，按 B 键管理兽栏");
            return;
        }
        CompoundTag snapshot = new CompoundTag();
        pet.saveWithoutId(snapshot);
        BeastStableState.stripSpatialTags(snapshot);
        var entry = new BeastStableState.BeastEntry(pet.getUUID(), EntityType.getKey(pet.getType()).toString(),
                pet.hasCustomName() ? pet.getCustomName().getString() : "", snapshot, false);
        stashActive(player, state, true);
        state.addEntry(entry);
        pet.getPersistentData().putUUID(KEY_BEAST_OWNER, player.getUUID());
        applyModifiers(pet, entry);
        takeOverAi(pet, player);
        ACTIVE_ENTITY.put(player.getUUID(), pet.getUUID());
        ENTITY_OWNER.put(pet.getUUID(), player.getUUID());
        state.setActiveSlot(state.size() - 1);
        BeastStableState.save(player, state);
        if (pet.getUUID().equals(RangerBeastHandler.legacyId(player))) RangerBeastHandler.clearLegacy(player);
        sync(player);
        player.displayClientMessage(Component.translatable("isekai.message.beast_pact_bound", pet.getDisplayName()), true);
    }

    static long sleepTicks(ServerPlayer player, boolean feed) {
        BeastStableState state = BeastStableState.load(player);
        long now = now(player);
        var entry = state.nextSleeping(now);
        if (entry == null) return -1L;
        if (feed) {
            entry.setSleepUntilTick(Math.max(now, entry.sleepUntilTick() - RangerBeastHandler.FEED_REDUCE_TICKS));
            BeastStableState.save(player, state);
            sync(player);
        }
        return entry.sleepRemaining(now);
    }

    private static void notify(ServerPlayer player, String message) {
        player.displayClientMessage(Component.literal(message), true);
    }
}
