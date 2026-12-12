package com.example.isekai_life.client;

/**
 * 刺客隐身「盔甲弱化」的视觉常量（集中定义，改这里不用动 mixin 与界面）。
 *
 * <p><b>为什么盔甲 alpha 是 0.75 而不是更低</b>：隐身时身体本身被原版渲染成 alpha 0.15
 * （几乎看不见），如果盔甲也压到 0.35，整体就只剩一团灰雾——玩家看不出自己的朝向，
 * 而「绕到目标背后处决」正需要这个信息。所以盔甲做成「偏实 + 冷色」：身体是淡影，
 * 盔甲是暗影里的一点金属轮廓。</p>
 *
 * <table>
 *   <tr><th>常量</th><th>值</th><th>作用</th></tr>
 *   <tr><td>{@link #ARMOR_ALPHA}</td><td>0.75</td><td>隐身期间盔甲的 alpha：看得清轮廓，又不至于像没隐身</td></tr>
 *   <tr><td>{@link #TINT_R} / {@link #TINT_G} / {@link #TINT_B}</td><td>0.62 / 0.68 / 0.85</td><td>冷灰蓝染色，把盔甲压成「暗影里的金属」</td></tr>
 *   <tr><td>{@link #RESTORE_TICKS}</td><td>20</td><td>解除隐身后 alpha 从 0.75 线性淡回 1.0 的时长（1 秒）</td></tr>
 * </table>
 */
public final class AssassinRenderConstants {

    /** 隐身期间盔甲的 alpha（越小越透明）。 */
    public static final float ARMOR_ALPHA = 0.75F;

    /** 染色（冷灰蓝）。 */
    public static final float TINT_R = 0.62F;
    public static final float TINT_G = 0.68F;
    public static final float TINT_B = 0.85F;

    /** 解除隐身后淡回不透明的时长（tick）。 */
    public static final int RESTORE_TICKS = 20;

    private AssassinRenderConstants() {
    }
}
