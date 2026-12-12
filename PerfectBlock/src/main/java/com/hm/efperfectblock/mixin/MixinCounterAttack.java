package com.hm.efperfectblock.mixin;

import java.util.concurrent.atomic.AtomicBoolean;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import com.hm.efperfectblock.PerfectActionType;
import com.hm.efperfectblock.PerfectBlockConfig;
import com.hm.efperfectblock.PerfectBlockMod;
import com.hm.efperfectblock.PerfectBlockWindow;

/**
 * 把 WOM「反击」（{@code wom:counter_attack}）的完美格挡窗口对齐到本模组的配置窗口。
 *
 * <h2>WOM 原来的实现（CFR 反编译 {@code reascer.wom.skill.guard.CounterAttack}）</h2>
 * <pre>
 * updateContainer():  LAST_ACTIVE = 20;                       // arm 倒计时
 * lambda$onInitiate$9: if (LAST_ACTIVE > 10 && PARRYING) ...  // 是否走招架分支
 * guard():            successParrying = LAST_ACTIVE > 10;      // 是否 ADVANCED_GUARD
 * </pre>
 * 即窗口 = 20 - 10 = 10 tick（0.5 s）。这三处都是字节码常量（{@code bipush 20 / bipush 10}），
 * 没有暴露成技能参数，所以只能用 Mixin 改常量。
 *
 * <h2>改法</h2>
 * 固定阈值 {@link #PARRY_THRESHOLD}=8，把 arm 倒计时改成 {@code 8 + 本模组窗口}：
 * <ul>
 *   <li>本模组窗口 8 tick（0.4 s）→ arm 16、阈值 8 → 窗口 16-8 = **8 tick**，与 EFN（数据包改 8）和本模组一致；</li>
 *   <li>玩家把 {@code perfect_block.windowSeconds} 改成 0.5 → arm 18 → 窗口 10 tick，自适应。</li>
 * </ul>
 *
 * <h2>安全性</h2>
 * <ul>
 *   <li>{@code targets} 用字符串：不产生对 WOM 的编译依赖，WOM 没装时 Mixin 会跳过这个类（{@code required=false}）；</li>
 *   <li>{@code remap = false}：目标是第三方发布 jar 的类，方法名不在 MC mappings 里，不能 remap；</li>
 *   <li>只改这三个常量，不插入任何逻辑、不碰字段，WOM 的动画/体力/惩罚计算全部原样保留。</li>
 * </ul>
 */
@Mixin(targets = "reascer.wom.skill.guard.CounterAttack", remap = false)
public class MixinCounterAttack {
    /** WOM 判定用的固定阈值：{@code LAST_ACTIVE > 8} 才算招架。 */
    private static final int PARRY_THRESHOLD = PerfectBlockWindow.WOM_PARRY_THRESHOLD;

    private static final AtomicBoolean LOGGED = new AtomicBoolean(false);

    /** arm 倒计时：原来固定写 20 → 改成 {@code 阈值 + 本模组窗口}。 */
    @ModifyConstant(method = "updateContainer", constant = @Constant(intValue = 20), remap = false)
    private int efperfectblock$armTicks(int original) {
        int window = PerfectBlockConfig.windowTicks(PerfectActionType.PERFECT_BLOCK);
        int arm = PerfectBlockWindow.womCounterArmTicks(window);

        if (LOGGED.compareAndSet(false, true)) {
            PerfectBlockMod.LOGGER.info(
                    "[{}] mixin: WOM CounterAttack parry window -> {} tick(s) (arm {} / threshold {})",
                    PerfectBlockMod.MOD_ID, window, arm, PARRY_THRESHOLD);
        }

        return arm;
    }

    /** 判定阈值：`lambda$onInitiate$9` 里的 {@code LAST_ACTIVE > 10} 与 `guard` 里的 {@code successParrying = timing > 10}。 */
    @ModifyConstant(method = { "lambda$onInitiate$9", "guard" }, constant = @Constant(intValue = 10), remap = false)
    private int efperfectblock$parryThreshold(int original) {
        return PARRY_THRESHOLD;
    }
}
