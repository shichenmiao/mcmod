package com.hm.efperfectblock;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.fml.ModList;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.data.reloader.SkillManager;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;

/**
 * 把 WOM（Weapons of Miracles）「反击」的招架表现内置进完美格挡：只要本模组判出一次完美格挡，
 * 就直接播放 WOM 对应武器的反击动画（ADVANCED_GUARD），不再要求玩家事先点出 {@code wom:counter_attack}。
 *
 * <h2>为什么是「借」而不是自己写</h2>
 * WOM 的反击动画按武器分派（巨剑 DASH、太刀 SHEATHED_COUNTER、AGONY_COUNTER …），还带位移与自带 hitbox。
 * 自己重写一份映射等于复制 WOM 的 {@code CounterAttack.getGuardMotion}，WOM 一升级就失配；
 * 所以这里直接调 WOM 那个方法拿 {@code AnimationAccessor}，只额外做「播放」这一步。
 *
 * <h2>为什么用反射而不是编译依赖</h2>
 * WOM 没有 Maven 坐标，做成 {@code compileOnly} 会把构建环境绑死在某个 WOM 版本上；而本模组的设计前提是
 * 「不装 WOM 也能用」。这里只需要一个已注册实例 + 一个 protected 方法，全部按名字反射，
 * WOM 不在时整条链路惰性跳过（{@link ModList#isLoaded} 先挡一层）。
 *
 * <h2>已知边界（踩坑记录）</h2>
 * <ol>
 *   <li><b>播出来的是真攻击，不是纯特效</b>：{@code getGuardMotion(ADVANCED_GUARD)} 返回的
 *       {@code Animations.SWEEPING_EDGE} / {@code GREATSWORD_DASH} 等全是 {@code AttackAnimation}，
 *       播放后 AttackPhase 会照常结算 —— 所以完美格挡会白送一记反击伤害 + 向前位移。
 *       这是本功能的预期效果（用户要的就是「完美招架 → 反击」），但**不扣体力**，
 *       与 WOM 原版「扣 3 体力换一次招架反击」不同。</li>
 *   <li><b>玩家自己装了反击技能时不重复播</b>：{@code wom:counter_attack} 装在 GUARD 槽时会自己播一次，
 *       我们再播就会把它的动画打断、变成「反击按了两次」。所以槽里是同一个技能实例时直接返回。</li>
 *   <li><b>动画为 null 就不播</b>：没有 ADVANCED_GUARD 动作的武器返回 null（弓/盾等），
 *       此时保持原版格挡表现，不能硬播空动画。</li>
 *   <li><b>Skill 实例必须从注册表拿</b>：不要自己 {@code new CounterAttack(builder)} ——
 *       builder 没有 registryName，{@code Skill} 构造器会 printStackTrace 一段
 *       「No registry name is given」的异常堆栈，看起来像启动错误。
 *       {@link SkillManager#getSkill} 拿到的就是 WOM 注册好的那个实例。</li>
 *   <li><b>异常要解包</b>：反射调用的失败都包在 {@link InvocationTargetException} 里，
 *       直接打 {@code toString()} 只会看到 "InvocationTargetException"，真实原因在 cause 里。</li>
 * </ol>
 */
public final class WomCounterIntegration {
    /** WOM 的 modId。 */
    private static final String WOM_MOD_ID = "wom";

    /** WOM 反击技能的注册名。 */
    private static final ResourceLocation COUNTER_ATTACK_ID = new ResourceLocation(WOM_MOD_ID, "counter_attack");

    /** 播放时使用的过渡时间：WOM 原版按 timing 取 -0.15 / 0 / 0.15，我们的窗口只有 8 tick，固定用 0.15。 */
    private static final float TRANSITION_TIME = 0.15F;

    /** 惰性初始化：只试一次（失败也不反复打日志）。 */
    private static boolean initialized;
    private static boolean broken;

    /** WOM 已注册的 CounterAttack 实例（复用它查动画表，不新建）。 */
    @Nullable
    private static Skill counterSkill;

    @Nullable
    private static Method getGuardMotion;

    private WomCounterIntegration() {
    }

