package com.example.isekai_life.skill;

import com.example.isekai_life.skill.BeastRules.BeastSkill;

/**
 * 兽栏规则和条目 NBT 往返自检。
 *
 * <h2>每条断言对应什么事故</h2>
 * <ul>
 *   <li><b>4 格放不下 3 只 Boss 魂兽</b>：Boss 占 1 格会让玩家把三条末影龙塞进同一兽栏；</li>
 *   <li><b>经验曲线 100·level²</b>：线性曲线会让 20 级只花约 5 只 Boss 的经验，养成感消失；</li>
 *   <li><b>连续升级</b>：一次 1000 点从 1 级连升 3 级、且每级都发 1 点技能点——
 *       若漏掉循环只升一级，玩家会看到「经验扣了 1000、等级只加了 1」；</li>
 *   <li><b>满级经验归零</b>：不归零会让 UI 画一条永远不满的进度条，且满级后还在攒点；</li>
 *   <li><b>物种独有技互斥</b>：判定写成「通用」会让猫学会狼嚎；</li>
 *   <li><b>Boss 先缩放后封顶</b>：顺序反了会让 300 血 Boss 先封 120 再缩成 42，数值随原始血量跳变；</li>
 *   <li><b>迅捷移速钳制</b>：rank 越界（老档被改过）不钳制会得到 20 倍移速。</li>
 * </ul>
 *
 * @see BeastRules
 */
public final class BeastRulesChecks {

    private static void checkSpeciesEffects() {
        checkEq("howl cooldown", 320, BeastRules.cooldownTicks(BeastSkill.PACK_HOWL));
        checkEq("shadow cooldown", 120, BeastRules.cooldownTicks(BeastSkill.SHADOW_PAW));
        checkEq("trample cooldown", 200, BeastRules.cooldownTicks(BeastSkill.WAR_TRAMPLE));
        checkEq("dodge cooldown", 30, BeastRules.cooldownTicks(BeastSkill.SPIRIT_AGILITY));
        checkEq("dominion cooldown", 200, BeastRules.cooldownTicks(BeastSkill.SOUL_DOMINION));
        checkEq("passive", 0, BeastRules.cooldownTicks(BeastSkill.WILD_INSTINCT));
        checkEq("howl duration", 120, BeastRules.PACK_HOWL_DURATION);
        checkEq("shadow duration", 60, BeastRules.SHADOW_PAW_DURATION);
        checkEq("speed duration", 60, BeastRules.SPIRIT_SPEED_DURATION);
        checkNear("trample radius", 4, BeastRules.WAR_TRAMPLE_RADIUS);
        checkNear("dominion radius", 4.5, BeastRules.SOUL_DOMINION_RADIUS);
        checkNear("owner range", 12, BeastRules.OWNER_LINK_RANGE);
        for (int r : new int[]{-1, 0, 1, 2, 3, 99}) {
            int i = Math.max(0, Math.min(3, r));
            checkNear("howl " + r, new double[]{0, .10, .18, .26}[i], BeastRules.howlBonus(r));
            checkNear("shadow " + r, new int[]{0, 5, 8, 11}[i], BeastRules.shadowDamage(r, 100, false));
            checkNear("minimum " + r, i == 0 ? 0 : 1, BeastRules.shadowDamage(r, 1, false));
            checkNear("cap " + r, new int[]{0, 6, 10, 14}[i], BeastRules.shadowDamage(r, 1000, true));
            checkNear("trample " + r, new int[]{0, 4, 7, 10}[i], BeastRules.trampleDamage(r));
            checkEq("slow " + r, new int[]{0, 40, 60, 80}[i], BeastRules.trampleSlowTicks(r));
            checkNear("dodge " + r, new double[]{0, .20, .32, .45}[i], BeastRules.dodgeChance(r));
            checkEq("wither " + r, new int[]{0, 80, 100, 120}[i], BeastRules.dominionTicks(r));
            checkNear("heal " + r, new int[]{0, 2, 3, 4}[i], BeastRules.dominionHeal(r));
            double ratio = new double[]{0, .15, .25, .35}[i];
            checkNear("leech " + r, ratio, BeastRules.wildRatio(r));
            checkNear("low health " + r, ratio, BeastRules.wildBonus(r, 49, 100));
            checkNear("half health " + r, 0, BeastRules.wildBonus(r, 50, 100));
        }

        var entry = new BeastStableState.BeastEntry();
        long tick = 5_000_000_000L;
        entry.setSkillCooldownUntilTick(tick);
        var tag = entry.toTag();
        check("long tick", tag.getLong("skill_cd_until_tick") == tick);
        var loaded = BeastStableState.BeastEntry.fromTag(tag);
        check("round trip", loaded.skillCooldownUntilTick() == tick);
        check("remaining", loaded.skillCooldownRemaining(tick - 30) == 30);
        check("ready", loaded.skillCooldownRemaining(tick) == 0);
        check("expired", loaded.skillCooldownRemaining(tick + 1) == 0);
        tag.remove("skill_cd_until_tick");
        check("legacy", BeastStableState.BeastEntry.fromTag(tag).skillCooldownUntilTick() == 0);
        loaded.setSkillCooldownUntilTick(-1);
        check("negative", loaded.skillCooldownUntilTick() == 0);
    }

