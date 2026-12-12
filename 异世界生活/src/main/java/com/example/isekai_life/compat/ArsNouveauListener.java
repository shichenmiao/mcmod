package com.example.isekai_life.compat;

import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.glyph.GlyphHandler;
import com.example.isekai_life.glyph.IsekaiGlyph;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.MagicianEffects;
import com.example.isekai_life.skill.PriestEffects;
import com.example.isekai_life.skill.PriestHandler;
import com.example.isekai_life.skill.SkillTreeData;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.SpellDamageEvent;
import com.hollingsworth.arsnouveau.api.event.SpellResolveEvent;
import com.hollingsworth.arsnouveau.api.spell.AbstractAugment;
import com.hollingsworth.arsnouveau.api.spell.AbstractCastMethod;
import com.hollingsworth.arsnouveau.api.spell.AbstractEffect;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.common.spell.method.MethodUnderfoot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 「新生魔艺」（Ars Nouveau）的接入点：牧师两条流派的法术侧全部落在这两个事件上。
 *
 * <h2>为什么钉这两个事件</h2>
 * <ul>
 *   <li>{@link EffectResolveEvent.Pre}：每个效果部件结算<b>之前</b>派发，带得到施法者、
 *       目标（{@code rayTraceResult}）、部件本身与 {@link SpellStats}。
 *       「治疗法术」与「把治疗改成扣血」都要在结算前决定，否则治疗已经落地了。</li>
 *   <li>{@link SpellDamageEvent}：法术伤害真正造成之前派发，{@code damage} 是 public 字段，
 *       可以直接改 —— 这就是「伤害法术 −80%」与「伤害的 50% 回队友」两个口径的唯一落点。</li>
 * </ul>
 *
 * <h2>为什么这个类要「存在才加载」</h2>
 * 它 import 了新生魔艺的类型。没装那个模组时，只要这个类被 JVM 加载就会
 * {@code NoClassDefFoundError}。所以 {@code IsekaiLife} 先判 {@code ModList.isLoaded("ars_nouveau")}
 * 再调 {@link #register()}，和「完美格挡组」用的是同一套写法。
 *
 * <p>⚠ 不取消 {@code SpellDamageEvent}、不改法术本身的花费与射程：我们只调数值，
 * 法术的粒子、音效、后续部件全部保持原样。
 */
public final class ArsNouveauListener {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/ars");

    private ArsNouveauListener() {
    }

    /** 由 {@code IsekaiLife} 在确认模组存在后调用（只注册一次）。 */
    public static void register() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(ArsNouveauListener.class);
    }

    // ==================================================================
    // 定位增强（isekai_life:glyph_locate）：四种施法方式的联动
    // ==================================================================

    /**
     * 法术开始结算前：按施法方式改写目标，并把命中点记成「定位锚点」。
     *
     * <h2>为什么挂在 {@code SpellResolveEvent.Pre} 而不是各部件自己的回调</h2>
     * 这个事件在 {@code SpellResolver#resolveAllEffects} 开头派发一次，那时施法方式已经算完
     * 目标（弹射物是命中瞬间、接触是右键瞬间、自身/足下是起手瞬间），而效果还没开始吃目标。
     * 增强本身不参与结算（{@code resolveAllEffects} 的循环里遇到 {@code AbstractAugment} 直接跳过），
     * 所以这里是它唯一能动手的时机。
     *
     * <h2>为什么必须同时写 {@code event.rayTraceResult} 与 {@code event.resolver.hitResult}</h2>
     * 反编译确认：事件构造时把 {@code resolver.hitResult} 的值拷进了 {@code rayTraceResult}，
     * 之后循环每一轮都重新 {@code getfield hitResult} 来喂 {@code SpellStats} 与
     * {@code AbstractEffect#onResolve}。所以：
     * <ul>
     *   <li>只改 {@code event.rayTraceResult} → 下游没人读它，等于没改；</li>
     *   <li>只改 {@code resolver.hitResult} → 效果确实换了目标，但同事件的其它监听器看到的还是旧值；</li>
     * </ul>
     * 两处都写才是「整条链 + 旁观者」一致的唯一写法。
     *
     * <h2>为什么只在 {@code getCurrentIndex() == 0} 时执行</h2>
     * {@code SpellResolver#resume}（延时魔符到点后的恢复）<b>同样</b>会派发
     * {@code SpellResolveEvent.Pre}（反编译确认）。那时索引已越过延时魔符，
     * 若照样执行，「足下 + 定位 → 延时 → 尖牙」会在 3 秒后再把目标改一遍，
     * 表现为「延时陷阱自己跑回去了」。首次结算时索引恒为 0，用它当闸门。
     */
    @SubscribeEvent
    public static void onSpellResolve(SpellResolveEvent.Pre event) {
        if (event.world == null || event.world.isClientSide) {
            return;
        }
        if (!(event.shooter instanceof ServerPlayer player)) {
            // 法术炮台 / 符文 / 生物施法：没有「玩家的职业与天赋」可判，也没有锚点可存
            return;
        }
        if (event.spell == null || event.context == null || event.resolver == null) {
            return;
        }
        if (event.context.getCurrentIndex() != 0) {
            return;
        }

        List<AbstractSpellPart> recipe = event.spell.recipe;
        AbstractCastMethod method = castMethodOf(recipe);
        if (method == null || !hasLocateAugment(recipe)) {
            return;
        }
        // 准入与 0.8.0 完全相同：职业 → 天赋。失败只提示、不取消，退化成「没有这个增强」。
        if (!GlyphHandler.checkCast(player, IsekaiGlyph.LOCATE)) {
            return;
        }

        if (method instanceof MethodUnderfoot) {
            // 原生「足下」把目标定在脚底地板（below(), DOWN）。定位要的是「脚所在格中心」：
            // 给的是脚下支撑面 + UP，于是放置类效果（blockPos.relative(direction)）正好落在脚格，
            // 而只读 location 的效果（尖牙 / 爆炸）落在格子中心而不是嵌进地板半格。
            BlockPos foot = player.blockPosition();
            event.rayTraceResult = blockAt(foot);
            event.resolver.hitResult = event.rayTraceResult;
            GlyphHandler.recordAnchor(player, foot);
            return;
        }

        if (method instanceof MethodSelf) {
            Optional<GlyphHandler.Anchor> anchor = GlyphHandler.readAnchor(player);
            if (anchor.isEmpty()) {
                GlyphHandler.announceAnchorMissing(player, false);
                // ⚠ 必须取消。「自身 + 定位 → 爆炸」在没有锚点时，目标仍是施法者自己，
                //    不取消就是把自己炸伤——这是最容易被当成 bug 的失败模式。
                //    取消后 resolveAllEffects 直接 return（反编译确认），整条法术不结算。
                event.setCanceled(true);
                return;
            }
            String dimension = player.level().dimension().location().toString();
            if (!anchor.get().dimension().equals(dimension)) {
                // 跨维度：坐标没有意义，同样拒绝，而不是「打到另一个维度的同坐标上」
                GlyphHandler.announceAnchorMissing(player, true);
                event.setCanceled(true);
                return;
            }
            BlockPos pos = anchor.get().pos();
            event.rayTraceResult = blockAt(pos);
            event.resolver.hitResult = event.rayTraceResult;
            GlyphHandler.announceAnchorRedirect(player, pos);
            return;
        }

        if (method instanceof MethodProjectile || method instanceof MethodTouch) {
            // 弹射物 / 接触：命中点本身就是玩家想要的地方，所以不改本次目标，只记下来。
            // 之后用「自身 + 定位」就能把别的法术重定向到这里。
            BlockPos pos = anchorOf(event.rayTraceResult);
            if (pos != null) {
                GlyphHandler.recordAnchor(player, pos);
            }
            return;
        }
    }

    /** 链首必须是施法方式；不是就与定位无关。 */
    private static AbstractCastMethod castMethodOf(List<AbstractSpellPart> recipe) {
        if (recipe == null || recipe.isEmpty()) {
            return null;
        }
        return recipe.get(0) instanceof AbstractCastMethod method ? method : null;
    }

    /**
     * 施法方式后面那段「连续增强」里有没有定位。
     *
     * <p>与官方 {@code Spell#getAugments(index, caster)} 同一套口径：从 {@code index + 1} 起
     * 一路吃到第一个非增强部件。超出这段的增强属于后面的部件，不算在这个施法方式头上。</p>
     *
     * <p>比的是实例而不是注册名（{@link ArsGlyphCompat#locateAugment()}）：同一格里可能躺着
     * 别的模组的同名增强，比实例最省事也最准。</p>
     */
    private static boolean hasLocateAugment(List<AbstractSpellPart> recipe) {
        AbstractAugment locate = ArsGlyphCompat.locateAugment();
        if (locate == null || recipe == null) {
            return false;
        }
        for (int i = 1; i < recipe.size(); i++) {
            if (!(recipe.get(i) instanceof AbstractAugment augment)) {
                break;
            }
            if (augment == locate) {
                return true;
            }
        }
        return false;
    }

    /** 方块坐标 → 命中结果（三个参数的含义见 0.8.0 里定位魔符的那段注释，口径未变）。 */
    private static BlockHitResult blockAt(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos.below(), false);
    }

    /**
     * 从命中结果里取「锚点格」。
     *
     * <ul>
     *   <li>方块命中：取贴着命中面的那一格（{@code getBlockPos().relative(getDirection())}），
     *       这样「接触 + 定位」记住的是「方块表面外侧」，而不是方块内部；</li>
     *   <li>实体命中：取它所在的方块；</li>
     *   <li>其它（{@code MISS} 等）：按精确坐标取整。</li>
     * </ul>
     *
     * @return 没有可用命中点（{@code null} / {@code MISS}）时返回 {@code null}，
     *         调用方据此保持旧锚点不变
     */
    private static BlockPos anchorOf(HitResult hit) {
        if (hit instanceof BlockHitResult blockHit) {
            return blockHit.getBlockPos().relative(blockHit.getDirection());
        }
        if (hit instanceof EntityHitResult entityHit) {
            return entityHit.getEntity().blockPosition();
        }
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            return BlockPos.containing(hit.getLocation());
        }
        return null;
    }

    /**
     * 效果结算前：治愈流派标记治疗目标、伤害流派把治疗改成扣血。
     */
    @SubscribeEvent
    public static void onEffectResolve(EffectResolveEvent.Pre event) {
        if (!(event.shooter instanceof ServerPlayer caster) || caster.level().isClientSide) {
            return;
        }
        PriestEffects.School school = schoolOf(caster);
        if (school == PriestEffects.School.NONE) {
            return;
        }
        AbstractEffect effect = event.resolveEffect;
        if (effect == null || !isHealingGlyph(effect)) {
            return;
        }
        LivingEntity target = targetOf(event.rayTraceResult);
        if (target == null) {
            return;
        }
        if (school == PriestEffects.School.HEALING) {
            // 真正放大发生在 LivingHealEvent（见 PriestHandler.onHeal），这里只打标记。
            PriestHandler.markHealBoost(target);
            return;
        }

        // 伤害流派：治疗法术不再治疗，改为对同一目标造成等量伤害。
        event.setCanceled(true);
        double wouldBeHeal = healAmount(effect, event.spellStats);
        double damage = PriestEffects.healingTurnedIntoDamage(wouldBeHeal);
        if (damage <= 0.0D) {
            return;
        }
        target.hurt(caster.damageSources().indirectMagic(caster, caster), (float) damage);
        if (target instanceof net.minecraft.world.entity.player.Player hurt) {
            hurt.displayClientMessage(
                    Component.translatable("isekai.message.priest_heal_turned"), true);
        }
        LOGGER.info("[priest] 治疗转扣血 caster={} target={} heal={} damage={}",
                caster.getGameProfile().getName(), target.getName().getString(), wouldBeHeal, damage);
    }

    /**
     * 法术伤害：治愈流派 −80%，伤害流派把 50% 转成队友治疗。
     *
     * <p>⚠ 必须监听 {@code SpellDamageEvent.Pre} 而不是基类 {@code SpellDamageEvent}：
     * 基类下还有 {@code Post}，而 Forge 的事件总线会把「注册了基类的监听器」同时投给两个子类事件——
     * 写成基类会让 −80% 乘两遍（10 点变成 0.4 点），而且 Post 阶段改 damage 已经不影响结算。
     * 反编译核对过：{@code IDamageEffect#attemptDamage} 是「post(Pre) → 读 event.damage → hurt」，
     * 所以改 Pre 的字段就是有效改动。</p>
     */
    @SubscribeEvent
    public static void onSpellDamage(SpellDamageEvent.Pre event) {
        if (!(event.caster instanceof ServerPlayer caster) || caster.level().isClientSide) {
            return;
        }
        // 魔法师：法术伤害 ×1.10（学了根节点「魔符铭刻」才有）。一个人只有一个血誓，
        // 所以与下面牧师的 −80% / 转队友治疗不可能是同一次伤害上的两套系数。
        if (PlayerData.getOath(caster) == BloodOath.MAGICIAN) {
            float before = event.damage;
            event.damage = (float) MagicianEffects.spellDamage(SkillTreeData.learned(caster), before);
            if (event.damage != before) {
                LOGGER.info("[magician] 法术伤害 x{} caster={} {} -> {}",
                        MagicianEffects.spellDamageMultiplier(SkillTreeData.learned(caster)),
                        caster.getGameProfile().getName(), before, event.damage);
            }
            return;
        }
        PriestEffects.School school = schoolOf(caster);
        if (school == PriestEffects.School.NONE) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(caster);
        if (school == PriestEffects.School.HEALING) {
            event.damage = (float) PriestEffects.spellDamage(learned, event.damage);
            return;
        }
        double heal = PriestEffects.teammateHeal(learned, event.damage);
        if (heal <= 0.0D) {
            return;
        }
        List<ServerPlayer> teammates = caster.level().getEntitiesOfClass(
                ServerPlayer.class,
                caster.getBoundingBox().inflate(PriestEffects.TEAMMATE_RADIUS),
                mate -> mate != caster && mate.isAlive());
        for (ServerPlayer mate : teammates) {
            mate.heal((float) heal);
        }
        if (!teammates.isEmpty()) {
            LOGGER.info("[priest] 法术伤害转队友治疗 caster={} damage={} heal={} teammates={}",
                    caster.getGameProfile().getName(), event.damage, heal, teammates.size());
        }
    }

    private static PriestEffects.School schoolOf(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.PRIEST
                ? PriestHandler.school(player)
                : PriestEffects.School.NONE;
    }

    private static boolean isHealingGlyph(AbstractEffect effect) {
        ResourceLocation id = effect.getRegistryName();
        return id != null && PriestEffects.isHealingGlyph(id.getPath());
    }

    private static LivingEntity targetOf(net.minecraft.world.phys.HitResult hit) {
        if (hit instanceof EntityHitResult entityHit) {
            Entity entity = entityHit.getEntity();
            if (entity instanceof LivingEntity living) {
                return living;
            }
        }
        return null;
    }

    /** 与新生魔艺治疗部件内部一致的公式：{@code 基础值 + 增幅值 × 增幅倍率}。 */
    private static double healAmount(AbstractEffect effect, SpellStats stats) {
        if (effect.GENERIC_DOUBLE == null || effect.AMP_VALUE == null) {
            return 0.0D;
        }
        double amp = stats == null ? 0.0D : stats.getAmpMultiplier();
        return PriestEffects.baseHealAmount(effect.GENERIC_DOUBLE.get(), effect.AMP_VALUE.get(), amp);
    }
}
