package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 自定义「药水效果」：只作为状态显示，不带任何数值副作用。
 *
 * <h2>为什么用自定义效果而不是原版失明</h2>
 * 需求是「像失明那样在目标身上显示一个 buff」，而不是真的让目标失明（那会顺带把怪物 AI 索敌关掉）。
 * 自定义 {@link MobEffect} 就是最干净的载体：有名字、有图标、有等级（amplifier），
 * 而且不会影响任何原版数值——易伤倍率仍由我们自己的层数逻辑结算。
 *
 * <h2>图标与颜色</h2>
 * 图标走 {@code assets/isekai_life/textures/mob_effect/<id>.png}（1.20.1 的默认解析路径）；
 * 这里的 color 只影响粒子与界面染色。
 */
public final class ModEffects {

    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, IsekaiLife.MOD_ID);

    /**
     * 死兆标记本身：目标被盯上了。
     *
     * <p>用 {@link MobEffectCategory#NEUTRAL} 而不是 HARMFUL：整合包里不少 BOSS
     * （例如 Cataclysm 的焰魔）会拒绝负面效果，用 HARMFUL 会导致效果根本挂不上去、玩家看不到提示；
     * 这个效果本来就只是状态显示，不需要负面语义。</p>
     */
    public static final RegistryObject<MobEffect> OMEN = EFFECTS.register("omen",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0x8A2BE2));

    /** 死兆易伤：每层一个等级，用来显示已经叠了几层（同样用 NEUTRAL 避免被 BOSS 免疫）。 */
    public static final RegistryObject<MobEffect> OMEN_VULNERABILITY = EFFECTS.register("omen_vulnerability",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0xE05A78));

    /**
     * 血之狂宴：施法中的状态标记（10 秒）。
     *
     * <p>它同时是<b>客户端渲染的唯一判据</b>：法阵、上升粒子、红线都只在
     * {@code player.hasEffect(BLOOD_FEAST)} 时画。用药水效果而不是自定义同步包，
     * 是因为 MobEffect 本身就是同步字段，剩余时长也自动同步给客户端（法阵可以按剩余时间淡出）。</p>
     *
     * <p>用 {@link MobEffectCategory#BENEFICIAL}：它需要显示在 HUD 上给玩家看剩余时间，
     * 而且不该被「清除负面效果」的能力顺手擦掉（血之狂宴是增益，不是 debuff）。</p>
     */
    public static final RegistryObject<MobEffect> BLOOD_FEAST = EFFECTS.register("blood_feast",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xB0101A));

    /**
     * 血液沸腾（30 秒）：吸血转真实伤害的状态标记。
     *
     * <p>同样只做状态标记 —— 转换逻辑在 {@code BerserkerHandler#grantRecovery} 里，
     * 客户端靠这个效果在 HUD 上显示倒计时（18×18 图标见 {@code textures/mob_effect/blood_boiling.png}）。</p>
     *
     * <p>它的<b>结束时刻</b>还承担一个职责：冷却从状态结束才开始计时，
     * 所以 {@code BloodBoilingHandler} 每 tick 检测「上一 tick 有、这一 tick 没有」来启动冷却。</p>
     */
    public static final RegistryObject<MobEffect> BLOOD_BOILING = EFFECTS.register("blood_boiling",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xD0200E));

    private ModEffects() {
    }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
    }

    /**
     * 纯状态占位效果。
     *
     * <p>⚠ 坑：1.20.1 的 {@code MobEffect(MobEffectCategory, int)} 构造函数是 {@code protected}，
     * 不能直接 {@code new MobEffect(...)}，必须开子类转一手（早期版本的公开构造是 1.20.2+ 才有的）。</p>
     */
    private static final class MarkerEffect extends MobEffect {
        private MarkerEffect(MobEffectCategory category, int color) {
            super(category, color);
        }
    }
}