    private static final double EPS = 1.0E-6D;

    private static int total;
    private static int failures;

    private BeastRulesChecks() {
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            throw new AssertionError("BeastRulesChecks 失败 " + failed + " 条");
        }
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        total = 0;
        failures = 0;

        System.out.println("=== 异世界生活 · 游侠 P3-1 · 兽栏 / 契约兽 / 灵魂契约 自检 ===");

        checkConstants();
        checkCapacity();
        checkStable();
        checkSpeciesEffects();
        checkXpCurve();
        checkLevelUp();
        checkSkillCatalog();
        checkSpeciesSkill();
        checkSkillLearning();
        checkMultipliers();
        checkBossClamp();

        System.out.println("结果：" + (total - failures) + "/" + total + " 通过，失败 " + failures);
        return failures;
    }

    // ------------------------------------------------------------------
    // 常量
    // ------------------------------------------------------------------

    private static void checkConstants() {
        checkEq("默认容量为 4", 4, BeastRules.DEFAULT_CAPACITY);
        checkEq("最大容量为 6", 6, BeastRules.MAX_CAPACITY);
        checkEq("等级上限为 20", 20, BeastRules.MAX_LEVEL);
        checkEq("Boss 魂兽占 2 格", 2, BeastRules.BOSS_SOUL_SLOT_COST);
        checkEq("普通兽占 1 格", 1, BeastRules.NORMAL_SLOT_COST);
        checkEq("目标经验冷却 30 秒", 600, BeastRules.TARGET_XP_COOLDOWN_TICKS);
        checkNear("收服血量门槛 25%", 0.25D, BeastRules.SOUL_PACT_HP_THRESHOLD);
        checkNear("护主挡伤 30%", 0.30D, BeastRules.LOYAL_GUARDIAN_BLOCK_RATIO);
    }

    // ------------------------------------------------------------------
    // 容量
    // ------------------------------------------------------------------

    private static void checkCapacity() {
        checkEq("普通兽 slotCost", 1, BeastRules.slotCost(false));
        checkEq("Boss 魂兽 slotCost", 2, BeastRules.slotCost(true));

        int fourNormals = 4 * BeastRules.slotCost(false);
        check("4 格能放 4 只普通兽", fourNormals <= BeastRules.DEFAULT_CAPACITY);

        int fiveNormals = 5 * BeastRules.slotCost(false);
        check("4 格放不下 5 只普通兽", fiveNormals > BeastRules.DEFAULT_CAPACITY);

        int twoBosses = 2 * BeastRules.slotCost(true);
        check("4 格能放 2 只 Boss 魂兽", twoBosses <= BeastRules.DEFAULT_CAPACITY);

        int threeBosses = 3 * BeastRules.slotCost(true);
        check("4 格放不下 3 只 Boss 魂兽", threeBosses > BeastRules.DEFAULT_CAPACITY);

        int oneBossTwoNormals = BeastRules.slotCost(true) + 2 * BeastRules.slotCost(false);
        check("1 Boss + 2 普通 = 4 格", oneBossTwoNormals == BeastRules.DEFAULT_CAPACITY);
    }

    // ------------------------------------------------------------------
    // 经验曲线
    // ------------------------------------------------------------------

    private static void checkXpCurve() {
        checkEq("1 级升级需求 100", 100, BeastRules.nextLevelXp(1));
        checkEq("2 级升级需求 400", 400, BeastRules.nextLevelXp(2));
        checkEq("3 级升级需求 900", 900, BeastRules.nextLevelXp(3));
        checkEq("19 级升级需求 36100", 36100, BeastRules.nextLevelXp(19));
        checkEq("满级无升级需求", 0, BeastRules.nextLevelXp(20));
        checkEq("0 级无升级需求", 0, BeastRules.nextLevelXp(0));
        checkEq("越界等级无升级需求", 0, BeastRules.nextLevelXp(99));
    }

    // ------------------------------------------------------------------
    // 连续升级
    // ------------------------------------------------------------------

    private static void checkLevelUp() {
        BeastRules.LevelProgress one = BeastRules.addXp(1, 0, 0, 100);
        checkEq("升 1 级后的等级", 2, one.level());
        checkEq("升 1 级后的经验", 0, one.xp());
        checkEq("升 1 级后的技能点", 1, one.skillPoints());
        checkEq("升 1 级的级数", 1, one.levelsGained());

        // 100 -> 2 级（余 900），400 -> 3 级（余 500），900 不够 -> 停在 3 级
        BeastRules.LevelProgress multi = BeastRules.addXp(1, 0, 0, 1000);
        checkEq("连续升级后的等级", 3, multi.level());
        checkEq("连续升级后的经验", 500, multi.xp());
        checkEq("连续升级后的技能点", 2, multi.skillPoints());
        checkEq("连续升级的级数", 2, multi.levelsGained());

        BeastRules.LevelProgress none = BeastRules.addXp(1, 0, 0, 0);
        checkEq("0 经验不升级", 1, none.level());
        checkEq("0 经验不升级（级数）", 0, none.levelsGained());

        BeastRules.LevelProgress top = BeastRules.addXp(19, 0, 0, 36100);
        checkEq("19 级打满可升到 20", 20, top.level());
        checkEq("满级经验归零", 0, top.xp());
        checkEq("满级技能点 +1", 1, top.skillPoints());

        BeastRules.LevelProgress capped = BeastRules.addXp(20, 50, 3, 999);
        checkEq("满级后等级不变", 20, capped.level());
        checkEq("满级后经验清零", 0, capped.xp());
        checkEq("满级后不再给技能点", 3, capped.skillPoints());
        checkEq("满级后级数为 0", 0, capped.levelsGained());

        BeastRules.LevelProgress illegal = BeastRules.addXp(0, -5, -2, 0);
        checkEq("非法等级回退到 1", 1, illegal.level());
        checkEq("负经验回退到 0", 0, illegal.xp());
        checkEq("负技能点回退到 0", 0, illegal.skillPoints());
    }

    // ------------------------------------------------------------------
    // 技能目录
    // ------------------------------------------------------------------

    private static void checkSkillCatalog() {
        check("健壮体魄是通用技", BeastRules.BeastSkill.ROBUST_BODY.universal());
        check("迅捷突袭是通用技", BeastRules.BeastSkill.SWIFT_POUNCE.universal());
        check("忠犬护主是通用技", BeastRules.BeastSkill.LOYAL_GUARDIAN.universal());
        checkEq("健壮体魄上限 5", 5, BeastRules.BeastSkill.ROBUST_BODY.maxRank());
        checkEq("迅捷突袭上限 5", 5, BeastRules.BeastSkill.SWIFT_POUNCE.maxRank());
        checkEq("忠犬护主上限 1", 1, BeastRules.BeastSkill.LOYAL_GUARDIAN.maxRank());
        checkEq("群狼嚎叫上限 3", 3, BeastRules.BeastSkill.PACK_HOWL.maxRank());
        check("群狼嚎叫不是通用技", !BeastRules.BeastSkill.PACK_HOWL.universal());
        checkEq("技能总数 9", 9, BeastRules.BeastSkill.values().length);

        checkSame("byId 命中健壮体魄", BeastRules.BeastSkill.ROBUST_BODY,
                BeastRules.byId("robust_body"));
        checkSame("byId 命中灵魂支配", BeastRules.BeastSkill.SOUL_DOMINION,
                BeastRules.byId("soul_dominion"));
        checkSame("未知技能 id 返回 null", null, BeastRules.byId("not_a_skill"));
        checkSame("null 技能 id 返回 null", null, BeastRules.byId(null));
        checkSame("空技能 id 返回 null", null, BeastRules.byId(""));
    }

    private static void checkSpeciesSkill() {
        checkSame("狼 → 群狼嚎叫", BeastRules.BeastSkill.PACK_HOWL,
                BeastRules.speciesSkillFor("minecraft:wolf", false));
        checkSame("猫 → 暗影之爪", BeastRules.BeastSkill.SHADOW_PAW,
                BeastRules.speciesSkillFor("minecraft:cat", false));
        checkSame("豹猫 → 暗影之爪", BeastRules.BeastSkill.SHADOW_PAW,
                BeastRules.speciesSkillFor("minecraft:ocelot", false));
        checkSame("马 → 战争践踏", BeastRules.BeastSkill.WAR_TRAMPLE,
                BeastRules.speciesSkillFor("minecraft:horse", false));
        checkSame("驴 → 战争践踏", BeastRules.BeastSkill.WAR_TRAMPLE,
                BeastRules.speciesSkillFor("minecraft:donkey", false));
        checkSame("骡 → 战争践踏", BeastRules.BeastSkill.WAR_TRAMPLE,
                BeastRules.speciesSkillFor("minecraft:mule", false));
        checkSame("狐狸 → 灵狐敏捷", BeastRules.BeastSkill.SPIRIT_AGILITY,
                BeastRules.speciesSkillFor("minecraft:fox", false));
        checkSame("其他动物 → 野性本能", BeastRules.BeastSkill.WILD_INSTINCT,
                BeastRules.speciesSkillFor("minecraft:pig", false));
        checkSame("空类型 → 野性本能", BeastRules.BeastSkill.WILD_INSTINCT,
                BeastRules.speciesSkillFor(null, false));
        checkSame("Boss 魂兽优先灵魂支配", BeastRules.BeastSkill.SOUL_DOMINION,
                BeastRules.speciesSkillFor("minecraft:wolf", true));
        checkSame("他模组变种也能识别", BeastRules.BeastSkill.PACK_HOWL,
                BeastRules.speciesSkillFor("alexsmobs:maned_wolf", false));
    }

    private static void checkSkillLearning() {
        check("通用技任何物种可学", BeastRules.canLearnSkill(BeastRules.BeastSkill.ROBUST_BODY,
                "minecraft:pig", false, 0, 1));
        check("通用技满级不可学", !BeastRules.canLearnSkill(BeastRules.BeastSkill.ROBUST_BODY,
                "minecraft:pig", false, 5, 1));
        check("没有技能点不可学", !BeastRules.canLearnSkill(BeastRules.BeastSkill.ROBUST_BODY,
                "minecraft:pig", false, 0, 0));
        check("物种独有技对应物种可学", BeastRules.canLearnSkill(BeastRules.BeastSkill.PACK_HOWL,
                "minecraft:wolf", false, 0, 1));
        check("物种独有技他物种不可学", !BeastRules.canLearnSkill(BeastRules.BeastSkill.PACK_HOWL,
                "minecraft:cat", false, 0, 1));
        check("物种独有技满级不可学", !BeastRules.canLearnSkill(BeastRules.BeastSkill.PACK_HOWL,
                "minecraft:wolf", false, 3, 1));
        check("Boss 魂兽可学灵魂支配", BeastRules.canLearnSkill(BeastRules.BeastSkill.SOUL_DOMINION,
                "minecraft:ender_dragon", true, 0, 1));
        check("Boss 魂兽不学狼技", !BeastRules.canLearnSkill(BeastRules.BeastSkill.PACK_HOWL,
                "minecraft:ender_dragon", true, 0, 1));
        check("普通兽不学灵魂支配", !BeastRules.canLearnSkill(BeastRules.BeastSkill.SOUL_DOMINION,
                "minecraft:wolf", false, 0, 1));
        check("null 技能不可学", !BeastRules.canLearnSkill(null,
                "minecraft:wolf", false, 0, 1));
    }

    // ------------------------------------------------------------------
    // 属性倍率
    // ------------------------------------------------------------------

    private static void checkStable() {
        BeastStableState state = new BeastStableState();
        var first = new BeastStableState.BeastEntry();
        var active = new BeastStableState.BeastEntry();
        var last = new BeastStableState.BeastEntry();
        state.addEntry(first);
        state.addEntry(active);
        state.addEntry(last);
        state.setActiveSlot(1);
        first.setSleepUntilTick(500);
        last.setSleepUntilTick(300);
        check("优先最近苏醒", state.nextSleeping(100) == last);
        check("忽略已到期休眠", state.nextSleeping(300) == first);
        check("没有休眠", state.nextSleeping(500) == null);
        state.removeEntry(2);
        checkEq("删除后方槽位", 1, state.activeSlot());
        state.removeEntry(0);
        checkEq("删除前方槽位", 0, state.activeSlot());
        check("出战兽未变", state.getActiveEntry() == active);
        active.setRank(BeastRules.BeastSkill.SWIFT_POUNCE.id(), 2);
        checkNear("迅捷突袭二级扑咬", 3.9D, BeastRules.dashDamageMultiplier(active.rank("swift_pounce")));
        state.removeEntry(0);
        checkEq("删除出战槽位", -1, state.activeSlot());
    }

    private static void checkMultipliers() {
        checkNear("1 级生命倍率 1.0", 1.0D, BeastRules.healthMultiplier(1, 0));
        checkNear("20 级生命倍率 1.95", 1.95D, BeastRules.healthMultiplier(20, 0));
        checkNear("20 级 + 健壮 5 级 = 2.45", 2.45D, BeastRules.healthMultiplier(20, 5));
        checkNear("健壮 rank 越界被钳制", 2.45D, BeastRules.healthMultiplier(20, 99));
        checkNear("非法等级生命倍率回退 1 级", 1.0D, BeastRules.healthMultiplier(0, 0));

        checkNear("1 级攻击倍率 1.0", 1.0D, BeastRules.attackMultiplier(1));
        checkNear("20 级攻击倍率 2.14", 2.14D, BeastRules.attackMultiplier(20));

        checkNear("无迅捷移速 1.0", 1.0D, BeastRules.speedMultiplier(1, 0));
        checkNear("迅捷 5 级移速 1.75", 1.75D, BeastRules.speedMultiplier(1, 5));
        checkNear("迅捷 rank 越界被钳制", 1.75D, BeastRules.speedMultiplier(1, 99));
        checkNear("非法等级移速回退 1.0", 1.0D, BeastRules.speedMultiplier(0, 5));

        checkNear("无迅捷冲撞倍率 3.0", 3.0D, BeastRules.dashDamageMultiplier(0));
        checkNear("迅捷 5 级冲撞倍率 5.25", 5.25D, BeastRules.dashDamageMultiplier(5));
        checkNear("冲撞 rank 越界被钳制", 5.25D, BeastRules.dashDamageMultiplier(99));
    }

    private static void checkBossClamp() {
        checkNear("Boss 缩放：500 → 175 → 封顶 120",
                120.0D, BeastRules.clampBossStat(500.0D, 0.35D, 120.0D));
        checkNear("Boss 缩放：100 → 35", 35.0D, BeastRules.clampBossStat(100.0D, 0.35D, 120.0D));
        checkNear("Boss 攻击：100 → 35 → 封顶 18",
                18.0D, BeastRules.clampBossStat(100.0D, 0.35D, 18.0D));
        checkNear("Boss 攻击：40 → 14", 14.0D, BeastRules.clampBossStat(40.0D, 0.35D, 18.0D));
        checkNear("Boss 缩放不会为负", 0.0D, BeastRules.clampBossStat(-10.0D, 0.35D, 120.0D));
        checkNear("Boss 零值保持 0", 0.0D, BeastRules.clampBossStat(0.0D, 0.35D, 120.0D));
    }

    // ------------------------------------------------------------------
    // 断言工具
    // ------------------------------------------------------------------

    private static void check(String label, boolean condition) {
        total++;
        if (!condition) {
            failures++;
            System.out.println("[FAIL] " + label);
        }
    }

    private static void checkEq(String label, int expected, int actual) {
        total++;
        if (expected != actual) {
            failures++;
            System.out.println("[FAIL] " + label + "（期望 " + expected + "，实际 " + actual + "）");
        }
    }

    private static void checkNear(String label, double expected, double actual) {
        total++;
        if (Math.abs(expected - actual) > EPS) {
            failures++;
            System.out.println("[FAIL] " + label + "（期望 " + expected + "，实际 " + actual + "）");
        }
    }

    private static void checkSame(String label, Object expected, Object actual) {
        total++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            failures++;
            System.out.println("[FAIL] " + label + "（期望 " + expected + "，实际 " + actual + "）");
        }
    }
}
