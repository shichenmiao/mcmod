package com.example.isekai_life.profession;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/**
 * 副职业的持久化（与 {@code PlayerData} / {@code SkillTreeData} 同一个容器：ForgeData）。
 *
 * <h2>为什么单独一个类、单独一个初始化标记</h2>
 * 血誓那份数据有 schema 版本号和迁移函数，副职业是这一版才有的新概念，没有必要把它的默认值
 * 塞进 {@code PlayerData.migrate} —— 那个函数每加一个模块就要长一截。这里沿用
 * {@code SkillTreeData} 的做法：<b>自己的字段自己判「有没有初始化过」</b>，
 * 老档进游戏时补一次默认值即可，互不牵连。
 *
 * <h2>只存「意图」，等级是推导值</h2>
 * 存 {@code profession + xp}，<b>不存等级</b>。等级永远由 {@link AlchemistRules#levelForXp} 现算。
 * 一旦把等级存下来，调平衡（改经验曲线）时老档的等级就会和新曲线对不上，
 * 出现「显示 4 级、实际按 2 级给产量」这种最难查的分叉。
 */
public final class ProfessionData {

    /** 当前副职业的字符串 id（{@link Profession#id()}）。 */
    public static final String NBT_PROFESSION = "isekai:profession";
    /** 当前副职业的累计熟练度。换副职业时清零（见 {@link #setProfession}）。 */
    public static final String NBT_XP = "isekai:profession_xp";
    /** 一次性初始化哨兵：老档进游戏补默认值用。 */
    public static final String NBT_INIT = "isekai:profession_init";

    private ProfessionData() {
    }

    // ------------------------------------------------------------------
    // 读
    // ------------------------------------------------------------------

    public static Profession profession(Player player) {
        CompoundTag data = player.getPersistentData();
        return Profession.byId(data.getString(NBT_PROFESSION));
    }

    public static int xp(Player player) {
        return Math.max(0, player.getPersistentData().getInt(NBT_XP));
    }

    /** 当前等级；没有副职业时也返回 1，避免界面出现「Lv.0」。 */
    public static int level(Player player) {
        Profession profession = profession(player);
        if (!profession.isReal()) {
            return 1;
        }
        // ⚠ 必须走 ProfessionRules 分派：直接调 AlchemistRules 会让锻造师套上炼药师的曲线，
        // 而且不报错，只表现为「显示 4 级、实际按 1 级给产出」。
        return ProfessionRules.levelForXp(profession, xp(player));
    }

    public static boolean has(Player player, Profession profession) {
        return profession != null && profession.isReal() && profession(player) == profession;
    }

    // ------------------------------------------------------------------
    // 写
    // ------------------------------------------------------------------

    /**
     * 设置副职业。
     *
     * <p>换职业时熟练度<b>清零</b>：熟练度是「这门手艺练了多久」，跨职业继承会让
     * 「先练满炼药师再转别的」变成零成本，之后的副职业一上手就是满级。
     * 重复设置同一个职业不会清空熟练度（幂等），否则玩家点两下按钮就把进度洗了。</p>
     */
    public static void setProfession(Player player, Profession profession) {
        Profession target = profession == null ? Profession.NONE : profession;
        CompoundTag data = player.getPersistentData();
        if (profession(player) != target) {
            data.putInt(NBT_XP, 0);
        }
        data.putString(NBT_PROFESSION, target.id());
        data.putByte(NBT_INIT, (byte) 1);
    }

    /**
     * 加熟练度。
     *
     * @return 提升了几级（0 = 没升级），调用方用它决定要不要弹「炼药师升到 Lv.X」
     */
    public static int addXp(Player player, int gain) {
        if (gain <= 0 || !profession(player).isReal()) {
            return 0;
        }
        CompoundTag data = player.getPersistentData();
        Profession profession = profession(player);
        int before = ProfessionRules.levelForXp(profession, xp(player));
        int after = ProfessionRules.levelAfter(profession, xp(player), gain);
        data.putInt(NBT_XP, xp(player) + gain);
        return Math.max(0, after - before);
    }

    /** 老档补默认值；幂等，只有第一次会写盘。 */
    public static void ensureDefaults(Player player) {
        CompoundTag data = player.getPersistentData();
        if (data.contains(NBT_INIT)) {
            return;
        }
        data.putString(NBT_PROFESSION, Profession.NONE.id());
        data.putInt(NBT_XP, 0);
        data.putByte(NBT_INIT, (byte) 1);
    }
}
