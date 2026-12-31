package com.example.isekai_life.data;

import com.example.isekai_life.Config;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * 每玩家的持久化数据，落在 Forge 的 {@code Entity#getPersistentData()} 上。
 *
 * <h2>为什么用 ForgeData 而不是 Capability</h2>
 * <ul>
 *   <li>ForgeData 自动随实体存档读写，不需要注册 provider、不需要 attach 事件、
 *       也不会出现「Capability 没挂上」这种静默失败。</li>
 *   <li>数据只有 4 个标量，用 Capability 是十几倍样板换零收益。</li>
 *   <li>注意：ForgeData <b>不会</b>在死亡克隆时自动跨玩家复制，所以
 *       {@code PlayerEvent.Clone} 里必须显式 {@link #copyFrom(Player, Player)}。</li>
 * </ul>
 *
 * <h2>刻意不存的字段</h2>
 * 「技能是否生效」<b>不入档</b>——它永远是 {@code oath == BERSERKER} 的推导值。
 * 一旦把它存下来，就会出现「状态说开着、属性修饰器却不在」的分叉，那是最难查的一类 bug。
 */
public final class PlayerData {

    /** 当前血誓的字符串 id。 */
    public static final String NBT_OATH = "isekai:oath";
    /** 剩余技能点。 */
    public static final String NBT_POINTS = "isekai:points";
    /** 额外血量当前值（double，避免整数截断让 0.5 点伤害永远扣不掉）。 */
    public static final String NBT_POOL = "isekai:pool";
    /** 额外血量上限，由护甲推导出来的缓存值。 */
    public static final String NBT_CAP = "isekai:cap";
    /** 存档结构版本，用来给老档做迁移；同时充当「这个玩家初始化过没有」的哨兵。 */
    public static final String NBT_SCHEMA = "isekai:schema";
    /** 刺客的「影子形态」开关（侧键切换）。true = 隐身中。 */
    public static final String NBT_SHADOW = "isekai:shadow";
    /** 「暗影天性」的剩余使用次数（完美闪避后 +1，上限见 AssassinRules.INSTINCT_MAX_CHARGES）。 */
    public static final String NBT_SHADOW_CHARGES = "isekai:shadow_charges";
    /** 「暗影天性」那一次隐身是否正在进行（用完即 false，没有时长限制）。 */
    public static final String NBT_INSTINCT_ACTIVE = "isekai:shadow_instinct_active";
    /** 「瞬影杀」的冷却结束游戏刻（long；0 = 从未用过，立刻可用）。 */
    public static final String NBT_BLINK_READY = "isekai:blink_ready";
    /** 「暗影斗篷」的冷却结束游戏刻（long；0 = 从未用过）。 */
    public static final String NBT_CLOAK_READY = "isekai:cloak_ready";

    /** 极限切割（显形处决）的冷却结束游戏刻（long；0 = 从未用过）。 */
    public static final String NBT_EXTREME_SLASH_READY = "isekai:extreme_slash_ready";

    /**
     * 已经通过「等级里程碑」发放过的技能点数（上限 {@code Config.MAX_MILESTONE_POINTS}）。
     *
     * <p>⚠ 必须跨死亡保留：迁到新实体时若归零，玩家下次升级会<b>重复</b>拿到里程碑点数，
     * 等于「死一次就能刷技能点」。所以 {@link #copyFrom} 里显式复制它。</p>
     */
    public static final String NBT_MILESTONE_GRANTED = "isekai:milestone_granted";

    /**
     * 「技能点卷轴」已经成功使用的次数（上限 {@code Config.MAX_SCROLL_POINTS}）。
     *
     * <p>同样必须跨死亡保留，否则每次死亡都能把卷轴额度刷回去。</p>
     */
    public static final String NBT_SCROLL_USED = "isekai:scroll_used";

    /**
     * 定位魔符的锚点方块坐标（由 {@code glyph.GlyphHandler} 自己读写，格式归它管）。
     *
     * <p>这里声明常量只为一件事：{@link #copyFrom} 时把这个键一并带过去。它不属于本类的
     * schema 迁移（v10 曾清理过旧值，见 {@link #migrate}），但死亡克隆时丢掉它会让玩家
     * 「死后魔符找不到之前记下的点」——那是实机可感知的回归。</p>
     */
    public static final String NBT_GLYPH_ANCHOR = "isekai:glyph_anchor";

    /** 当前数据版本。每次新增字段都要 +1，并在 {@link #migrate} 里补默认值。 */
    public static final int SCHEMA_VERSION = 12;

    private PlayerData() {
    }

    /** 直接拿到活的 NBT 容器，写进去就等于改数据（不需要再 set 回去）。 */
    public static CompoundTag tag(Player player) {
        return player.getPersistentData();
    }

    // ------------------------------------------------------------------
    // 血誓
    // ------------------------------------------------------------------

    public static BloodOath getOath(Player player) {
        return BloodOath.byId(tag(player).getString(NBT_OATH));
    }

    public static void setOath(Player player, BloodOath oath) {
        tag(player).putString(NBT_OATH, oath.id());
    }

    // ------------------------------------------------------------------
    // 技能点
    // ------------------------------------------------------------------

    public static int getPoints(Player player) {
        return tag(player).getInt(NBT_POINTS);
    }

    public static void setPoints(Player player, int points) {
        tag(player).putInt(NBT_POINTS, Math.max(0, points));
    }

    // ------------------------------------------------------------------
    // 额外血量（池）
    // ------------------------------------------------------------------

    public static double getPool(Player player) {
        return tag(player).getDouble(NBT_POOL);
    }

    public static void setPool(Player player, double value) {
        tag(player).putDouble(NBT_POOL, Math.max(0.0D, value));
    }

    public static double getCap(Player player) {
        return tag(player).getDouble(NBT_CAP);
    }

    public static void setCap(Player player, double value) {
        tag(player).putDouble(NBT_CAP, Math.max(0.0D, value));
    }

    // ------------------------------------------------------------------
    // 刺客「影子形态」（v3 新增：从「潜行自动隐身」改成侧键手动开关）
    // ------------------------------------------------------------------

    /**
     * 影子形态是否开启。
     *
     * <p>这是<b>用户意图</b>（开关状态），不是「当前是不是隐身」的推导值——隐身效果会被
     * 「被锁定发现」临时打断，但开关本身不该跟着抖，否则玩家要反复按侧键。</p>
     */
    public static boolean isShadowForm(Player player) {
        return tag(player).getBoolean(NBT_SHADOW);
    }

    public static void setShadowForm(Player player, boolean value) {
        tag(player).putBoolean(NBT_SHADOW, value);
    }

    // ------------------------------------------------------------------
    // 暗影天性（v4 新增：完美闪避攒 1 次机会，侧键消耗一次限时隐身）
    // ------------------------------------------------------------------

    /** 剩余使用次数（0 或 1；上限由 AssassinRules 控制，这里只做读写）。 */
    public static int getShadowCharges(Player player) {
        return Math.max(0, tag(player).getInt(NBT_SHADOW_CHARGES));
    }

    public static void setShadowCharges(Player player, int value) {
        tag(player).putInt(NBT_SHADOW_CHARGES, Math.max(0, value));
    }

    /**
     * 「暗影天性」的那一次隐身是否在进行。
     *
     * <p>它不是「限时 buff」而是一次<b>一次性状态</b>：消耗机会进入，出手（造成伤害/处决）、
     * 死亡、或玩家主动退出时结束。所以这里只存布尔，不存到期刻。</p>
     */
    public static boolean isInstinctActive(Player player) {
        return tag(player).getBoolean(NBT_INSTINCT_ACTIVE);
    }

    public static void setInstinctActive(Player player, boolean value) {
        tag(player).putBoolean(NBT_INSTINCT_ACTIVE, value);
    }

    // ------------------------------------------------------------------
    // 瞬影杀（v6 新增：主动技能，冷却存「结束游戏刻」而不是倒计时）
    // ------------------------------------------------------------------

    /**
     * 冷却结束的游戏刻（0 = 从未用过）。
     *
     * <p>存绝对刻而不是剩余 tick：剩余 tick 需要每 tick 递减（多一处写盘），
     * 而且离线/重进后语义会变得模糊。绝对刻与 {@code level.getGameTime()} 比较即可。</p>
     */
    public static long getBlinkReady(Player player) {
        return tag(player).getLong(NBT_BLINK_READY);
    }

    public static void setBlinkReady(Player player, long gameTime) {
        tag(player).putLong(NBT_BLINK_READY, Math.max(0L, gameTime));
    }

    // ------------------------------------------------------------------
    // 暗影斗篷（v7 新增：清负面状态 + 立刻隐身，冷却 120 秒）
    // ------------------------------------------------------------------

    /** 暗影斗篷的冷却结束游戏刻（0 = 从未用过）。 */
    public static long getCloakReady(Player player) {
        return tag(player).getLong(NBT_CLOAK_READY);
    }

    public static void setCloakReady(Player player, long gameTime) {
        tag(player).putLong(NBT_CLOAK_READY, Math.max(0L, gameTime));
    }

    // ------------------------------------------------------------------
    // 极限切割（v8 新增：显形处决的冷却，10 秒）
    // ------------------------------------------------------------------

    /** 极限切割的冷却结束游戏刻（0 = 从未用过）。 */
    public static long getExtremeSlashReady(Player player) {
        return tag(player).getLong(NBT_EXTREME_SLASH_READY);
    }

    public static void setExtremeSlashReady(Player player, long gameTime) {
        tag(player).putLong(NBT_EXTREME_SLASH_READY, Math.max(0L, gameTime));
    }

    // ------------------------------------------------------------------
    // 技能点经济（v12 新增：里程碑已发点数 + 卷轴已用次数）
    // ------------------------------------------------------------------

    /** 已经发放过的里程碑技能点数（0 = 一个都没发过）。 */
    public static int getMilestoneGranted(Player player) {
        return Math.max(0, tag(player).getInt(NBT_MILESTONE_GRANTED));
    }

    public static void setMilestoneGranted(Player player, int value) {
        tag(player).putInt(NBT_MILESTONE_GRANTED, Math.max(0, value));
    }

    /** 已经成功使用过的技能点卷轴次数。 */
    public static int getScrollUsed(Player player) {
        return Math.max(0, tag(player).getInt(NBT_SCROLL_USED));
    }

    public static void setScrollUsed(Player player, int value) {
        tag(player).putInt(NBT_SCROLL_USED, Math.max(0, value));
    }

    /**
     * 首次进入世界的苏醒过场是否已经播放过。
     *
     * <p>缺省键视为 false（老存档会因此补播一次）；不需要 schema 迁移。</p>
     */
    public static final String NBT_WORLD_INTRO_WATCHED = "isekai:world_intro_watched";

    // ------------------------------------------------------------------
    // 首次进入世界的苏醒过场（一次性演出；无需 schema 迁移）
    // ------------------------------------------------------------------

    /** 是否已经播放过首次进入世界的苏醒过场。 */
    public static boolean hasWatchedWorldIntro(Player player) {
        return tag(player).getBoolean(NBT_WORLD_INTRO_WATCHED);
    }

    /** 记录苏醒过场是否已经播放（true=不再自动触发；false=下次登录再播）。 */
    public static void setWatchedWorldIntro(Player player, boolean watched) {
        tag(player).putBoolean(NBT_WORLD_INTRO_WATCHED, watched);
    }

    // ------------------------------------------------------------------
    // 初始化与迁移
    // ------------------------------------------------------------------

    /**
     * 保证这个玩家有完整的数据字段。幂等：重复调用只会做一次真正的工作。
     *
     * <p>服务端每个 tick 都会对每个玩家调一次，所以这里必须便宜——只有
     * {@code contains(NBT_SCHEMA)} 为假时才写 NBT。</p>
     */
    public static void ensureInitialised(ServerPlayer player) {
        CompoundTag data = tag(player);
        if (!data.contains(NBT_SCHEMA)) {
            data.putInt(NBT_SCHEMA, SCHEMA_VERSION);
            data.putString(NBT_OATH, BloodOath.NONE.id());
            data.putInt(NBT_POINTS, Config.STARTING_SKILL_POINTS.get());
            data.putDouble(NBT_POOL, 0.0D);
            data.putDouble(NBT_CAP, 0.0D);
            data.putBoolean(NBT_SHADOW, false);
            data.putInt(NBT_SHADOW_CHARGES, 0);
            data.putBoolean(NBT_INSTINCT_ACTIVE, false);
            data.putLong(NBT_BLINK_READY, 0L);
            data.putLong(NBT_CLOAK_READY, 0L);
            data.putLong(NBT_EXTREME_SLASH_READY, 0L);
            data.putInt(NBT_MILESTONE_GRANTED, 0);
            data.putInt(NBT_SCROLL_USED, 0);
            return;
        }
        migrate(player, data.getInt(NBT_SCHEMA));
    }

    /**
     * 老档补字段。目前到 v2，留好骨架给以后加血誓/加成长轴。
     *
     * <p>v2 起「技能树」的字段（已学节点 / 技能点）由 {@code com.example.isekai_life.skill.SkillTreeData}
     * 自己管理：它用独立的 {@code contains} 标记判断初始化，不依赖这里的 schema 版本。
     * 两边各管各的字段，就不用在一个迁移函数里堆所有模块的默认值。</p>
     */
    private static void migrate(ServerPlayer player, int version) {
        if (version >= SCHEMA_VERSION) {
            return;
        }
        CompoundTag data = tag(player);
        if (!data.contains(NBT_OATH)) {
            data.putString(NBT_OATH, BloodOath.NONE.id());
        }
        if (!data.contains(NBT_POINTS)) {
            data.putInt(NBT_POINTS, Config.STARTING_SKILL_POINTS.get());
        }
        if (!data.contains(NBT_POOL)) {
            data.putDouble(NBT_POOL, 0.0D);
        }
        if (!data.contains(NBT_CAP)) {
            data.putDouble(NBT_CAP, 0.0D);
        }
        if (!data.contains(NBT_SHADOW)) {
            // v2 及更早没有影子形态，默认关闭；开着的隐身不会因为升级而偷偷生效
            data.putBoolean(NBT_SHADOW, false);
        }
        if (!data.contains(NBT_SHADOW_CHARGES)) {
            // v3 及更早没有暗影天性：默认 0 次机会
            data.putInt(NBT_SHADOW_CHARGES, 0);
        }
        if (!data.contains(NBT_INSTINCT_ACTIVE)) {
            // v4 用的是「到期游戏刻」，v5 改成一次性布尔：旧值直接作废，不迁移残留的倒计时
            data.putBoolean(NBT_INSTINCT_ACTIVE, false);
        }
        if (!data.contains(NBT_BLINK_READY)) {
            // v5 及更早没有瞬影杀：默认 0 = 从未用过，立刻可用
            data.putLong(NBT_BLINK_READY, 0L);
        }
        if (!data.contains(NBT_CLOAK_READY)) {
            // v6 及更早没有暗影斗篷：默认 0 = 从未用过，立刻可用
            data.putLong(NBT_CLOAK_READY, 0L);
        }
        if (!data.contains(NBT_EXTREME_SLASH_READY)) {
            // v7 及更早没有极限切割：默认 0 = 从未用过，立刻可用
            data.putLong(NBT_EXTREME_SLASH_READY, 0L);
        }
        if (!data.contains(NBT_MILESTONE_GRANTED)) {
            // v11 及更早没有里程碑：默认 0 = 一个都没发过。
            // ⚠ 老档如果已经 45 级，下次登录会按增量补发（这是有意的：他们确实升到了这些等级，
            //   不能用「加字段那天之前升的级不算」来削掉应得的点数）。
            data.putInt(NBT_MILESTONE_GRANTED, 0);
        }
        if (!data.contains(NBT_SCROLL_USED)) {
            // v11 及更早没有卷轴计数：默认 0。老档此前用过的卷轴不计入上限——
            // 那个年代根本没有上限，补记会变成倒扣。
            data.putInt(NBT_SCROLL_USED, 0);
        }
        // v10：定位魔符从「只存坐标」改成「定点延时触发」，键名换成 isekai:glyph_trigger，
        // 归 GlyphHandler 自己管（它有自己的有效期与生命周期，不适合塞进这个 schema 迁移）。
        // 这里只负责<b>清掉 v9 那个已经没有任何读取路径的旧键</b>——留着它就是玩家存档里
        // 躺着一个永远不会被消费的坐标，正是本轮要删掉的那种「无实际触发意义的逻辑」。
        data.remove("isekai:glyph_anchor");
        // v11：定位魔符又改回「瞬时重定向目标」，延迟交给原生的延时魔符。于是 v10 那套
        // 「待触发队列」连同它在存档里的待办一起作废——玩家手里不会再有「三秒后要炸的东西」，
        // 留着这个键只会在下一次改动时被误认为还有效。
        data.remove("isekai:glyph_trigger");
        data.putInt(NBT_SCHEMA, SCHEMA_VERSION);
    }

    /**
     * 死亡克隆时把数据搬给新实体。
     *
     * <p>⚠ 坑：{@code merge} 是「用 source 覆盖 target 的同名键」，正好是我们要的方向。
     * 不要反过来写，那样会让新玩家的空白数据盖掉老数据。</p>
     *
     * <p>既然 {@code merge} 已经整份复制了，下面三行为什么还要再显式复制一次？</p>
     * <ol>
     *   <li><b>把「必须跨死亡保留」变成代码里的显式声明</b>：以后若有人把这里改成白名单复制
     *       （很常见的「只复制需要的键」重构），这三个键不会静默丢失；</li>
     *   <li>{@code merge} 的行为依赖 Forge 实现，显式再写一次的成本是三次 contains 查询；</li>
     *   <li>技能点计数丢失的后果是<b>可以刷点数</b>（死亡复位 → 再升级重复发），
     *       魔符锚点丢失的后果是玩家记下的点凭空消失——两者都值得多一层保险。</li>
     * </ol>
     */
    public static CompoundTag guild(Player player) {
        return com.example.isekai_life.guild.Guild.child(player.getPersistentData(), "isekai:guild");
    }

    public static void copyFrom(Player source, Player target) {
        target.getPersistentData().merge(source.getPersistentData());
        copyKey(source, target, NBT_MILESTONE_GRANTED);
        copyKey(source, target, NBT_SCROLL_USED);
        copyKey(source, target, NBT_GLYPH_ANCHOR);
        copyKey(source, target, NBT_WORLD_INTRO_WATCHED);
        copyKey(source, target, "isekai:guild");
    }

    /** 把 {@code source} 的某个键原样复制到 {@code target}（不存在则不动）。 */
    private static void copyKey(Player source, Player target, String key) {
        CompoundTag from = source.getPersistentData();
        if (from.contains(key)) {
            // copy() 是必须的：NBT 标签是可变对象，直接 put 会让新旧玩家共享同一份数据
            target.getPersistentData().put(key, from.get(key).copy());
        }
    }
}