    /** 初始化失败只记一次，避免每 tick 刷屏。 */
    private static void init() {
        if (initialized) {
            return;
        }

        initialized = true;

        if (!ModList.get().isLoaded(WOM_MOD_ID)) {
            return;
        }

        try {
            Skill registered = SkillManager.getSkill(COUNTER_ATTACK_ID.toString());

            if (registered == null) {
                return;
            }

            counterSkill = registered;

            // getGuardMotion 是 protected：getMethod 找不到，必须 getDeclaredMethod + setAccessible
            getGuardMotion = registered.getClass().getDeclaredMethod("getGuardMotion", SkillContainer.class,
                    PlayerPatch.class, CapabilityItem.class, GuardSkill.BlockType.class);
            getGuardMotion.setAccessible(true);

            PerfectBlockMod.LOGGER.info("[{}] wom counter integration ready (skill={})", PerfectBlockMod.MOD_ID,
                    COUNTER_ATTACK_ID);
        } catch (Throwable problem) {
            // Throwable 而不是 Exception：任何失败都只应该降级成「不播反击」，不能让完美格挡本身崩掉
            broken = true;
            PerfectBlockMod.LOGGER.warn("[{}] wom counter integration disabled: {}", PerfectBlockMod.MOD_ID,
                    unwrap(problem).toString());
        }
    }

    /**
     * 完美格挡触发后调用：能播就播一次 WOM 的反击动画。
     *
     * <p><b>注意</b>：播的是真攻击动画，会结算一记反击伤害与位移，且不扣体力（见类注释第 1 条）。</p>
     *
     * @param player 触发完美格挡的玩家（服务端）
     */
    public static void onPerfectBlock(ServerPlayer player) {
        if (broken) {
            return;
        }

        // 配置可能还没加载（极早期调用），safeGet 给默认值，避免 ForgeConfigSpec.get() 抛 IllegalStateException
        if (!PerfectBlockConfig.safeGet(PerfectBlockConfig.WOM_COUNTER_ATTACK, true)) {
            return;
        }

        init();

        if (counterSkill == null || getGuardMotion == null) {
            return;
        }

        ServerPlayerPatch patch = EpicFightCapabilities.getServerPlayerPatch(player);

        if (patch == null) {
            return;
        }

        SkillContainer guard = patch.getSkill(SkillSlots.GUARD);

        // 玩家自己带着反击技能：它会在自己的监听里播，这次交给它，避免同一刀播两次
        if (guard == null || guard.getSkill() == counterSkill) {
            return;
        }

        CapabilityItem itemCapability = patch.getHoldingItemCapability(InteractionHand.MAIN_HAND);

        if (itemCapability == null) {
            return;
        }

        try {
            Object animation = getGuardMotion.invoke(counterSkill, guard, patch, itemCapability,
                    GuardSkill.BlockType.ADVANCED_GUARD);

            if (animation == null) {
                return;
            }

            @SuppressWarnings("unchecked")
            AssetAccessor<? extends StaticAnimation> anim = (AssetAccessor<? extends StaticAnimation>) animation;

            patch.playAnimationSynchronized(anim, TRANSITION_TIME);

            if (PerfectBlockConfig.safeGet(PerfectBlockConfig.LOG, false)) {
                PerfectBlockMod.LOGGER.info("[{}] wom counter played: player={} weapon={}", PerfectBlockMod.MOD_ID,
                        player.getGameProfile().getName(), itemCapability.getWeaponCategory());
            }
        } catch (Throwable problem) {
            // 单次失败不影响判定：完美格挡的音效/HUD 已经发过了；但异常要打全，否则只能靠猜
            PerfectBlockMod.LOGGER.warn("[{}] wom counter failed for {}: {}", PerfectBlockMod.MOD_ID,
                    player.getGameProfile().getName(), unwrap(problem).toString(),
                    unwrap(problem));
        }
    }

    /** 反射调用失败的真实原因在 {@code InvocationTargetException#getCause()} 里。 */
    private static Throwable unwrap(Throwable problem) {
        if (problem instanceof InvocationTargetException invocation && invocation.getCause() != null) {
            return invocation.getCause();
        }

        return problem;
    }
}
