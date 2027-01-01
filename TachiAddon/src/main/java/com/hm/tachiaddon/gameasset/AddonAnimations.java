package com.hm.tachiaddon.gameasset;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.animations.BattoJutsuAnimation;
import com.hm.tachiaddon.animations.GreatswordChargeHoldAnimation;
import com.hm.tachiaddon.animations.GreatswordChargePulseAnimation;
import com.hm.tachiaddon.animations.GreatswordChargeSlashAnimation;
import com.hm.tachiaddon.animations.SheathAnimation;
import com.hm.tachiaddon.animations.SheathIdleAnimation;
import com.hm.tachiaddon.animations.StaffFengChuanHuaAnimation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.gameasset.Armatures;

/**
 * 本模组自己注册的三支动画。
 *
 * <p>资源都拷贝自 cdmoveset / 本体，放在 {@code assets/tachiaddon/animmodels/animations/biped/} 下，
 * 因此可以自由挂状态与事件，不影响原模组。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AddonAnimations {
    /** 纳刀（一次性收刀动作），资源来自 epicfight:biped/living/uchigatana_scrap（0.5 秒） */
    public static AnimationManager.AnimationAccessor<StaticAnimation> SHEATH;
    /**
     * 纳刀待机（循环，刀在鞘里），资源来自 epicfight:biped/living/hold_uchigatana_sheath（2.667 秒循环）。
     *
     * <p><b>为什么换成 EF 自家这一支</b>：收刀 {@link #SHEATH} 与它同源，收刀末帧到待机首帧的
     * 关节矩阵差只有 0.008（中位 0.003）；而原来的 cdmoveset {@code hold_katana_sheath} 与 EF 收刀
     * 相差 0.556（最大 1.98），切换时会明显跳一下。配对同源是"不突跳"的硬条件。</p>
     */
    public static AnimationManager.AnimationAccessor<StaticAnimation> SHEATH_IDLE;
    /**
     * 拔刀斩（冲刺版），资源来自 cdmoveset:biped/new/katana/katana_sheath_dash，
     * 0.58 秒 / 前冲 4 格，位移由动画 Root 轨迹驱动（见 {@link BattoJutsuAnimation}）。
     */
    public static AnimationManager.AnimationAccessor<BattoJutsuAnimation> BATTOJUTSU;
    /** 大剑蓄力保持（循环）：0.0 → 0.6 → 1.2s 呼吸起伏，首尾帧矩阵完全一致。 */
    public static AnimationManager.AnimationAccessor<GreatswordChargeHoldAnimation> GREATSWORD_CHARGE_HOLD;
    /** 大剑蓄力阶段切换顿挫动作（一次性，0.30s = 6 tick）。 */
    public static AnimationManager.AnimationAccessor<GreatswordChargePulseAnimation> GREATSWORD_CHARGE_PULSE;
    /** 大剑蓄力斩重劈（资源来自 greatsword_auto1，1.25s）。 */
    public static AnimationManager.AnimationAccessor<GreatswordChargeSlashAnimation> GREATSWORD_CHARGE_SLASH;

    public static AnimationManager.AnimationAccessor<StaffFengChuanHuaAnimation> STAFF_FENG_CHUAN_HUA;

    private AddonAnimations() {
    }

    @SubscribeEvent
    public static void onRegisterAnimations(AnimationManager.AnimationRegistryEvent event) {
        event.newBuilder(Tachiaddon.MOD_ID, AddonAnimations::build);
    }

    private static void build(AnimationManager.AnimationBuilder builder) {
        STAFF_FENG_CHUAN_HUA = builder.nextAccessor("biped/staff_feng_chuan_hua", StaffFengChuanHuaAnimation::new);
        // 0.15s 过渡 = Epic Fight 自己的默认值（StaticAnimation 的 3 参构造器就是 0.15）。
        // 收刀是从任意动作跨进来的，0.1 会显得"啪"一下切过去。
        SHEATH = builder.nextAccessor("biped/sheath",
                accessor -> new SheathAnimation(0.15F, accessor, Armatures.BIPED));

        // isRepeat = true：纳刀待机必须循环，才能在连招节点上"停住"不回落到持刀站姿。
        // 用 SheathIdleAnimation 而不是裸 StaticAnimation：后者 EntityState 全默认，
        // 一按方向键就会被 living motion 顶成走路动画（表现为"移动即解除纳刀"）。
        SHEATH_IDLE = builder.nextAccessor("biped/sheath_idle",
                accessor -> new SheathIdleAnimation(0.15F, accessor, Armatures.BIPED));

        // 资源是自己从 cdmoveset 的 katana_sheath_dash 精简而来的副本（只保留 animation 关键帧，
        // 61KB → 14KB），这样既能沿用 cdmoveset 的冲刺轨迹，又能挂自己的判定与事件。
        BATTOJUTSU = builder.nextAccessor("biped/battojutsu_dash",
                accessor -> new BattoJutsuAnimation(0.05F, accessor, Armatures.BIPED,
                        BattoJutsuAnimation.defaultPhases(Armatures.BIPED.get())));

        // 大剑蓄力三套同源动画（资源由 tools/gen_greatsword_charge_anims.py 生成）
        GREATSWORD_CHARGE_HOLD = builder.nextAccessor("biped/greatsword_charge_hold",
                accessor -> new GreatswordChargeHoldAnimation(0.12F, accessor, Armatures.BIPED));

        GREATSWORD_CHARGE_PULSE = builder.nextAccessor("biped/greatsword_charge_pulse",
                accessor -> new GreatswordChargePulseAnimation(0.06F, accessor, Armatures.BIPED));

        GREATSWORD_CHARGE_SLASH = builder.nextAccessor("biped/greatsword_charge_slash",
                accessor -> new GreatswordChargeSlashAnimation(0.08F, accessor, Armatures.BIPED,
                        GreatswordChargeSlashAnimation.defaultPhases(Armatures.BIPED.get())));
    }
}
