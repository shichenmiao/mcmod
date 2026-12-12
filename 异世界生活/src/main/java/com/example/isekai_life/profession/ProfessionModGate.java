package com.example.isekai_life.profession;

import java.util.function.Predicate;

/**
 * 「某个模组是否在装」的注入点。
 *
 * <h2>为什么不让 {@link Profession} 直接调 {@code ModList}</h2>
 * {@link Profession} 与 {@link TalentRules} 是零 Minecraft 依赖的纯类，挂在
 * {@code gradlew selfCheck} 上跑（本工程中文路径下 Gradle test worker 起不来，只能裸 JVM 断言）。
 * 一旦 import {@code ModList}，自检就起不来了。
 *
 * <p>所以这里只留一个静态钩子：正常游戏由 {@code IsekaiLife} 在构造器里注入
 * {@code ModList::isLoaded}；裸 JVM 里没人注入，默认「全部视为在装」——
 * 自检看到的是完整目录，断言的也是完整目录。</p>
 */
public final class ProfessionModGate {

    private static final Predicate<String> ALWAYS = id -> true;

    private static volatile Predicate<String> checker = ALWAYS;

    private ProfessionModGate() {
    }

    /** 由主类注入（只在启动时调一次）。 */
    public static void install(Predicate<String> modChecker) {
        checker = modChecker == null ? ALWAYS : modChecker;
    }

    /** 供自检还原默认值。 */
    public static void reset() {
        checker = ALWAYS;
    }

    public static boolean isLoaded(String modId) {
        if (modId == null || modId.isEmpty()) {
            return true;
        }
        return checker.test(modId);
    }
}
