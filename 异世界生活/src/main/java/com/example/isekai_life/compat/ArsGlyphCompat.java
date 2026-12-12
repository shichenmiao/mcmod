package com.example.isekai_life.compat;

import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.glyph.GlyphHandler;
import com.example.isekai_life.glyph.GlyphRules;
import com.example.isekai_life.glyph.IsekaiGlyph;
import com.example.isekai_life.skill.SkillTreeData;
import com.hollingsworth.arsnouveau.api.registry.GlyphRegistry;
import com.hollingsworth.arsnouveau.api.spell.AbstractAugment;
import com.hollingsworth.arsnouveau.api.spell.AbstractCastMethod;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.SpellSchool;
import com.hollingsworth.arsnouveau.api.spell.SpellSchools;
import com.hollingsworth.arsnouveau.common.items.Glyph;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.common.spell.method.MethodUnderfoot;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 把本模组自有的魔符注册进「新生魔艺」的魔符体系。
 *
 * <h2>为什么走 {@code GlyphRegistry.registerSpell} 而不是自己发一个物品</h2>
 * 新生魔艺所有原生魔符都是 {@code AbstractSpellPart} 的子类实例（效果 / 施法方式 / 增强），注册入口只有
 * {@code GlyphRegistry.registerSpell(AbstractSpellPart)}（反编译确认）。走这个入口之后：
 * <ul>
 *   <li>它出现在法术书的魔符列表里，能被拖进法术、能被 {@code SpellResolver} 解析；</li>
 *   <li>本地化键由 {@code AbstractSpellPart#getLocalizationKey()} 用<b>注册名</b>拼出来
 *       （{@code <namespace>.glyph_name.<path>}），所以我们只要让
 *       {@link IsekaiGlyph#nameKey()} 与注册名对应即可，与原生魔符一致；</li>
 *   <li>魔力消耗、配置项、学派统计都由父类接管（{@code buildConfig}/{@code COST}），
 *       不需要我们另外维护一份。</li>
 * </ul>
 *
 * <h2>为什么这个类必须「存在才加载」</h2>
 * 它 import 了新生魔艺的类型。没装那个模组时，只要这个类被 JVM 加载就会
 * {@code NoClassDefFoundError}——所以 {@code IsekaiLife} 先判 {@code ModList.isLoaded("ars_nouveau")}
 * 再调 {@link #register}，与 {@code ArsNouveauListener}、{@code PerfectBlockListener} 是同一套写法。
 *
 * <h2>注册时机必须在 mod 构造阶段</h2>
 * {@code registerSpell} 内部会
 * {@code ModLoadingContext.get().getActiveContainer().addConfig(new ANModConfig(...))}，
 * 只在 mod 构造阶段有「当前容器」；挪到 {@code FMLCommonSetupEvent} 会 NPE。
 * 另外 {@code mods.toml} 里给 {@code ars_nouveau} 声明了 {@code ordering="AFTER"}（非强制依赖），
 * 保证它的 {@code SpellSchools} 静态字段在我们构造魔符之前已经初始化。
 *
 * <h2>两件套：法术部件 + Glyph 物品</h2>
 * 新生魔艺里「一个魔符」是两件东西：{@code AbstractSpellPart} 实例（决定行为）与同名
 * {@code Glyph} 物品（可携带、可塞槽、法术书列表里画的那个图标）。只注册前者能结算，
 * 但法术书读 {@code part.getGlyph()} 时会拿到 {@code null}，所以这里两件一起注册。
 *
 * <h2>本轮不做的事（有意为之）</h2>
 * 不把魔符物品塞进创造模式页签：那需要在 {@code ModCreativeTabs} 里静态引用本类，
 * 而那个类是静态初始化、没装新生魔艺时会被求值 → {@code NoClassDefFoundError}。
 * 验收期用 {@code /give isekai_life:glyph_locate} 就能拿到（物品名走
 * {@code ars_nouveau.glyph_of} + 我们的名称键，显示为「定位之魔符」）。
 */
public final class ArsGlyphCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/ars-glyph");

    /**
     * 魔符物品的延迟注册表。
     *
     * <p><b>为什么放在这个类里而不是 {@code ModItems}</b>：{@code ModItems} 是静态初始化的，
     * 它的字段一旦声明就必然会在「没装新生魔艺」的整合包里被求值；而 {@code new Glyph(...)}
     * 需要那个模组的类型。放在这里之后，注册动作只跟随 {@link #register} 一起发生，
     * 不装模组时整段代码不会被加载。</p>
     */
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, IsekaiGlyph.NAMESPACE);

    /** 已经注册过的魔符部件（物品的 supplier 在 registry 阶段才执行，需要拿到同一个实例）。 */
    private static AbstractSpellPart locatePart;

    /** 只注册一次：构造阶段只会调一次，但重载资源 / 调试重入时不该往注册表里塞第二份。 */
    private static boolean registered;

    private ArsGlyphCompat() {
    }

    /**
     * 由 {@code IsekaiLife} 在确认模组存在后调用。
     *
     * @param modBus 模组事件总线（{@code FMLJavaModLoadingContext.get().getModEventBus()}）
     */
    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;

        // 目前只有一个魔符；加第二个时在这里追加一行（或在枚举上做工厂，但显式列举更好读）
        // ⚠ 不能用 registerSpell 的返回值：它返回的是 spellpartMap.put(...) 的旧值，
        // 首次注册必然是 null（ConcurrentHashMap.put 语义），拿返回值会直接 NPE。
        locatePart = new LocateGlyph();
        GlyphRegistry.registerSpell(locatePart);
        // ⚠ 日志里读 IsekaiGlyph.manaCost() 而不是 locatePart.getCastingCost()：
        // 后者内部是 COST.get()，而 SERVER config 在 mod 构造阶段还没加载，
        // 一调就抛 IllegalStateException("Cannot get config value before config is loaded")。
        LOGGER.info("[{}] 已注册魔符 {}（{} 魔力）", IsekaiGlyph.NAMESPACE,
                locatePart.getRegistryName(), IsekaiGlyph.LOCATE.manaCost());

        // 「魔符」在新生魔艺里是「法术部件 + 同名的 Glyph 物品」两件套：
        // 法术书里能选中它靠的是部件，玩家手上能拿到、能塞进槽位靠的是这个物品。
        // 只注册部件是可以结算的，但法术书绘制魔符列表时会去读 part.getGlyph()，
        // 缺物品就是空指针 / 空图标——所以两件套一起给。
        ITEMS.register(modBus);
        // ⚠ 不要把这里的 RegistryObject 存下来，更不要把它塞进 GlyphRegistry.getGlyphItemMap()。
        //   mods.toml 对 ars_nouveau 只声明了 ordering="AFTER"，Ars 自己的
        //   ItemsRegistry.onItemRegistry 在 RegisterEvent 阶段就会遍历 GlyphRegistry.getGlyphItemMap()
        //   并对每一项调用 Supplier<Glyph>::get()——那时本模组的 DeferredRegister 还没被处理，
        //   于是当场抛 NullPointerException: Registry Object not present: isekai_life:glyph_locate
        //   （而且会把物品注册两次）。物品只由下面这条 DeferredRegister 注册一次即可。
        ITEMS.register(IsekaiGlyph.LOCATE.registryPath(), () -> {
            Glyph item = new Glyph(locatePart);
            // 反编译确认：Glyph 的构造器只赋值 this.spellPart，**不**回填 spellPart.glyphItem
            // （官方是在 ItemsRegistry 里另外挂的），而这里没有那个入口，所以在创建时补上。
            locatePart.glyphItem = item;
            return item;
        });
        LOGGER.info("[{}] 已注册魔符物品 {}:{}", IsekaiGlyph.NAMESPACE,
                IsekaiGlyph.NAMESPACE, IsekaiGlyph.LOCATE.registryPath());

        // 把「学了天赋 → 法术书解锁」这段同步逻辑交给兼容层，GlyphHandler 自身保持零 Ars 依赖。
        // 写在这里而不是别处：此时 locatePart 与物品都已就位，钩子一旦被调用就能拿到回调所需的对象。
        GlyphHandler.installArsSyncHook(ArsGlyphCompat::syncUnlockedGlyphs);
        LOGGER.info("[{}] 已挂接法术书解锁同步钩子", IsekaiGlyph.NAMESPACE);
    }

    /**
     * 让法术书的「已解锁魔符」与「职业 + 天赋」保持一致（钩子实现体，由 {@code GlyphHandler} 回调）。
     *
     * <h2>为什么要自己同步，而不是等玩家用物品解锁</h2>
     * 原生流程是玩家拿着 Glyph 物品右键「一学就会」。本模组的定位魔符由技能树
     * {@code magician_glyph_locate} 解锁，没有那道右键，所以必须由这里替玩家完成
     * {@code unlockGlyph}，并按新生魔艺自己的通道 {@code syncPlayerCap} 同步给客户端——
     * 否则服务端的 {@code IPlayerCap} 改了，客户端那份还是旧的，法术书照旧不画。
     *
     * <h2>为什么判定复用 {@link GlyphRules#canCast}</h2>
     * 施放准入（部件 {@code onResolve}）与法术书显示必须用同一个判据，否则会出现
     * 「书里有、放出去被拦」或反过来「能放但书里找不到」。{@code canCast} 是纯函数，
     * 两边共享零成本。注意这里把失败原因吞掉、不弹提示：登录/重生时弹「职业不对」很吵。
     */
    public static void syncUnlockedGlyphs(ServerPlayer player) {
        if (locatePart == null || player == null || player.level().isClientSide) {
            return;
        }
        boolean shouldHave = GlyphRules.canCast(PlayerData.getOath(player),
                SkillTreeData.learned(player), IsekaiGlyph.LOCATE) == GlyphRules.Failure.NONE;
        // ⚠ 必须走 CapabilityRegistry 拿 cap：玩家实体上的 cap 实例才是引擎真正读的那份，
        //   自己 new 一个再改等于没改。
        CapabilityRegistry.getPlayerDataCap(player).ifPresent(cap -> {
            if (shouldHave && !cap.knowsGlyph(locatePart)) {
                cap.unlockGlyph(locatePart);
                CapabilityRegistry.EventHandler.syncPlayerCap(player);
                LOGGER.info("[{}] 解锁魔符 {} → player={}", IsekaiGlyph.NAMESPACE,
                        locatePart.getRegistryName(), player.getGameProfile().getName());
            } else if (!shouldHave && cap.knowsGlyph(locatePart)) {
                // 洗点 / 换血誓：要把解锁状态收回去，否则法术书里留着一个点了也不生效的格子。
                // 用「拷一份 → 删 → 写回」而不是直接改 cap 内部集合：getKnownGlyphs() 返回的
                // 集合不保证可写，就地 remove 在部分实现上是 UnsupportedOperationException。
                List<AbstractSpellPart> remaining = new ArrayList<>(cap.getKnownGlyphs());
                remaining.remove(locatePart);
                cap.setKnownGlyphs(remaining);
                CapabilityRegistry.EventHandler.syncPlayerCap(player);
                LOGGER.info("[{}] 撤销魔符 {} 的解锁 → player={}", IsekaiGlyph.NAMESPACE,
                        locatePart.getRegistryName(), player.getGameProfile().getName());
            }
        });
    }

    /**
     * 定位魔符的本体：一个<b>增强</b>（{@link AbstractAugment}），不是效果。
     *
     * <h2>为什么要从效果改成增强</h2>
     * 0.8.0 的它是 {@code AbstractEffect}：链跑到它那一格时把 {@code resolver.hitResult} 换掉。
     * 这只能表达「从这一格之后都打到脚下」，并且必须在链里排在施法方式后面——
     * 玩家想「跟弹射物一起定位」时根本表达不出来：弹射物落地前效果还没开始结算，
     * 那一刻没有人知道命中点在哪。
     *
     * <p>增强正好处在「施法方式确定目标」和「效果消费目标」之间，天生能读到施法方式刚算出来的
     * 命中点，也天生能改写它。所以四种联动（足下 / 自身 / 弹射物 / 接触）都成立。</p>
     *
     * <h2>它自身不结算，「什么时候生效」交给原生延时魔符</h2>
     * 增幅由 {@code SpellResolveEvent.Pre} 统一处理（见 {@code ArsNouveauListener#onSpellResolve}）。
     * 需要「过几秒才炸」时仍然在它后面接延时魔符：延时魔符把命中结果锁进 {@code DelayedSpellEvent}，
     * 到点 {@code resume} 再打——我们不再自己做计时器、存档或过期。
     *
     * <h2>它改的是 {@code resolver.hitResult}</h2>
     * 法术链里只有一个目标寄存器：{@code SpellResolver.hitResult}（public 字段），
     * {@code SpellContext} 里没有目标字段。反编译确认 {@code resolveAllEffects} 的循环
     * <b>每一轮都重新读这个字段</b>，所以改字段 = 改整条链后续所有部件的目标；
     * 而事件上的 {@code rayTraceResult} 只是构造事件时的快照，光改它不会回写——
     * 两处都要写（见监听器）。
     */
    public static final class LocateGlyph extends AbstractAugment {

        public LocateGlyph() {
            // 注册名就是本地化键里那段 path，两者必须一致（见 IsekaiGlyph#nameKey 的注释）
            super(new ResourceLocation(IsekaiGlyph.NAMESPACE, IsekaiGlyph.LOCATE.registryPath()),
                    IsekaiGlyph.LOCATE.registryPath());
        }

        @Override
        protected int getDefaultManaCost() {
            return IsekaiGlyph.LOCATE.manaCost();
        }

        /**
         * 不接受任何增强。
         *
         * <p>它自己是增强，没有可放大的数值参数——它改的是「目标在哪」，不是「打多少」。</p>
         *
         * <p>⚠ 可见性必须是 {@code public}：{@code AbstractAugment} 把这个方法从
         * {@code protected} 放宽成了 {@code public}（反编译确认），Java 不允许覆写时收窄可见性，
         * 写成 {@code protected} 直接编译不过。</p>
         *
         * <p>⚠ 父类构造器会调用本方法（{@code compatibleAugments = getCompatibleAugments()}），
         * 所以这里只能返回常量，不能读实例字段。</p>
         */
        @Override
        public Set<AbstractAugment> getCompatibleAugments() {
            return Set.of();
        }

        /**
         * 学派：操控（{@code MANIPULATION}）。
         *
         * <p>「重定向一个位置」在原版魔符里归操控学派（交换、放置方块同类），
         * 归进去之后学派统计与「操控学派 +伤害」这类天赋也能覆盖到它。</p>
         *
         * <p>⚠ 同样在父类构造期被调用，而 {@code SpellSchools} 的静态字段由新生魔艺自己初始化：
         * 万一加载顺序意外，返回空集而不是抛 NPE——学派只影响统计，功能不受影响。</p>
         */
        @Override
        protected Set<SpellSchool> getSchools() {
            SpellSchool manipulation = SpellSchools.MANIPULATION;
            return manipulation == null ? Set.of() : Set.of(manipulation);
        }
    }

    // ==================================================================
    // 与四种原生施法方式的联动
    // ==================================================================

    /**
     * 已注册的定位魔符（作为增强的那一份）；没装新生魔艺或尚未注册时为 {@code null}。
     *
     * <p>监听器要用它做身份比对（{@code augment == locateAugment()}）而不是比注册名：
     * 同一个法术里可能被塞进别的模组的同名增强，比实例最省事也最准。</p>
     */
    public static AbstractAugment locateAugment() {
        return locatePart instanceof AbstractAugment augment ? augment : null;
    }

    /**
     * 把定位魔符挂进四种原生施法方式的「可接受增强」集合。
     *
     * <h2>为什么这一步是必须的，而不是锦上添花</h2>
     * 新生魔艺有一个 {@code AugmentCompatibilityValidator}：它逐格检查
     * 「增强 {@code a} 是否在所在部件的 {@code compatibleAugments} 里」，不在就产出一条
     * {@code AugmentCompatibilitySpellValidationError}。反编译确认这个检查读的正是
     * {@code AbstractSpellPart#compatibleAugments} 这个 public 字段。
     * 也就是说：<b>不注入，玩家在法术书里根本拼不出「足下 + 定位」，拼出来也会被判非法。</b>
     *
     * <h2>为什么必须换集合再 add</h2>
     * 原生 method 的 {@code compatibleAugments} 来自 {@code AbstractSpellPart#setOf(...)}，
     * 而它的实现就是 {@code Set.of(...)}（反编译确认）——不可变集合，直接 {@code add}
     * 抛 {@code UnsupportedOperationException}。所以先 {@code new HashSet<>(...)} 整体替换，
     * 再往新集合里 add。已经包含时直接跳过，重复调用无副作用。
     *
     * <h2>调用时机</h2>
     * 由 {@code IsekaiLife#commonSetup} 的 {@code enqueueWork} 里调用（确认装了新生魔艺之后）。
     * 那时四个 method 的 {@code INSTANCE} 早已由它们自己的静态块创建，
     * 这里只读字段、只改集合，不触发注册。
     */
    public static void attachCompatibleMethods() {
        AbstractAugment augment = locateAugment();
        if (augment == null) {
            // 没装新生魔艺时本类不会被调用；走到这里说明注册还没完成，跳过即可
            LOGGER.warn("[{}] 定位增强尚未注册，跳过施法方式兼容注入", IsekaiGlyph.NAMESPACE);
            return;
        }
        attachTo(MethodUnderfoot.INSTANCE, augment);
        attachTo(MethodSelf.INSTANCE, augment);
        attachTo(MethodProjectile.INSTANCE, augment);
        attachTo(MethodTouch.INSTANCE, augment);
        LOGGER.info("[{}] 定位增强已挂进 足下 / 自身 / 弹射物 / 接触 四种施法方式",
                IsekaiGlyph.NAMESPACE);
    }

    /** 单个施法方式的注入：集合不可变就先换一份可写的，再 add。 */
    private static void attachTo(AbstractCastMethod method, AbstractAugment augment) {
        if (method == null || augment == null) {
            return;
        }
        if (method.compatibleAugments == null) {
            method.compatibleAugments = new HashSet<>();
        } else if (method.compatibleAugments.contains(augment)) {
            return;
        } else if (!isMutable(method.compatibleAugments)) {
            // ⚠ Set.of(...) 的 add 会抛 UnsupportedOperationException，必须整体换掉
            method.compatibleAugments = new HashSet<>(method.compatibleAugments);
        }
        method.compatibleAugments.add(augment);
    }

    /** 判断集合是否可写：{@code Set.of(...)} 与 {@code Collections.unmodifiableSet(...)} 都不可写。 */
    private static boolean isMutable(Set<?> set) {
        String type = set.getClass().getName();
        return !(type.startsWith("java.util.ImmutableCollections")
                || type.startsWith("java.util.Collections$Unmodifiable"));
    }
}
