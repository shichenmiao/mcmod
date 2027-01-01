package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 游侠灵兽联动。新契约统一由兽栏管理，旧 UUID 与休眠快照仅供存量宠物迁移和回落。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RangerBeastHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/ranger_beast");

    /** 玩家 ForgeData 里的契约灵兽 UUID 键（{@code isekai:pact_beast_uuid}）。 */
    public static final String NBT_PACT_BEAST = "isekai:pact_beast_uuid";

    /** 灵魂休眠时长：45s。 */
    public static final int SLEEP_TICKS = 900;

    /** 喂一次肉缩短的休眠：15s（任务卡口径 300t）。 */
    public static final int FEED_REDUCE_TICKS = 300;

    /** 冲刺扑咬的搜索半径：24 格（陷阱可能在远处触发，灵兽要在合理距离内才能赶到）。 */
    public static final double DASH_RANGE = 24.0D;

    /** 灵兽没有攻击力属性时的保底值（原版猫/部分坐骑没有 attack_damage）。 */
    public static final float FALLBACK_BEAST_ATTACK = 6.0F;

    /** 扑咬伤害倍率：灵兽攻击力 × 3。 */
    public static final float DASH_DAMAGE_MULTIPLIER = 3.0F;

    /** 极限流挑衅半径：8 格。 */
    public static final double TAUNT_RADIUS = 8.0D;

    /** owner → beast UUID（内存缓存；持久化在 ForgeData）。 */
    private static final Map<UUID, UUID> PACT_BEAST = new HashMap<>();

    /** beast UUID → owner UUID（反向索引，让「这个受害者是不是某游侠的契约灵兽」是 O(1)）。 */
    private static final Map<UUID, UUID> BEAST_OWNER = new HashMap<>();

    /** owner → 休眠记录（主人下线也保留，重登后继续倒计时；停服时清空）。 */
    private static final Map<UUID, SleepRecord> SLEEPING = new HashMap<>();

    /**
     * 一条休眠记录。
     *
     * <p>字段按任务卡固定：{@code ownerUUID} / {@code entityTypeId} / {@code entityNbt} / {@code reviveAtTick}。
     * 额外保留 {@code entityTypeId} 是为了「实体类型被别的模组删掉」时能识别并丢弃这条记录，
     * 而不是让它永远卡在表里反复失败。</p>
     */
    private record SleepRecord(UUID ownerUUID, ResourceLocation entityTypeId,
                               CompoundTag entityNbt, long reviveAtTick) {
    }

    private static final Map<UUID, Integer> LAST_SLEEP_SECONDS = new HashMap<>();

    static void syncSleep(ServerPlayer player) {
        int seconds = isPactRanger(player) ? getSleepRemainingSeconds(player) : 0;
        int previous = LAST_SLEEP_SECONDS.getOrDefault(player.getUUID(), 0);
        if (previous == seconds) return;
        if (seconds == 0) LAST_SLEEP_SECONDS.remove(player.getUUID());
        else LAST_SLEEP_SECONDS.put(player.getUUID(), seconds);
        RangerTrapHandler.syncRanger(player);
    }

    private RangerBeastHandler() {
    }

    // ------------------------------------------------------------------
    // 对外：绑定查询
    // ------------------------------------------------------------------

    /**
     * 这名玩家是不是「游侠 + 已学灵兽契约」。
     *
     * <p>两个条件都要：职业换了但技能点没清的历史存档里，光看节点会出现「战士带着灵兽」。</p>
     */
    public static boolean isPactRanger(ServerPlayer player) {
        return player != null
                && PlayerData.getOath(player) == BloodOath.RANGER
                && SkillTreeData.has(player, SkillNode.BEAST_PACT);
    }

    /**
     * 玩家绑定的灵兽 UUID。
     *
     * <p>先查内存缓存，未命中再回读 ForgeData 并补缓存：服务端重启后缓存是空的，
     * 但玩家存档里的绑定还在，这一步保证「重启不丢契约」。</p>
     */
    public static UUID boundBeastId(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        Entity active = BeastStableHandler.getActiveBeast(player);
        return active != null ? active.getUUID() : legacyId(player);
    }

    static void clearLegacy(ServerPlayer player) {
        UUID id = PACT_BEAST.remove(player.getUUID());
        if (id != null) BEAST_OWNER.remove(id);
        PlayerData.tag(player).remove(NBT_PACT_BEAST);
    }

    static UUID legacyId(ServerPlayer player) {
        UUID cached = PACT_BEAST.get(player.getUUID());
        if (cached != null) {
            return cached;
        }
        CompoundTag tag = PlayerData.tag(player);
        if (!tag.hasUUID(NBT_PACT_BEAST)) {
            return null;
        }
        UUID stored = tag.getUUID(NBT_PACT_BEAST);
        PACT_BEAST.put(player.getUUID(), stored);
        BEAST_OWNER.put(stored, player.getUUID());
        return stored;
    }

    /**
     * 把一只已驯服的动物绑成玩家的契约灵兽。
     *
     * <p>先摘旧绑定再写新绑定：反向索引是按 beast UUID 建的，不摘旧值的话旧灵兽会永远
     * 被当成「某人的契约灵兽」继续吃免误伤。</p>
     */
    private static void bind(ServerPlayer player, TamableAnimal beast) {
        UUID old = PACT_BEAST.put(player.getUUID(), beast.getUUID());
        if (old != null && !old.equals(beast.getUUID())) {
            BEAST_OWNER.remove(old);
        }
        BEAST_OWNER.put(beast.getUUID(), player.getUUID());
        PlayerData.tag(player).putUUID(NBT_PACT_BEAST, beast.getUUID());
        LOGGER.info("[ranger_beast] 绑定契约灵兽 owner={} beast={} type={}",
                player.getGameProfile().getName(), beast.getUUID(),
                BuiltInRegistries.ENTITY_TYPE.getKey(beast.getType()));
    }

    /**
     * 反查「这只实体是哪个在线游侠的契约灵兽」，不是则 {@code null}。
     *
     * <p>反向索引未命中时用「实体自己的 owner UUID」去比对存档，这是重启后第一次受伤的必经路径；
     * 命中后立刻补进反向索引，后续判定就不再读 NBT。</p>
     */
    private static ServerPlayer ownerOfBoundBeast(Entity beast, MinecraftServer server) {
        if (beast == null || server == null) {
            return null;
        }
        ServerPlayer master = BeastStableHandler.activeOwner(beast);
        if (master != null) return master;
        UUID direct = BEAST_OWNER.get(beast.getUUID());
        if (direct != null) {
            ServerPlayer owner = server.getPlayerList().getPlayer(direct);
            if (owner != null) {
                return owner;
            }
            // 主人不在线：不删反向索引（主人可能只是断线），但这次判定按「无主」处理。
            return null;
        }
        if (!(beast instanceof OwnableEntity ownable)) {
            return null;
        }
        UUID ownerId = ownable.getOwnerUUID();
        if (ownerId == null) {
            return null;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        if (owner == null) {
            return null;
        }
        CompoundTag tag = PlayerData.tag(owner);
        if (!tag.hasUUID(NBT_PACT_BEAST) || !tag.getUUID(NBT_PACT_BEAST).equals(beast.getUUID())) {
            return null;
        }
        PACT_BEAST.put(ownerId, beast.getUUID());
        BEAST_OWNER.put(beast.getUUID(), ownerId);
        return owner;
    }

    /** 玩家当前活着的契约灵兽；找不到 / 已死返回 {@code null}。 */
    private static LivingEntity boundBeast(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        Entity active = BeastStableHandler.getActiveBeast(player);
        if (active instanceof LivingEntity living && living.isAlive()) return living;
        UUID id = legacyId(player);
        if (id == null) {
            return null;
        }
        Entity found = findEntity(player.serverLevel().getServer(), id);
        return found instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    /** 跨维度按 UUID 找实体（灵兽可能被主人留在别的维度）。 */
    private static Entity findEntity(MinecraftServer server, UUID id) {
        if (server == null || id == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntities().get(id);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 绑定入口
    // ------------------------------------------------------------------

    /** 不限制手。收编时保留原实体，重复交互交给原版处理。 */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || player.isSpectator()) {
            return;
        }
        if (!isPactRanger(player)) return;
        BeastStableHandler.migrateLegacy(player);
        if (!(event.getTarget() instanceof TamableAnimal beast)) {
            return;
        }
        if (!beast.isTame() || !player.getUUID().equals(beast.getOwnerUUID())) {
            return;
        }
        if (BeastStableHandler.isOwnedBeastOf(beast, player)) return;
        BeastStableHandler.enrollTamedPet(player, beast);
    }

    // ------------------------------------------------------------------
    // 喂肉减休眠 CD
    // ------------------------------------------------------------------

    /**
     * 契约灵兽休眠时，右键手持肉类可把休眠缩短 15s。
     *
     * <p>⚠ 坑：`Item#getFoodProperties()` 在 1.20.1 是 {@code @Deprecated}（1.20.5 起改成
     * DataComponent），但本项目基线是 1.20.1 + Forge 47.x，这里只能走它；将来升版本时
     * 这一处是唯一需要改成 {@code stack.getFoodProperties(player)} 的地方。</p>
     */
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || player.isSpectator()) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!isPactRanger(player) || !isMeat(stack)) return;
        long stableTicks = BeastStableHandler.sleepTicks(player, true);
        if (stableTicks >= 0) {
            finishFeeding(player, stack, stableTicks);
            event.setCanceled(true);
            return;
        }
        SleepRecord record = SLEEPING.get(player.getUUID());
        if (record == null) return;
        long now = serverTime(player);
        long remaining = record.reviveAtTick() - now;
        if (remaining <= 0L) {
            // 已经到点但还没被 20 tick 巡检复活：不消耗肉，直接提示。
            player.displayClientMessage(Component.translatable(
                    "isekai.message.beast_pact_reviving"), true);
            return;
        }
        // 至少留 1 tick，避免「减到 0 之后本轮不再被复活任务扫到」的边界。
        long nextAt = Math.max(now + 1L, record.reviveAtTick() - FEED_REDUCE_TICKS);
        SLEEPING.put(player.getUUID(), new SleepRecord(record.ownerUUID(), record.entityTypeId(),
                record.entityNbt(), nextAt));
        finishFeeding(player, stack, nextAt - now);
        event.setCanceled(true);
    }

    private static void finishFeeding(ServerPlayer player, ItemStack stack, long ticks) {
        syncSleep(player);
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        player.displayClientMessage(Component.translatable(
                "isekai.message.beast_pact_fed", seconds(ticks)), true);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.8F, 1.0F);
    }

    /** 肉类判定：先取食物属性，再问 {@code isMeat()}（原版给鱼/腐肉都标了肉）。 */
    private static boolean isMeat(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        FoodProperties food = stack.getItem().getFoodProperties();
        return food != null && food.isMeat();
    }

    // ------------------------------------------------------------------
    // 免主人误伤
    // ------------------------------------------------------------------

    /**
     * 主人打自己的契约灵兽 → 直接取消。
     *
     * <p>为什么放 {@link EventPriority#HIGHEST}：连「被取消前的其他监听器把伤害放大」也一并吞掉，
     * 免伤必须是最后一道门。来源要同时看 {@code getDirectEntity}（直接命中的箭/投掷物）
     * 与 {@code getEntity}（真正的施加者），否则「主人射出的箭」会漏判。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOwnerFriendlyFire(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        ServerPlayer owner = ownerOfBoundBeast(victim, victim.level().getServer());
        if (owner == null) {
            return;
        }
        Entity direct = event.getSource().getDirectEntity();
        Entity causing = event.getSource().getEntity();
        if (direct == owner || causing == owner) {
            event.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------
    // 濒死 → 45s 灵魂休眠
    // ------------------------------------------------------------------

    /**
     * 契约灵兽即将死亡 → 取消死亡、抓 NBT 快照、移除实体、记 45s 休眠。
     *
     * <p>顺序很重要：<b>先抓 NBT，再 cancel，最后 discard</b>。先 cancel 再抓的话，
     * 如果有个别监听器在 HIGHEST 之后又把 cancel 改回来，快照里的血量已经是 0，
     * 复活后表现是「刚出来就倒」。血量在复活时统一 {@code setHealth(max)} 覆盖，所以不必改快照。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBeastDeath(LivingDeathEvent event) {
        LivingEntity beast = event.getEntity();
        if (beast.level().isClientSide) {
            return;
        }
        MinecraftServer server = beast.level().getServer();
        ServerPlayer owner = ownerOfBoundBeast(beast, server);
        if (!isPactRanger(owner) || BeastStableHandler.isOwnedBeastOf(beast, owner)) {
            return;
        }
        CompoundTag snapshot = new CompoundTag();
        beast.saveWithoutId(snapshot);
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(beast.getType());
        snapshot.putString("id", typeId.toString());

        event.setCanceled(true);
        SLEEPING.put(owner.getUUID(), new SleepRecord(owner.getUUID(), typeId, snapshot,
                serverTime(owner) + SLEEP_TICKS));
        BEAST_OWNER.remove(beast.getUUID());
        beast.discard();
        syncSleep(owner);

        owner.displayClientMessage(Component.translatable(
                "isekai.message.beast_pact_sleep", seconds(SLEEP_TICKS)), true);
        owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.WOLF_WHINE, SoundSource.PLAYERS, 1.0F, 0.8F);
        LOGGER.info("[ranger_beast] 灵兽进入灵魂休眠 owner={} type={} reviveIn={}t",
                owner.getGameProfile().getName(), typeId, SLEEP_TICKS);
    }

    // ------------------------------------------------------------------
    // 周期任务：复活 / 挑衅
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        // 20 tick 一次的复活扫描；60 tick 一次的极限流挑衅（60 是 20 的整数倍，放在同一个门里）。
        if (tick % 20L != 0L) {
            return;
        }
        reviveDue(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (LAST_SLEEP_SECONDS.containsKey(player.getUUID()) || SLEEPING.containsKey(player.getUUID())) {
                syncSleep(player);
            }
        }
        if (tick % 60L == 0L) {
            tauntForExtremeRangers(server);
        }
    }

    /** 扫一遍到期休眠记录：主人在线且活着就复活；主人不在线则保留记录等重登。 */
    private static void reviveDue(MinecraftServer server) {
        if (SLEEPING.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        Iterator<Map.Entry<UUID, SleepRecord>> it = SLEEPING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, SleepRecord> entry = it.next();
            SleepRecord record = entry.getValue();
            if (record.reviveAtTick() > now) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (!isPactRanger(owner) || !owner.isAlive() || owner.isSpectator()) {
                // 主人在死亡界面 / 掉线：等下一次巡检。记录不删，否则灵兽永久丢失。
                continue;
            }
            if (revive(owner, record)) {
                it.remove();
            }
        }
    }

    /**
     * 在主人身边满血复活灵兽。
     *
     * <p>⚠ 坑 1：{@code EntityType.loadEntityRecursive} 会走完整的 {@code readAdditionalSaveData}，
     * 其中包含原版宠物的 Owner —— 这一点必须成立，否则复活出来的狼会变成无主野狼。</p>
     *
     * <p>⚠ 坑 2：新实体的 UUID 是重新生成的，所以这里用 {@link #bind} 覆盖绑定，
     * 而不是把旧 UUID 写进实体的 UUID 字段。</p>
     *
     * @return {@code true} 表示这条记录可以丢弃（成功，或类型已不存在）
     */
    private static boolean revive(ServerPlayer owner, SleepRecord record) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(record.entityTypeId());
        if (type == null) {
            // 实体类型被别的模组删了：丢弃记录，避免每 20 tick 空转。
            LOGGER.warn("[ranger_beast] 休眠记录的类型已不存在，丢弃记录 owner={} type={}",
                    owner.getGameProfile().getName(), record.entityTypeId());
            return true;
        }
        ServerLevel level = owner.serverLevel();
        Entity loaded = EntityType.loadEntityRecursive(record.entityNbt(), level, entity -> entity);
        if (!(loaded instanceof TamableAnimal beast)) {
            if (loaded != null) {
                loaded.discard();
            }
            LOGGER.warn("[ranger_beast] 休眠快照无法还原成 TamableAnimal，丢弃记录 owner={} type={}",
                    owner.getGameProfile().getName(), record.entityTypeId());
            return true;
        }
        // 1.20.1 的 Entity#getRandom() 返回 RandomSource（不是 java.util.Random），
        // 所以这里必须用 RandomSource 接；它的 nextDouble / nextFloat 与旧 API 同名同义。
        RandomSource random = owner.getRandom();
        double x = owner.getX() + (random.nextDouble() - 0.5D) * 2.0D;
        double z = owner.getZ() + (random.nextDouble() - 0.5D) * 2.0D;
        beast.moveTo(x, owner.getY(), z, owner.getYRot(), 0.0F);
        beast.setHealth(beast.getMaxHealth());
        // 不设持久化的话，主人在远处挂机时灵兽可能被原版自然清除。
        beast.setPersistenceRequired();
        if (!level.addFreshEntity(beast)) {
            LOGGER.warn("[ranger_beast] 灵兽复活加入世界失败 owner={} type={}",
                    owner.getGameProfile().getName(), record.entityTypeId());
            return false;
        }
        bind(owner, beast);
        BeastStableHandler.migrateLegacy(owner);
        owner.displayClientMessage(Component.translatable("isekai.message.beast_pact_revived"), true);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.WOLF_HOWL, SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.CRIT, beast.getX(), beast.getY() + 0.6D, beast.getZ(),
                18, 0.5D, 0.4D, 0.5D, 0.06D);
        LOGGER.info("[ranger_beast] 灵兽复活 owner={} type={}",
                owner.getGameProfile().getName(), record.entityTypeId());
        return true;
    }

    /**
     * 极限流协同：每 3s 让契约灵兽把 8 格内非 Boss 敌怪的仇恨抢过来。
     *
     * <p>极限游侠受伤翻倍、护甲 0 效率，最怕的是被一群怪各自锁头；灵兽血量高、有主人生死绑定，
     * 是天然的仇恨沙包。只对 {@link Enemy} 且非 Boss 的怪生效 —— 让灵兽去挑衅 Boss 等于送它进休眠。</p>
     */
    private static void tauntForExtremeRangers(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!isPactRanger(player)) {
                continue;
            }
            if (RangerEffects.school(SkillTreeData.learned(player)) != RangerEffects.School.EXTREME) {
                continue;
            }
            LivingEntity beast = boundBeast(player);
            if (beast == null || !beast.isAlive()) {
                continue;
            }
            AABB box = beast.getBoundingBox().inflate(TAUNT_RADIUS);
            for (Mob mob : beast.level().getEntitiesOfClass(Mob.class, box,
                    candidate -> candidate instanceof Enemy
                    && candidate.isAlive() && candidate != beast && !BeastStableHandler.friendly(player, candidate)
                            && !isBoss(candidate))) {
                mob.setTarget(beast);
            }
        }
    }

    // ------------------------------------------------------------------
    // 迅捷流协同：灵兽命中时帮主人叠印记
    // ------------------------------------------------------------------

    /**
     * 灵兽打到人时，50% 概率让主人侧的印记机制补一层（狩猎 / 电流印记）。
     *
     * <p>印记口径不在这里复制：{@link RangerHandler#applySwiftMarkFromBeast(ServerPlayer, LivingEntity)}
     * 已由游侠技能侧就位，本类只负责「事件筛选 + 概率」，具体叠哪种印记、叠多久由那边决定 ——
     * 将来调数值只需要改一处，不会出现「灵兽版」与「玩家版」两套印记。</p>
     */
    @SubscribeEvent
    public static void onBeastHurt(LivingHurtEvent event) {
        if (BeastStableHandler.isInSkillSideEffect()) return;
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        ServerPlayer owner = ownerOfBoundBeast(event.getSource().getEntity(), victim.getServer());
        if (owner == null) owner = ownerOfBoundBeast(event.getSource().getDirectEntity(), victim.getServer());
        if (!isPactRanger(owner) || BeastStableHandler.friendly(owner, victim)) {
            return;
        }
        Entity active = BeastStableHandler.getActiveBeast(owner);
        if (active != null && active != event.getSource().getEntity() && active != event.getSource().getDirectEntity()) {
            return;
        }
        if (RangerEffects.school(SkillTreeData.learned(owner)) != RangerEffects.School.SWIFT) {
            return;
        }
        if (owner.getRandom().nextFloat() >= 0.5F) {
            return;
        }
        applySwiftMarkFromBeast(owner, victim);
    }

    /** 印记落地处：直接委托游侠技能侧的统一入口（见上方注释）。 */
    private static void applySwiftMarkFromBeast(ServerPlayer owner, LivingEntity target) {
        RangerHandler.applySwiftMarkFromBeast(owner, target);
    }

    // ------------------------------------------------------------------
    // 公开联动接口（供狩猎陷阱调用）
    // ------------------------------------------------------------------

    /**
     * 狩猎陷阱触发时召唤契约灵兽冲刺扑咬。
     *
     * <p>由 {@link RangerTrapHandler} 在 {@code HUNTING_TRAP} 结算时调用。距离超过
     * {@link #DASH_RANGE} 时<b>静默不扑</b>：直接瞬移 24 格以上会把灵兽从主人身边抢走，
     * 而且那种「全场任意点瞬移」在多人服上等于一个免费的传送技能。</p>
     */
    public static void dashAttackTarget(ServerPlayer owner, LivingEntity target) {
        if (owner == null || target == null || !target.isAlive()) {
            return;
        }
        if (!isPactRanger(owner)) {
            return;
        }
        LivingEntity beast = boundBeast(owner);
        if (BeastStableHandler.friendly(owner, target)) return;
        if (beast == null || beast.level() != target.level()) {
            return;
        }
        if (beast.distanceToSqr(target) > DASH_RANGE * DASH_RANGE) {
            return;
        }
        // 冲到目标身侧 0.9 格：吸到目标脚下会和目标重叠，原版击退会把灵兽推出去。
        Vec3 dir = new Vec3(target.getX() - beast.getX(), 0.0D, target.getZ() - beast.getZ());
        if (dir.lengthSqr() > 1.0E-4D) {
            dir = dir.normalize().scale(0.9D);
        }
        beast.teleportTo(target.getX() - dir.x, target.getY(), target.getZ() - dir.z);
        if (beast instanceof Mob mob) {
            mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
        }
        float attack = beast.getAttribute(Attributes.ATTACK_DAMAGE) == null ? FALLBACK_BEAST_ATTACK
                : (float) beast.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (attack <= 0.0F) {
            attack = FALLBACK_BEAST_ATTACK;
        }
        var entry = BeastStableHandler.isOwnedBeastOf(beast, owner)
                ? BeastStableState.load(owner).getActiveEntry() : null;
        float damage = attack * (entry == null ? DASH_DAMAGE_MULTIPLIER
                : BeastRules.dashDamageMultiplier(entry.rank(BeastRules.BeastSkill.SWIFT_POUNCE.id())));
        // 清 invulnerableTime：陷阱的伤害与扑咬可能在同一 tick 结算，不清的话扑咬会被原版无敌帧吞掉。
        target.invulnerableTime = 0;
        // 保留兽为伤害来源，扑咬和普攻共用兽栏的 Hurt / Damage 事件。
        target.hurt(owner.damageSources().mobAttack(beast), damage);
        if (target.level() instanceof ServerLevel level) {
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.WOLF_AMBIENT, SoundSource.PLAYERS, 1.0F, 0.9F);
            level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 0.8D, target.getZ(),
                    14, 0.4D, 0.3D, 0.4D, 0.05D);
        }
    }

    /**
     * 剩余休眠秒数（0 表示未休眠 / 已到点）。{@link RangerTrapHandler} 用它填同步包。
     *
     * <p>向上取整：910 tick 剩余报 46s 而不是 45s，避免「显示 0 秒但还要等一 tick」。</p>
     */
    public static int getSleepRemainingSeconds(ServerPlayer owner) {
        if (owner == null) {
            return 0;
        }
        long stableTicks = BeastStableHandler.sleepTicks(owner, false);
        if (stableTicks > 0) return seconds(stableTicks);
        SleepRecord record = SLEEPING.get(owner.getUUID());
        if (record == null) {
            return 0;
        }
        long remaining = record.reviveAtTick() - serverTime(owner);
        if (remaining <= 0L) {
            return 0;
        }
        return (int) Math.max(1L, (remaining + 19L) / 20L);
    }

    /** 玩家此刻是否处在「灵兽休眠」里（命令 / 调试用）。 */
    public static boolean isBeastSleeping(ServerPlayer owner) {
        return getSleepRemainingSeconds(owner) > 0;
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    /**
     * 登出：清内存运行表，<b>但保留休眠记录</b>。
     *
     * <p>如果登出也清休眠记录，玩家「灵兽濒死 → 掉线 → 重登」就会永久失去契约灵兽。
     * 休眠记录只在停服时清（{@link #reset}），因为 gameTime 跟着存档走。</p>
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        LAST_SLEEP_SECONDS.remove(id);
        UUID beastId = PACT_BEAST.remove(id);
        if (beastId != null) {
            BEAST_OWNER.remove(beastId);
        }
    }

    /** 停服：全部内存表清空（含休眠记录，见 {@link #onLoggedOut}）。 */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        reset();
    }

    public static void reset() {
        LAST_SLEEP_SECONDS.clear();
        PACT_BEAST.clear();
        BEAST_OWNER.clear();
        SLEEPING.clear();
    }

    // ------------------------------------------------------------------
    // 小工具
    // ------------------------------------------------------------------

    /** 统一时钟：主世界 gameTime（陷阱 / 休眠 / 冷却都按它算，跨维度不会错位）。 */
    private static long serverTime(ServerPlayer player) {
        MinecraftServer server = player.serverLevel().getServer();
        return server == null ? player.serverLevel().getGameTime() : server.overworld().getGameTime();
    }

    /** tick → 秒（向上取整，用于提示文案）。 */
    public static int seconds(long ticks) {
        long clamped = Math.max(0L, ticks);
        return (int) ((clamped + 19L) / 20L);
    }

    /**
     * Boss 判定：复用刺客侧唯一口径（末影龙 / 凋灵 / 最大生命达阈值）。
     *
     * <p>不在这里再写一份 {@code maxHealth >= 100}：本项目已经有 {@link AssassinHandler#isBoss}，
     * 第三份 Boss 口径只会在将来某次平衡调整后与另外两份分叉。</p>
     */
    public static boolean isBoss(LivingEntity entity) {
        return AssassinHandler.isBoss(entity);
    }

    /** 这个 UUID 是否在某位在线游侠的契约里（供其它模块做「别打它」类判定）。 */
    public static boolean isBoundToRanger(Entity entity) {
        return entity != null && (BeastStableHandler.activeOwner(entity) != null || BEAST_OWNER.containsKey(entity.getUUID()));
    }

    /** 调试：当前有多少条休眠记录（{@code /isekai} 诊断用，别在热路径里调）。 */
    public static int sleepingCount() {
        return SLEEPING.size();
    }

    /** 调试：当前缓存了多少条绑定（{@code /isekai} 诊断用）。 */
    public static int boundCount() {
        return PACT_BEAST.size();
    }
}
