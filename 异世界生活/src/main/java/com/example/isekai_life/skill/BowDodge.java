package com.example.isekai_life.skill;

import java.util.Locale;

/**
 * 「弓类武器」的判定口径。零 MC 依赖，{@code selfCheck} 直接跑。
 *
 * <h2>为什么要按 id 判，而不是 instanceof BowItem</h2>
 * 整合包里能射箭的东西至少有四家：
 * <ul>
 *   <li>原版 {@code minecraft:bow} / {@code minecraft:crossbow}；</li>
 *   <li>P1nero's Epic Fight Bow：{@code p1nero_bow:mortis} / {@code p1nero_bow:oblivionis}
 *       —— 物品名里一个 bow 字都没有，只有命名空间能认出来；</li>
 *   <li>匠魂长弓：{@code tconstruct:longbow}（配合 epicfighttinkercompat 走同一套弓动画）；</li>
 *   <li>其它附属模组的弓（命名里通常带 bow）。</li>
 * </ul>
 * 这些物品**都不是** {@code BowItem} 的子类（匠魂与 P1nero 都是自定义物品），
 * 所以 {@code instanceof} 从一开始就判不全。按注册名判是唯一能覆盖四家的口径，
 * 而且新增模组时不需要改代码——只要它还叫 bow。
 */
public final class BowDodge {

    private BowDodge() {
    }

    /**
     * 这个注册名是不是弓类武器。
     *
     * @param namespace 命名空间（{@code p1nero_bow}）
     * @param path      路径（{@code mortis} / {@code longbow} / {@code bow}）
     */
    public static boolean isBowLike(String namespace, String path) {
        String ns = namespace == null ? "" : namespace.toLowerCase(Locale.ROOT);
        String id = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (id.isEmpty()) {
            return false;
        }
        if (id.equals("bow") || id.equals("crossbow")) {
            return true;
        }
        // longbow / shortbow / warbow / composite_bow / bow_of_xxx 都归到这里
        if (id.endsWith("bow") || id.startsWith("bow_") || id.contains("_bow")) {
            return true;
        }
        // P1nero 的弓：物品名是神话命名（mortis / oblivionis），只有命名空间带 bow
        return ns.contains("bow");
    }

    /** 「{@code namespace:path}」形式的完整 id 版本（容错：没有冒号时整串当 path）。 */
    public static boolean isBowLike(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return false;
        }
        int split = itemId.indexOf(':');
        if (split < 0) {
            return isBowLike("", itemId);
        }
        return isBowLike(itemId.substring(0, split), itemId.substring(split + 1));
    }

    // ------------------------------------------------------------------
    // 射箭位移（墨提斯 / 匠魂长弓的「漂移」）
    // ------------------------------------------------------------------

    /**
     * 位移判定的最小水平位移（格）。
     *
     * <p>动画的根位移会把人推出去大约 1.5～2 格；取 1.0 是留出「被墙挡住 / 站在水里」的余量，
     * 同时保证「按下取消键把位移归零」的玩家拿不到这次闪避——那才是「我取消了这个动作」的本意。</p>
     */
    public static final double DRIFT_MIN_DISTANCE = 1.0D;

    /** 射箭位移动画的注册名特征（P1nero 的墨提斯与匠魂长弓共用这套动作）。 */
    private static final String SHOOT_DISPLACEMENT_TOKEN = "bow_auto";

    /**
     * 这段动画是不是「射箭位移」。
     *
     * <p>P1nero 的墨提斯在普通射击时播 {@code biped/bow_auto1..3}，这三段动画自带根位移
     * （{@code ScanAttackAnimation#getCoordVector} 从动画里取每帧位移），玩家可以按键取消。
     * 匠魂长弓由 {@code epicfighttinkercompat} 注册同名动作，所以只按路径判、不锁命名空间。</p>
     *
     * <p>不把 {@code bow_dash_attack} / {@code bow_jump_attack} 算进来：那两段是主动攻击动作，
     * 不是「射箭时的位移」。要放宽只改这一个常量。</p>
     *
     * @param animationId EF 动画注册名，形如 {@code p1nero_bow:biped/bow_auto1}
     */
    public static boolean isShootDisplacement(String animationId) {
        if (animationId == null || animationId.isEmpty()) {
            return false;
        }
        int split = animationId.indexOf(':');
        String path = split < 0 ? animationId : animationId.substring(split + 1);
        return path.toLowerCase(Locale.ROOT).contains(SHOOT_DISPLACEMENT_TOKEN);
    }

    /** 这段位移够不够算一次「漂移」（阈值见 {@link #DRIFT_MIN_DISTANCE}）。 */
    public static boolean isDrift(double horizontalDistance) {
        return horizontalDistance >= DRIFT_MIN_DISTANCE;
    }
}
