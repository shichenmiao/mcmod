package com.example.isekai_life.skill;

import com.example.isekai_life.data.PlayerData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 游侠兽栏的持久化状态：出战槽位、容量、以及每条契约兽的灵魂快照。
 *
 * <h2>存在哪里</h2>
 * <p>整体挂在 {@link PlayerData#tag(net.minecraft.world.entity.player.Player)} 的
 * {@value #NBT_ROOT} 下（ForgeData）。和本工程其它玩家状态同一个口径：随玩家存档自动读写，
 * 不需要 Capability、不需要 attach 事件；死亡克隆时由 {@code PlayerData.copyFrom} 的
 * {@code merge} 一并带过去。</p>
 *
 * <h2>为什么每条都存「实体快照」</h2>
 * <p>契约兽不是常驻实体：收进兽栏时把它 {@code saveWithoutId} 成一份 NBT，出战再用
 * {@code EntityType.loadEntityRecursive} 复原。这样跨维度、退游、服务器重启都不会丢兽，
 * 也不需要在世界里留一个「待加载实体」的占位。</p>
 *
 * <p>⚠ <b>空间字段必须剥掉</b>：NBT 里的 {@code Pos} / {@code Motion} / {@code Rotation} /
 * {@code Dimension} / {@code UUID} 一旦跟着快照走，复制到别的维度/位置就会把兽刷在旧坐标，
 * 甚至出现两个同 UUID 的实体（原版会拒绝加载，表现为「契约兽消失」）。所以统一走
 * {@link #stripSpatialTags(CompoundTag)}。</p>
 */
public final class BeastStableState {

    /** 玩家 ForgeData 下的根键。 */
    public static final String NBT_ROOT = "isekai:beast_stable";

    private static final String K_ACTIVE_SLOT = "active_slot";
    private static final String K_CAPACITY = "capacity";
    private static final String K_BEASTS = "beasts";

    private static final String K_UUID = "uuid";
    private static final String K_ENTITY_TYPE = "entity_type";
    private static final String K_CUSTOM_NAME = "custom_name";
    private static final String K_ENTITY_NBT = "entity_nbt";
    private static final String K_LEVEL = "level";
    private static final String K_XP = "xp";
    private static final String K_SKILL_POINTS = "skill_points";
    private static final String K_LEARNED_SKILLS = "learned_skills";
    private static final String K_SKILL_CD = "skill_cd_until_tick";
    private static final String K_SLEEP_UNTIL = "sleep_until_tick";
    private static final String K_BOSS_SOUL = "is_boss_soul";

    private int activeSlot = -1;
    private int capacity = BeastRules.DEFAULT_CAPACITY;
    private final List<BeastEntry> entries = new ArrayList<>();

    public BeastStableState() {
    }

    // ------------------------------------------------------------------
    // 读写入口
    // ------------------------------------------------------------------

    /** 从玩家 ForgeData 读；没初始化过时返回一份空兽栏（不写盘）。 */
    public static BeastStableState load(ServerPlayer player) {
        CompoundTag root = PlayerData.tag(player);
        if (!root.contains(NBT_ROOT, Tag.TAG_COMPOUND)) {
            return new BeastStableState();
        }
        return fromNetworkTag(root.getCompound(NBT_ROOT));
    }

    /** 把兽栏写回玩家 ForgeData（整份覆盖，这是唯一的写入口）。 */
    public static void save(ServerPlayer player, BeastStableState state) {
        if (player == null || state == null) {
            return;
        }
        PlayerData.tag(player).put(NBT_ROOT, state.toNetworkTag());
    }

    /**
     * 剥离会让实体「带着旧位置/旧身份」复活的空间字段。
     *
     * <p>这五个键是硬性要求，少剥一个的后果：</p>
     * <ul>
     *   <li>{@code Pos} —— 兽会被刷回收服时那个坐标（甚至另一个维度的同一坐标）；</li>
     *   <li>{@code Motion} —— 出战时带着收服瞬间的速度飞出去；</li>
     *   <li>{@code Rotation} —— 朝向错乱（影响 OwnerHurtTargetGoal 的视线判定）；</li>
     *   <li>{@code Dimension} —— 跨维度复原时实体被塞回旧维度；</li>
     *   <li>{@code UUID} —— 两个同 UUID 实体，原版拒绝加载，表现为「契约兽凭空消失」。</li>
     * </ul>
     */
    public static void stripSpatialTags(CompoundTag tag) {
        if (tag == null) {
            return;
        }
        tag.remove("Pos");
        tag.remove("Motion");
        tag.remove("Rotation");
        tag.remove("Dimension");
        tag.remove("UUID");
    }

    // ------------------------------------------------------------------
    // 序列化（存档与网络共用同一份格式）
    // ------------------------------------------------------------------

    /** 序列化成 CompoundTag（存盘与下行同步的唯一格式）。 */
    public CompoundTag toNetworkTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt(K_ACTIVE_SLOT, activeSlot);
        tag.putInt(K_CAPACITY, capacity());
        ListTag list = new ListTag();
        for (BeastEntry entry : entries) {
            list.add(entry.toTag());
        }
        tag.put(K_BEASTS, list);
        return tag;
    }

    /** 反序列化；任何字段缺失/越界都退化成安全默认值（老档、被改过的包都不能让界面崩）。 */
    public static BeastStableState fromNetworkTag(CompoundTag tag) {
        BeastStableState state = new BeastStableState();
        if (tag == null) {
            return state;
        }
        state.capacity = clampCapacity(tag.getInt(K_CAPACITY) == 0
                ? BeastRules.DEFAULT_CAPACITY
                : tag.getInt(K_CAPACITY));
        ListTag list = tag.getList(K_BEASTS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            state.entries.add(BeastEntry.fromTag(list.getCompound(i)));
        }
        int active = tag.getInt(K_ACTIVE_SLOT);
        // 越界的出战索引直接作废：它只会让界面显示「第 7 只」而实际没有
        state.activeSlot = active >= 0 && active < state.entries.size() ? active : -1;
        return state;
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    public BeastEntry nextSleeping(long now) {
        BeastEntry next = null;
        for (BeastEntry entry : entries) {
            if (entry.sleepRemaining(now) > 0
                    && (next == null || entry.sleepUntilTick() < next.sleepUntilTick())) {
                next = entry;
            }
        }
        return next;
    }

    public int activeSlot() {
        return activeSlot;
    }

    /** 设置出战槽位；非法值一律按 -1（没有出战兽）处理。 */
    public void setActiveSlot(int slot) {
        this.activeSlot = slot >= 0 && slot < entries.size() ? slot : -1;
    }

    public int capacity() {
        return clampCapacity(capacity);
    }

    public void setCapacity(int capacity) {
        this.capacity = clampCapacity(capacity);
    }

    public List<BeastEntry> entries() {
        return Collections.unmodifiableList(entries);
    }

    public int size() {
        return entries.size();
    }

    public boolean isValidSlot(int slot) {
        return slot >= 0 && slot < entries.size();
    }

    public BeastEntry getEntry(int slot) {
        return isValidSlot(slot) ? entries.get(slot) : null;
    }

    /** 当前出战的那条；没有则 null。 */
    public BeastEntry getActiveEntry() {
        return getEntry(activeSlot);
    }

    /** 已占用格数：普通 1 格、Boss 魂兽 2 格。 */
    public int usedSlots() {
        int used = 0;
        for (BeastEntry entry : entries) {
            used += BeastRules.slotCost(entry.isBossSoul());
        }
        return used;
    }

    /** 再收一只（Boss 或普通）是否放得下。 */
    public boolean canFit(boolean isBossSoul) {
        return usedSlots() + BeastRules.slotCost(isBossSoul) <= capacity();
    }

    // ------------------------------------------------------------------
    // 变更
    // ------------------------------------------------------------------

    public void addEntry(BeastEntry entry) {
        if (entry != null) {
            entries.add(entry);
        }
    }

    /**
     * 删除指定槽位，并修正出战索引。
     *
     * <p>两种修正缺一不可：删掉的正是出战兽 → 出战索引清零；
     * 删掉的是出战兽前面的槽 → 索引要减一，否则玩家会「点着第 2 只，实际出战第 3 只」。</p>
     *
     * @return 被删掉的条目；槽位非法时 null
     */
    public BeastEntry removeEntry(int index) {
        if (!isValidSlot(index)) {
            return null;
        }
        BeastEntry removed = entries.remove(index);
        if (activeSlot == index) {
            activeSlot = -1;
        } else if (activeSlot > index) {
            activeSlot--;
        }
        return removed;
    }

    private static int clampCapacity(int value) {
        return Math.max(BeastRules.DEFAULT_CAPACITY, Math.min(BeastRules.MAX_CAPACITY, value));
    }

    // ------------------------------------------------------------------
    // 单条契约兽
    // ------------------------------------------------------------------

    /**
     * 一条契约兽的灵魂档案。字段与 {@code entity_nbt} 分工明确：
     * 等级/技能/休眠是<b>本系统</b>的成长数据，{@code entity_nbt} 只是「复原实体用的模板」。
     */
    public static final class BeastEntry {

        private UUID uuid = new UUID(0L, 0L);
        private String entityType = "";
        private String customName = "";
        private CompoundTag entityNbt = new CompoundTag();
        private int level = 1;
        private int xp;
        private int skillPoints;
        private final CompoundTag learnedSkills = new CompoundTag();
        private long skillCooldownUntilTick;
        private long sleepUntilTick;
        private boolean bossSoul;

        public BeastEntry() {
        }

        public BeastEntry(UUID uuid, String entityType, String customName, CompoundTag entityNbt, boolean bossSoul) {
            this.uuid = uuid == null ? new UUID(0L, 0L) : uuid;
            this.entityType = entityType == null ? "" : entityType;
            this.customName = customName == null ? "" : customName;
            this.entityNbt = entityNbt == null ? new CompoundTag() : entityNbt.copy();
            this.bossSoul = bossSoul;
        }

        public UUID uuid() {
            return uuid;
        }

        public void setUuid(UUID uuid) {
            this.uuid = uuid == null ? new UUID(0L, 0L) : uuid;
        }

        public String entityType() {
            return entityType;
        }

        public void setEntityType(String entityType) {
            this.entityType = entityType == null ? "" : entityType;
        }

        public String customName() {
            return customName;
        }

        public void setCustomName(String customName) {
            this.customName = customName == null ? "" : customName;
        }

        public CompoundTag entityNbt() {
            return entityNbt;
        }

        public void setEntityNbt(CompoundTag tag) {
            this.entityNbt = tag == null ? new CompoundTag() : tag.copy();
        }

        public int level() {
            return level;
        }

        public void setLevel(int level) {
            this.level = BeastRules.clampLevel(level);
            if (this.level >= BeastRules.MAX_LEVEL) {
                this.xp = 0;
            }
        }

        public int xp() {
            return xp;
        }

        public void setXp(int xp) {
            this.xp = Math.max(0, xp);
        }

        public int skillPoints() {
            return skillPoints;
        }

        public void setSkillPoints(int points) {
            this.skillPoints = Math.max(0, points);
        }

        /** 某个技能当前等级（未学 = 0）。 */
        public int rank(String skillId) {
            return skillId == null ? 0 : Math.max(0, learnedSkills.getInt(skillId));
        }

        /** 直接设置技能等级（0 = 移除）。 */
        public void setRank(String skillId, int rank) {
            if (skillId == null || skillId.isEmpty()) {
                return;
            }
            int clamped = Math.max(0, rank);
            if (clamped == 0) {
                learnedSkills.remove(skillId);
            } else {
                learnedSkills.putInt(skillId, clamped);
            }
        }

        /** 已学技能的只读副本（给界面遍历用，防止外部改内部 NBT）。 */
        public CompoundTag learnedSkills() {
            return learnedSkills.copy();
        }

        public long skillCooldownUntilTick() {
            return skillCooldownUntilTick;
        }

        public void setSkillCooldownUntilTick(long tick) {
            skillCooldownUntilTick = Math.max(0L, tick);
        }

        public long skillCooldownRemaining(long now) {
            return Math.max(0L, skillCooldownUntilTick - now);
        }

        public long sleepUntilTick() {
            return sleepUntilTick;
        }

        public void setSleepUntilTick(long tick) {
            this.sleepUntilTick = Math.max(0L, tick);
        }

        /** 还要休眠多少 tick（0 = 可出战）。 */
        public long sleepRemaining(long now) {
            return Math.max(0L, sleepUntilTick - now);
        }

        public boolean isBossSoul() {
            return bossSoul;
        }

        public void setBossSoul(boolean bossSoul) {
            this.bossSoul = bossSoul;
        }

        /** 界面显示名：自定义名优先，否则退回实体类型短名。 */
        public String displayName() {
            if (!customName.isEmpty()) {
                return customName;
            }
            return entityType.isEmpty() ? "未知契约兽" : entityType;
        }

        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID(K_UUID, uuid);
            tag.putString(K_ENTITY_TYPE, entityType);
            tag.putString(K_CUSTOM_NAME, customName);
            tag.put(K_ENTITY_NBT, entityNbt.copy());
            tag.putInt(K_LEVEL, BeastRules.clampLevel(level));
            tag.putInt(K_XP, Math.max(0, xp));
            tag.putInt(K_SKILL_POINTS, Math.max(0, skillPoints));
            tag.put(K_LEARNED_SKILLS, learnedSkills.copy());
            tag.putLong(K_SKILL_CD, skillCooldownUntilTick);
            tag.putLong(K_SLEEP_UNTIL, Math.max(0L, sleepUntilTick));
            tag.putBoolean(K_BOSS_SOUL, bossSoul);
            return tag;
        }

        public static BeastEntry fromTag(CompoundTag tag) {
            BeastEntry entry = new BeastEntry();
            if (tag == null) {
                return entry;
            }
            if (tag.hasUUID(K_UUID)) {
                entry.uuid = tag.getUUID(K_UUID);
            }
            entry.entityType = tag.getString(K_ENTITY_TYPE);
            entry.customName = tag.getString(K_CUSTOM_NAME);
            entry.entityNbt = tag.getCompound(K_ENTITY_NBT).copy();
            entry.level = BeastRules.clampLevel(tag.contains(K_LEVEL) ? tag.getInt(K_LEVEL) : 1);
            entry.xp = Math.max(0, tag.getInt(K_XP));
            if (entry.level >= BeastRules.MAX_LEVEL) {
                entry.xp = 0;
            }
            entry.skillPoints = Math.max(0, tag.getInt(K_SKILL_POINTS));
            // 只保留认识的技能：删掉某个技能后，老档里的 rank 不该继续出现在界面上
            CompoundTag learned = tag.getCompound(K_LEARNED_SKILLS);
            for (String key : learned.getAllKeys()) {
                if (BeastRules.byId(key) != null && learned.getInt(key) > 0) {
                    entry.learnedSkills.putInt(key, learned.getInt(key));
                }
            }
            entry.setSkillCooldownUntilTick(tag.getLong(K_SKILL_CD));
            entry.sleepUntilTick = Math.max(0L, tag.getLong(K_SLEEP_UNTIL));
            entry.bossSoul = tag.getBoolean(K_BOSS_SOUL);
            return entry;
        }
    }
}
