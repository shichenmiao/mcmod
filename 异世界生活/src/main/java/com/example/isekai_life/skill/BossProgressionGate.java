package com.example.isekai_life.skill;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 「Boss 流程门禁是否生效」的注入点。
 *
 * <h2>为什么要有这层门</h2>
 * 本模组的 16 个终极技能（{@link SkillUnlockRequirement} 里有全表）默认<b>仍然按技能树规则学</b>，
 * 只是额外要求一枚「Boss 印记」或「秘典印记」才能直接点出来。但这条规则只有在玩家<b>真的在玩
 * 一个带 Boss 流程的整合包</b>时才合理：单装 {@code isekai_life} 的裸存档里没有任何模组产
 * {@code boss_crimson_lord} 这类印记，门禁一开就等于把 16 个终极技能全部锁死——那是 bug，
 * 不是难度。
 *
 * <p>所以这里不是「难度开关」，而是<b>兼容性开关</b>：</p>
 * <ul>
 *   <li>配置显式打开（{@code configEnabled}）→ 生效；</li>
 *   <li>配置没开，但检测到玩家装了被监视的 Boss 模组 → 生效（整合包场景自动适配）；</li>
 *   <li>两者都不满足 → 关闭，<b>所有终极技能照旧按技能树规则可学</b>。</li>
 * </ul>
 *
 * <h2>为什么用静态钩子而不是直接 import</h2>
 * 本类与 {@link SkillUnlockRequirement} 是零 Minecraft 依赖的纯类，挂在裸 JVM 的
 * {@code selfCheck} 上跑（本工程中文路径下 Gradle test worker 起不来）。一旦 import
 * {@code ModList} / {@code Config}，自检就起不来了。所以钩子由 {@code IsekaiLife} 在构造器里注入，
 * 与 {@code profession.ProfessionModGate} 是同一套写法。
 *
 * <p>⚠ 默认值与 {@code ProfessionModGate} <b>相反</b>：那边默认「全部视为在装」（自检断言完整目录），
 * 这边默认「全部视为不在装」——因为这里的默认值决定的是<b>玩家能不能学技能</b>，
 * 裸 JVM / 未注入时必须落到最宽松的一侧，否则一次注入遗漏就会让单机玩家永久学不了终极技能。</p>
 */
public final class BossProgressionGate {

    /** 默认模组探测器：一律「没装」。见类注释里「与 ProfessionModGate 相反」的理由。 */
    private static final Predicate<String> NO_MOD = id -> false;

    /** 默认配置开关：关。 */
    private static final BooleanSupplier CONFIG_OFF = () -> false;

    /** 默认监视列表：空。 */
    private static final Supplier<List<String>> NO_WATCHED = List::of;

    private static volatile Predicate<String> modChecker = NO_MOD;

    private static volatile BooleanSupplier configEnabled = CONFIG_OFF;

    private static volatile Supplier<List<String>> watchedBossMods = NO_WATCHED;

    private BossProgressionGate() {
    }

    /**
     * 由主类注入（只在启动时调一次）。任一参数传 {@code null} 表示「该项保持默认」。
     */
    public static void install(Predicate<String> modChecker,
                               BooleanSupplier configEnabled,
                               Supplier<List<String>> watchedBossMods) {
        BossProgressionGate.modChecker = modChecker == null ? NO_MOD : modChecker;
        BossProgressionGate.configEnabled = configEnabled == null ? CONFIG_OFF : configEnabled;
        BossProgressionGate.watchedBossMods = watchedBossMods == null ? NO_WATCHED : watchedBossMods;
    }

    /** 供自检还原默认值（全部关闭）。 */
    public static void reset() {
        modChecker = NO_MOD;
        configEnabled = CONFIG_OFF;
        watchedBossMods = NO_WATCHED;
    }

    /**
     * 门禁是否生效。
     *
     * <p>顺序有讲究：<b>先看配置</b>。配置是玩家/整合包作者的显式意图，
     * 哪怕监视列表因为某个模组改名而扫不到东西，显式打开的开关也应当照旧生效。</p>
     */
    public static boolean isGateActive() {
        BooleanSupplier config = configEnabled;
        if (config != null && config.getAsBoolean()) {
            return true;
        }
        Supplier<List<String>> watched = watchedBossMods;
        if (watched == null) {
            return false;
        }
        List<String> ids = watched.get();
        if (ids == null || ids.isEmpty()) {
            return false;
        }
        Predicate<String> checker = modChecker == null ? NO_MOD : modChecker;
        for (String id : new ArrayList<>(ids)) {
            if (id != null && !id.isEmpty() && checker.test(id)) {
                return true;
            }
        }
        return false;
    }
}
