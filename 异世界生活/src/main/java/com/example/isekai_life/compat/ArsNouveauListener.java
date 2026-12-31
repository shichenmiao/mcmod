package com.example.isekai_life.compat;

import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.glyph.GlyphHandler;
import com.example.isekai_life.glyph.IsekaiGlyph;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.MagicianEffects;
import com.example.isekai_life.skill.MagicianHandler;
import com.example.isekai_life.skill.PriestEffects;
import com.example.isekai_life.skill.PriestHandler;
import com.example.isekai_life.skill.SkillTreeData;
import com.example.isekai_life.skill.TeamRules;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.SpellDamageEvent;
import com.hollingsworth.arsnouveau.api.event.SpellResolveEvent;
import com.hollingsworth.arsnouveau.api.item.ICasterTool;
import com.hollingsworth.arsnouveau.api.mana.IManaCap;
import com.hollingsworth.arsnouveau.api.spell.AbstractAugment;
import com.hollingsworth.arsnouveau.api.spell.AbstractCastMethod;
import com.hollingsworth.arsnouveau.api.spell.AbstractEffect;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.ISpellCaster;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.common.spell.method.MethodUnderfoot;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 「新生魔艺」（Ars Nouveau）的接入点：牧师与魔法师的法术侧全部落在这三个事件上。
 *
 * <h2>为什么钉这三个事件</h2>
 * <ul>
 *   <li>{@link EffectResolveEvent.Pre}：每个效果部件结算<b>之前</b>派发，带得到施法者、
 *       目标（{@code rayTraceResult}）、部件本身与 {@link SpellStats}。
 *       「治疗法术」与「把治疗改成扣血」都要在结算前决定，否则治疗已经落地了。</li>
 *   <li>{@link SpellResolveEvent.Pre}：整条法术开始结算前派发一次，是「定位增强」改写命中点的唯一时机，
 *       也是魔法师判断「本次法术是否用了定位锚点」的唯一入口。</li>
 *   <li>{@link SpellDamageEvent}：法术伤害真正造成之前派发，{@code damage} 是 public 字段，
 *       可以直接改 —— 这就是牧师「伤害 −80% / 转队友治疗」与魔法师「流派倍率 / 连锁 / 法阵」的唯一落点。</li>
 * </ul>
 *
 * <h2>为什么这个类要「存在才加载」</h2>
 * 它 import 了新生魔艺的类型。没装那个模组时，只要这个类被 JVM 加载就会
 * {@code NoClassDefFoundError}。所以 {@code IsekaiLife} 先判 {@code ModList.isLoaded("ars_nouveau")}
 * 再调 {@link #register()}，和「完美格挡组」用的是同一套写法。
 *
 * <h2>魔法师为什么走「钩子」而不是直接进 Handler</h2>
 * {@code MagicianHandler} 必须在没装新生魔艺的整合包里也能安全加载（它监听的是 Forge 事件）。
 * 所以它只定义 {@link MagicianHandler.ManaBridgeHook} / {@link MagicianHandler.SpellbladeTriggerHook}
 * 两个函数式接口，由本类在 {@link #register()} 里用 Ars 的类型实现并注入。
 * 这样「读法术书 / 读写魔力 / 执行 SpellResolver」全部留在本类，
 * {@code MagicianHandler} 保持零 Ars import。
 *
 * <p>⚠ 不取消 {@code SpellDamageEvent}、不改法术本身的花费与射程：我们只调数值，
 * 法术的粒子、音效、后续部件全部保持原样。</p>
 */
public final class ArsNouveauListener {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/ars");

    /** 定位锚点施法的时间戳：玩家 UUID → 最近一次「用了定位增强」的 gameTime。 */
    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LOCATE_CAST.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        LOCATE_CAST.clear();
    }

    private static final Map<UUID, Long> LOCATE_CAST = new HashMap<>();

    /** 定位锚点加成的消费窗口：100t = 5 秒（弹射物飞行 + 命中结算的合理上限）。 */
    private static final int LOCATE_CAST_WINDOW_TICKS = 100;

    /** 连锁弹射的防递归守卫：玩家 UUID（弹射伤害不得再次触发连锁）。 */
    private static final Set<UUID> IN_CHAIN_BOUNCE = new HashSet<>();

    private ArsNouveauListener() {
    }

    /** 由 {@code IsekaiLife} 在确认模组存在后调用（只注册一次）。 */
    public static void register() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(ArsNouveauListener.class);
        // 魔法师侧的两个桥：一个读写魔力，一个甩副手法术书。
        // 放在这里而不是 MagicianHandler 的静态块：只有确认 Ars 存在时这些实现类才会被加载。
        MagicianHandler.installManaBridge(new ManaBridge());
        MagicianHandler.installSpellbladeTrigger(new SpellbladeTrigger());
        LOGGER.info("[magician] 已注入魔力桥与副手魔纹触发器");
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

        // 魔法师「过载铭文」只认「本次法术确实用了定位增强」。在这里打时间戳，
        // 在 SpellDamageEvent 里消费一次（见 consumeLocateCast）。
        LOCATE_CAST.put(player.getUUID(), player.level().getGameTime());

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
                // 这次定位施法没有落地，过载铭文的 5 秒窗口也不该留着（否则下一个法术会误吃 +60%）
                LOCATE_CAST.remove(player.getUUID());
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
                LOCATE_CAST.remove(player.getUUID());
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

    // ==================================================================
    // 治疗解析：光牧标记强化 / 暗牧把治疗改成扣血
    // ==================================================================

    /**
     * 效果结算前：治愈流派标记治疗目标并上报，伤害流派把治疗改成扣血。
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
        double wouldBeHeal = healAmount(effect, event.spellStats);
        if (school == PriestEffects.School.HEALING) {
            // 真正放大发生在 LivingHealEvent（见 PriestHandler.onHeal），这里只打标记；
            // 同时把「预期治疗量」交给光牧后端，供护盾 / 过量治疗转吸收等后续逻辑使用。
            PriestHandler.markHealBoost(target);
            PriestHandler.onHolyHealResolved(caster, target, wouldBeHeal);
            return;
        }

        // 伤害流派：治疗法术不再治疗，改为对同一目标造成等量伤害（异端审判按 150% 结算）。
        event.setCanceled(true);
        double damage = PriestEffects.healingTurnedIntoDamage(
                SkillTreeData.learned(caster), wouldBeHeal);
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

    // ==================================================================
    // 法术伤害：牧师两条流派 / 魔法师两条流派
    // ==================================================================

    /**
     * 法术伤害：牧师按流派改数值，魔法师按流派叠加乘区 / 触发连锁与法阵。
     *
     * <p>⚠ 必须监听 {@code SpellDamageEvent.Pre} 而不是基类 {@code SpellDamageEvent}：
     * 基类下还有 {@code Post}，而 Forge 的事件总线会把「注册了基类的监听器」同时投给两个子类事件——
     * 写成基类会让系数乘两遍（10 点变成 0.4 点），而且 Post 阶段改 damage 已经不影响结算。
     * 反编译核对过：{@code IDamageEffect#attemptDamage} 是「post(Pre) → 读 event.damage → hurt」，
     * 所以改 Pre 的字段就是有效改动。</p>
     */
    @SubscribeEvent
    public static void onSpellDamage(SpellDamageEvent.Pre event) {
        if (!(event.caster instanceof ServerPlayer caster) || caster.level().isClientSide) {
            return;
        }
        // 魔法师：一个玩家只有一个血誓，与下面的牧师分支不可能同时命中
        if (PlayerData.getOath(caster) == BloodOath.MAGICIAN) {
            handleMagicianSpellDamage(caster, event);
            return;
        }

        PriestEffects.School school = schoolOf(caster);
        if (school == PriestEffects.School.NONE) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(caster);
        LivingEntity target = targetOf(event.target);

        if (school == PriestEffects.School.HEALING) {
            // 光牧：对亡灵不承受 −80% 惩罚，反而 ×1.50（治疗法术本身就是亡灵的克星）
            if (target != null && target.getMobType() == MobType.UNDEAD) {
                event.damage = (float) (event.damage * 1.50D);
            } else {
                event.damage = (float) PriestEffects.spellDamage(learned, event.damage);
            }
            return;
        }

        // 暗牧：狂热献血 / 狂热献祭 / 共鸣咏唱的乘区，再加队友回血、自身吸血、
        // 痛楚诅咒挂层与狂热献祭的凋零/易伤 —— 这些细节全在 PriestHandler 内部。
        // 狂热献祭的 +45% 已经在 darkSpellDamageMultiplier 的 boolean 分支里，只乘一次。
        event.damage = (float) (event.damage
                * PriestEffects.darkSpellDamageMultiplier(
                        learned, PriestHandler.isFanaticSacrificeActive(caster)));
        if (target != null && event.damage > 0.0F) {
            PriestHandler.onDarkSpellDamage(caster, target, event.damage);
        }
    }

    /**
     * 魔法师的法术伤害链。
     *
     * <p>结算顺序（与任务书一致，不能调换）：流派基础乘区 → 过载/共鸣/附魔师之剑 →
     * 法阵蓄势消费 → 连锁弹射 → 施法反馈。连锁放在最后是为了让它吃到「已经放大的」伤害，
     * 否则弹射伤害会跳过所有乘区，越到后期越像没点天赋。</p>
     */
    private static void handleMagicianSpellDamage(ServerPlayer caster, SpellDamageEvent.Pre event) {
        float before = event.damage;
        if (before <= 0.0F) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(caster);
        MagicianEffects.School school = MagicianEffects.school(learned);
        if (school == MagicianEffects.School.NONE) {
            return;
        }
        LivingEntity target = targetOf(event.target);

        // 魔符铭刻（旧口径）：学了根节点就 +10%。P2-3 没有删掉它——
        // 删了等于「点了根节点的老玩家升级后凭空少 10%」，而且魔符铭刻仍是魔符流的流派根。
        double multiplier = MagicianEffects.spellDamageMultiplier(learned);
        // 奥术流转（通用树根）：施法后 3 秒内法伤 +10%
        if (caster.hasEffect(ModEffects.ARCANE_FLOW.get())) {
            multiplier *= MagicianEffects.arcaneFlowDamageMultiplier(true);
        }

        if (school == MagicianEffects.School.GLYPH) {
            // 过载铭文：只有「本次法术确实用过定位增强」才 +60%（消费一次）
            if (MagicianEffects.hasOverloadGlyph(learned) && consumeLocateCast(caster)) {
                multiplier *= 1.0D + MagicianEffects.OVERLOAD_GLYPH_DMG_BONUS;
            }
        } else {
            boolean enchantersSword = MagicianEffects.isEnchantersSword(mainHandId(caster));
            multiplier *= MagicianEffects.spellbladeSpellMultiplier(learned, enchantersSword);
        }
        event.damage = (float) (before * multiplier);

        // 奥术法阵：蓄势状态被本次法术伤害消费，在目标点铺 3 次连爆
        if (school == MagicianEffects.School.GLYPH
                && MagicianEffects.hasArcaneMatrix(learned)
                && target != null
                && caster.hasEffect(ModEffects.ARCANE_MATRIX.get())) {
            caster.removeEffect(ModEffects.ARCANE_MATRIX.get());
            MagicianHandler.spawnArcaneMatrix(caster, target.position(), event.damage);
        }

        // 连锁魔符：向命中目标 6 格内最多 3 个非友军弹射，每次 −15%
        if (school == MagicianEffects.School.GLYPH
                && MagicianEffects.hasChainGlyph(learned)
                && target != null) {
            chainBounce(caster, target, event.damage);
        }

        // 奥术流转 / 快速咏唱：每次施法都给反馈（无论是否造成伤害差异）
        MagicianHandler.onSpellCastFeedback(caster);

        if (Math.abs(event.damage - before) > 1.0E-4F) {
            LOGGER.info("[magician] 法术伤害 x{} caster={} {} -> {}",
                    String.format(java.util.Locale.ROOT, "%.3f", event.damage / before),
                    caster.getGameProfile().getName(), before, event.damage);
        }
    }

    /**
     * 连锁弹射：对主目标周围 {@link MagicianEffects#CHAIN_RADIUS} 格内最多 3 个非友军各打一次。
     *
     * <p>{@link #IN_CHAIN_BOUNCE} 防递归：弹射伤害本身是间接魔法伤害，不会再进
     * {@code SpellDamageEvent}，但会在某些模组的伤害管线里被再次识别成法术；
     * 加一道守卫比事后排查「弹射无限循环」便宜得多。</p>
     */
    private static void chainBounce(ServerPlayer caster, LivingEntity primary, double baseDamage) {
        if (baseDamage <= 0.0D) {
            return;
        }
        UUID id = caster.getUUID();
        if (!IN_CHAIN_BOUNCE.add(id)) {
            return;
        }
        try {
            AABB box = new AABB(primary.position(), primary.position())
                    .inflate(MagicianEffects.CHAIN_RADIUS);
            List<LivingEntity> candidates = new ArrayList<>(caster.level()
                    .getEntitiesOfClass(LivingEntity.class, box,
                            entity -> entity.isAlive()
                                    && entity != primary
                                    && entity != caster
                                    && !isFriendly(caster, entity)));
            candidates.sort((a, b) -> Double.compare(
                    a.distanceToSqr(primary), b.distanceToSqr(primary)));
            int bounce = 1;
            for (LivingEntity target : candidates) {
                if (bounce > MagicianEffects.CHAIN_MAX_TARGETS) {
                    break;
                }
                double damage = MagicianEffects.chainDamage(baseDamage, bounce);
                bounce++;
                if (damage <= 0.0D) {
                    continue;
                }
                target.invulnerableTime = 0;
                target.hurt(caster.damageSources().indirectMagic(caster, caster), (float) damage);
            }
        } finally {
            IN_CHAIN_BOUNCE.remove(id);
        }
    }

    // ==================================================================
    // 兼容层内部工具
    // ==================================================================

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

    private static LivingEntity targetOf(Entity entity) {
        return entity instanceof LivingEntity living ? living : null;
    }

    /** 与新生魔艺治疗部件内部一致的公式：{@code 基础值 + 增幅值 × 增幅倍率}。 */
    private static double healAmount(AbstractEffect effect, SpellStats stats) {
        if (effect.GENERIC_DOUBLE == null || effect.AMP_VALUE == null) {
            return 0.0D;
        }
        double amp = stats == null ? 0.0D : stats.getAmpMultiplier();
        return PriestEffects.baseHealAmount(effect.GENERIC_DOUBLE.get(), effect.AMP_VALUE.get(), amp);
    }

    /** 主手物品的注册名（给 {@code enchanters_sword} 判定用）；空手返回 {@code null}。 */
    private static String mainHandId(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            return null;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id == null ? null : id.toString();
    }

    /**
     * 消费一次「定位施法」标记。
     *
     * <p>只消费一次：同一条法术链里有多个伤害部件时，过载铭文只加成第一段；
     * 时间戳「比现在还晚」说明换了存档（每次存档 gameTime 从 0 起），同样按过期处理。</p>
     */
    private static boolean consumeLocateCast(ServerPlayer player) {
        Long at = LOCATE_CAST.remove(player.getUUID());
        if (at == null) {
            return false;
        }
        long current = player.level().getGameTime();
        return current >= at && current - at <= LOCATE_CAST_WINDOW_TICKS;
    }

    /** 友军判定：与其它 AOE 走 {@link TeamRules} 的同一口径（含宠物）。 */
    private static boolean isFriendly(ServerPlayer player, LivingEntity target) {
        boolean self = target == player;
        boolean sameTeam = player.isAlliedTo(target);
        boolean owned = target instanceof OwnableEntity ownable
                && player.getUUID().equals(ownable.getOwnerUUID());
        return TeamRules.isFriendly(self, sameTeam, owned, false);
    }

    // ==================================================================
    // 魔法师桥的实现：魔力（IManaCap）与副手法术书（ISpellCaster）
    // ==================================================================

    /**
     * 魔力桥：直接读写玩家实体上的 {@code IManaCap}。
     *
     * <p>走 {@code CapabilityRegistry.getMana(player)} 而不是自己 new 一个 cap：
     * 只有实体上那份 cap 会被新生魔艺的消耗 / 回复 / 同步包真正读改。</p>
     */
    private static final class ManaBridge implements MagicianHandler.ManaBridgeHook {

        private static IManaCap mana(ServerPlayer player) {
            return CapabilityRegistry.getMana(player).orElse(null);
        }

        @Override
        public double currentMana(ServerPlayer player) {
            IManaCap cap = mana(player);
            return cap == null ? 0.0D : cap.getCurrentMana();
        }

        @Override
        public double maxMana(ServerPlayer player) {
            IManaCap cap = mana(player);
            return cap == null ? 0.0D : cap.getMaxMana();
        }

        @Override
        public boolean spendMana(ServerPlayer player, double amount) {
            if (amount <= 0.0D) {
                return true;
            }
            IManaCap cap = mana(player);
            // 留 1e-6 的浮点余量：cap 内部同样是 double，直接比较会在「刚好够」时偶发拒绝
            if (cap == null || cap.getCurrentMana() + 1.0E-6D < amount) {
                return false;
            }
            cap.removeMana(amount);
            return true;
        }

        @Override
        public void restoreMana(ServerPlayer player, double amount) {
            if (amount <= 0.0D) {
                return;
            }
            IManaCap cap = mana(player);
            if (cap != null) {
                cap.addMana(amount);
            }
        }
    }

    /**
     * 副手法术书触发器：读 {@code SpellBook} 的 {@code ISpellCaster}，按槽位施放法术。
     *
     * <p>「正常耗蓝」由 {@code SpellResolver#onCastOnEntity} 自己完成：
     * 它内部先 {@code canCast}（含魔力检查）→ {@code postEvent} → 施法方式结算 → 成功则
     * {@code expendMana}。我们只提供上下文与目标，不自己扣蓝——自己扣会和引擎的
     * {@code getResolveCost}（含增幅折扣）算出的数值不一致。</p>
     *
     * <p>防递归：整个施放过程包在 {@link MagicianHandler#enterSpellbladeCast(UUID)} 里，
     * 法术造成的伤害回到 {@code LivingHurtEvent} 时会被 {@code MagicianHandler} 直接跳过。</p>
     */
    private static final class SpellbladeTrigger implements MagicianHandler.SpellbladeTriggerHook {

        @Override
        public boolean triggerFromOffhand(ServerPlayer player, LivingEntity target, boolean bothGlyphs) {
            if (player == null || target == null || !target.isAlive()) {
                return false;
            }
            ItemStack bookStack = player.getOffhandItem();
            if (bookStack.isEmpty() || !(bookStack.getItem() instanceof ICasterTool casterTool)) {
                return false;
            }
            // ⚠ 不要直接引用 SpellBook 具体类：它的类层级里带 GeoItem（geckolib），
            //   而 geckolib 不在本工程的 compileOnly classpath 上。ICasterTool 是 Ars 的接口，
            //   默认实现只 new SpellCaster(stack)，不牵涉任何渲染/动画类型。
            ISpellCaster caster = casterTool.getSpellCaster(bookStack);
            if (caster == null) {
                return false;
            }
            UUID id = player.getUUID();
            if (!MagicianHandler.enterSpellbladeCast(id)) {
                return false;
            }
            try {
                Set<Integer> slots = new LinkedHashSet<>();
                slots.add(caster.getCurrentSlot());
                if (bothGlyphs) {
                    // 「依次触发双魔纹」：固定第 1、2 槽；若当前槽就是其中之一，去重后只放一次
                    slots.add(0);
                    slots.add(1);
                }
                boolean casted = false;
                for (Integer slot : slots) {
                    if (slot == null || slot < 0 || slot >= caster.getMaxSlots()) {
                        continue;
                    }
                    casted |= castSlot(player, target, bookStack, caster, slot);
                }
                return casted;
            } finally {
                MagicianHandler.exitSpellbladeCast(id);
            }
        }

        /** 施放单个槽位；空法术 / 蓝不够 / 被事件取消时返回 {@code false}。 */
        private static boolean castSlot(ServerPlayer player, LivingEntity target, ItemStack bookStack,
                                        ISpellCaster caster, int slot) {
            Spell spell = caster.getSpell(slot);
            if (spell == null || spell.isEmpty()) {
                return false;
            }
            SpellContext context = SpellContext.fromEntity(spell, player, bookStack);
            SpellResolver resolver = new SpellResolver(context);
            if (!resolver.canCast(player)) {
                return false;
            }
            return resolver.onCastOnEntity(bookStack, target, InteractionHand.OFF_HAND);
        }
    }
}
