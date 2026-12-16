package com.example.isekai_life.brewing;

import com.example.isekai_life.IsekaiLife;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 「酿造配方」→ 本系统四种投料角色的桥。
 *
 * <h2>为什么不手写一张 金胡萝卜=夜视 的表</h2>
 * 手写表有三个立刻会出问题的点：
 * <ol>
 *   <li><b>会和原版打架</b>：原版把「水 + 下界疣 → 粗制的药水」「粗制的药水 + 金胡萝卜 → 夜视」
 *       写死在 {@code PotionBrewing} 里，整合包里任何一个改炼药的模组都会改它；</li>
 *   <li><b>模组药水进不来</b>：新生魔艺、农夫乐事这类模组注册的酿造成分，手写表永远收不到；</li>
 *   <li><b>翻译要重写</b>：手写表还得自带一份中文名，而原版效果名本来就有 40 多种语言的翻译。</li>
 * </ol>
 *
 * <h2>为什么查 {@code BrewingRecipeRegistry} 而不是 {@code PotionBrewing}</h2>
 * <p>⚠ 这是第二个坑，而且比参数顺序那个更隐蔽：1.20.1 的 {@code PotionBrewing} 只装<b>原版</b>
 * 那张表；模组加配方走的是 Forge 的 {@code BrewingRecipeRegistry.addRecipe}（用自己的
 * {@code IBrewingRecipe} 实现）。两者互不相通——只查 {@code PotionBrewing.mix} 的话，
 * 整合包里所有模组的酿造材料在炼药锅里都「不能投入」，而酿造台里明明是好的。
 * 这个整合包就有三个模组这么干（EpicfightDd 五十多条、TConstruct、WeaponsOfMiracles）。</p>
 *
 * <p>Forge 的注册表里第一个配方是 {@code VanillaBrewingRecipe}，它内部就是转发
 * {@code PotionBrewing}，所以 {@code getOutput} 是原版的<b>超集</b>：一次查询同时覆盖
 * 「原版写了什么」和「模组加了什么」。</p>
 *
 * <h2>为什么不再用固定几个药水当探针</h2>
 * 上一版拿「粗制的药水 / 迅捷药水」当探针，规则是：水+材料→药力剂、粗制+材料→药效剂、
 * 迅捷+材料→增强剂。原版 17 种材料刚好都能被这三条命中，但模组不按这个套路出牌——
 * 例如「浓稠药水 + 金属板 → 崩解药水」的基底是<b>浓稠</b>，探「粗制」永远查不到。
 * 现在改成<b>遍历所有注册药水</b>：对每种药水问一次「这瓶加这个材料变成什么」，
 * 再从结果反推角色。物品先用 {@code isValidIngredient} 过滤，所以真正发出的查询
 * 只有「几十个材料 × 药水数」，一次几毫秒。</p>
 *
 * <h2>角色是怎么从「一对配方」反推出来的</h2>
 * <pre>
 *   物品换了、药水没变                → 容器修饰剂（火药→喷溅，龙息→滞留）
 *   同物品、药水变了、效果集合也变了   → 转化剂（发酵蜘蛛眼：夜视→隐身）
 *   水 + 材料 → 一瓶没有效果的药水     → 药力剂（原版只有下界疣）
 *   无效果药水 + 材料 → 有药水效果     → 药效剂（原版 11 种；模组靠这条进来）
 *   效果集合不变、等级或时长变了       → 增强剂（红石 / 萤石）
 * </pre>
 *
 * <p>优先级：容器 &gt; 转化 &gt; 药力 &gt; 药效 &gt; 增强。转化必须排在药效前面：
 * 发酵蜘蛛眼对「水」也有配方（水 + 蛛眼 → 虚弱），按药效判会变成「蛛眼 = 虚弱药水材料」，
 * 于是「夜视 + 蛛眼 → 隐身」这条主用法就没了。</p>
 *
 * <p>扫描失败（某个模组把注册表整个换掉）时有兜底：下界疣 / 红石 / 萤石粉 / 火药 / 龙息 /
 * 发酵蜘蛛眼按原版语义硬注册，保证炼药锅至少能按原版配方工作。</p>
 */
public final class BrewingCatalog {

    /** 投料角色。 */
    public enum Kind {
        /** 不能投。 */
        NONE,
        /** 药力剂：撑容量。 */
        POWER,
        /** 药效剂：多一条效果。 */
        EFFECT,
        /** 增强剂：延长或强化已有效果。 */
        ENHANCE,
        /** 修饰剂：换容器（火药/龙息）或转化效果（发酵蜘蛛眼）。 */
        MODIFIER
    }

    private static final Map<Item, Potion> POWER = new LinkedHashMap<>();
    private static final Map<Item, Potion> EFFECT = new LinkedHashMap<>();
    private static final Map<Item, BrewingRules.EnhanceKind> ENHANCE = new LinkedHashMap<>();
    private static final Map<Item, BrewingRules.ModifierKind> MODIFIER = new LinkedHashMap<>();

    /** 三种药水容器都要当输入试一遍：龙息的配方只对喷溅药水成立。 */
    private static final List<Item> CONTAINERS = List.of(Items.POTION, Items.SPLASH_POTION,
            Items.LINGERING_POTION);

    private static volatile boolean built;

    private BrewingCatalog() {
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    public static Kind kindOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Kind.NONE;
        }
        return kindOf(stack.getItem());
    }

    public static Kind kindOf(Item item) {
        if (item == null) {
            return Kind.NONE;
        }
        ensureBuilt();
        if (POWER.containsKey(item)) {
            return Kind.POWER;
        }
        if (EFFECT.containsKey(item)) {
            return Kind.EFFECT;
        }
        if (ENHANCE.containsKey(item)) {
            return Kind.ENHANCE;
        }
        if (MODIFIER.containsKey(item)) {
            return Kind.MODIFIER;
        }
        return Kind.NONE;
    }

    /** 药效剂对应的「基准药水」（原版：粗制的药水 + 金胡萝卜 → 夜视）。 */
    public static Potion basePotion(Item item) {
        ensureBuilt();
        return EFFECT.get(item);
    }

    public static BrewingRules.EnhanceKind enhanceKind(Item item) {
        ensureBuilt();
        return ENHANCE.get(item);
    }

    /** 修饰剂语义；不是修饰剂返回 {@code null}。 */
    public static BrewingRules.ModifierKind modifierKind(Item item) {
        ensureBuilt();
        return MODIFIER.get(item);
    }

    /** 已识别到的修饰剂数量（调试命令用）。 */
    public static int modifierCount() {
        ensureBuilt();
        return MODIFIER.size();
    }

    /**
     * 这瓶药水加这个材料会变成什么。<b>没有配方时返回 {@code null}</b>。
     *
     * <p>供 {@code BrewingService} 判断「这剂增强剂对这条效果线到底有没有配方」：
     * 原版里 红石 只对 12 种药水有延长配方，萤石 只对 7 种有强化配方，
     * 抗火/缓降/水肺 这类「没有强化版」的药水加萤石是<b>不反应</b>的。</p>
     */
    public static Potion mixPotion(Potion base, Item ingredient) {
        if (base == null || ingredient == null) {
            return null;
        }
        ItemStack probe = PotionUtils.setPotion(new ItemStack(Items.POTION), base);
        Potion result = PotionUtils.getPotion(mix(new ItemStack(ingredient), probe));
        return result == base ? null : result;
    }

    /** 已识别到的药效剂数量（调试命令用）。 */
    public static int effectCount() {
        ensureBuilt();
        return EFFECT.size();
    }

    /** 已识别到的增强剂数量（调试命令用）。 */
    public static int enhanceCount() {
        ensureBuilt();
        return ENHANCE.size();
    }

    // ------------------------------------------------------------------
    // 构建
    // ------------------------------------------------------------------

    /**
     * 扫描注册表。幂等；并发调用最多重复扫一次，不会读到半张表（{@code built} 是最后才置位的）。
     */
    public static void ensureBuilt() {
        if (built) {
            return;
        }
        synchronized (BrewingCatalog.class) {
            if (built) {
                return;
            }
            List<String> unrecognised = new ArrayList<>();
            long startedAt = System.nanoTime();
            try {
                scan(unrecognised);
            } catch (RuntimeException e) {
                // 扫描失败不能让炼药锅整个不可用：清空重来，走兜底材料表
                POWER.clear();
                EFFECT.clear();
                ENHANCE.clear();
                MODIFIER.clear();
                unrecognised.clear();
                IsekaiLife.LOGGER.warn("[isekai_life] 酿造配方扫描失败，改用兜底材料表", e);
            }
            if (POWER.isEmpty()) {
                POWER.put(Items.NETHER_WART, Potions.AWKWARD);
            }
            if (ENHANCE.isEmpty()) {
                ENHANCE.put(Items.REDSTONE, BrewingRules.EnhanceKind.EXTEND);
                ENHANCE.put(Items.GLOWSTONE_DUST, BrewingRules.EnhanceKind.AMPLIFY);
            }
            if (MODIFIER.isEmpty()) {
                MODIFIER.put(Items.GUNPOWDER, BrewingRules.ModifierKind.SPLASH);
                MODIFIER.put(Items.DRAGON_BREATH, BrewingRules.ModifierKind.LINGERING);
                MODIFIER.put(Items.FERMENTED_SPIDER_EYE, BrewingRules.ModifierKind.CORRUPT);
            }
            // Container variants are determined only when drawing a serving.
            MODIFIER.entrySet().removeIf(e->e.getValue()!=BrewingRules.ModifierKind.CORRUPT);
            built = true;
            IsekaiLife.LOGGER.info("[isekai_life] 炼药投料表已建立：药力 {} / 药效 {} / 增强 {} / 修饰 {}（{} ms）",
                    POWER.size(), EFFECT.size(), ENHANCE.size(), MODIFIER.size(),
                    (System.nanoTime() - startedAt) / 1_000_000L);
            // 整合包里「酿造台认、炼药锅不认」的材料会列在这里：不是崩溃，是「这类配方换的是
            // 别的物品（例如某模组自己的瓶子），炼药锅产不出来」，属于预期内。
            if (!unrecognised.isEmpty()) {
                IsekaiLife.LOGGER.info("[isekai_life] 有 {} 种酿造材料不能在炼药锅里投放：{}",
                        unrecognised.size(), String.join(", ", unrecognised.subList(0,
                                Math.min(8, unrecognised.size()))));
            }
        }
    }

    private static void scan(List<String> unrecognised) {
        List<Potion> potions = probePotions();

        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            ItemStack ingredient = new ItemStack(item);
            if (ingredient.isEmpty() || !BrewingRecipeRegistry.isValidIngredient(ingredient)) {
                continue;
            }

            Potion powerBase = null;
            Potion effectBase = null;
            BrewingRules.EnhanceKind enhance = null;
            boolean splash = false;
            boolean lingering = false;
            boolean corrupt = false;

            for (Item container : CONTAINERS) {
                for (Potion potion : potions) {
                    ItemStack input = PotionUtils.setPotion(new ItemStack(container), potion);
                    ItemStack output = mix(ingredient, input);

                    // 没配方：mix 原样返回输入
                    if (output.getItem() == container && PotionUtils.getPotion(output) == potion) {
                        continue;
                    }
                    Potion outputPotion = PotionUtils.getPotion(output);

                    // 1) 换了物品：容器修饰剂（火药 → 喷溅、龙息 → 滞留）。
                    //    换成非药水物品的（某模组自己的瓶子）不是我们能复现的产物，忽略。
                    if (output.getItem() != container) {
                        if (outputPotion == potion) {
                            if (output.getItem() == Items.SPLASH_POTION) {
                                splash = true;
                            } else if (output.getItem() == Items.LINGERING_POTION) {
                                lingering = true;
                            }
                        }
                        continue;
                    }
                    if (outputPotion == potion) {
                        continue;
                    }

                    List<MobEffectInstance> before = PotionUtils.getMobEffects(input);
                    List<MobEffectInstance> after = PotionUtils.getMobEffects(output);

                    // 2) 输入没有效果 → 这是「起手式」：药力剂（水→粗制）或药效剂（粗制→夜视）。
                    //    ⚠ 不能只看「输入是水」：模组常用浓稠/自定义药水当基底。
                    if (before.isEmpty()) {
                        if (!after.isEmpty()) {
                            if (effectBase == null) {
                                effectBase = outputPotion;
                            }
                        } else if (container == Items.POTION && potion == Potions.WATER
                                && outputPotion != Potions.MUNDANE && outputPotion != Potions.THICK) {
                            // 水 + 材料 → 一瓶没效果的药水：浑浊/浓稠是废药水，不算药力剂
                            powerBase = outputPotion;
                        }
                        continue;
                    }
                    if (after.isEmpty()) {
                        continue;
                    }

                    // 3) 效果集合变了：转化剂（发酵蜘蛛眼）
                    if (!sameEffects(before, after)) {
                        corrupt = true;
                        continue;
                    }

                    // 4) 效果集合不变、等级或时长变了：增强剂
                    if (enhance == null) {
                        enhance = BrewingRules.classifyEnhance(firstAmplifier(before), firstDuration(before),
                                firstAmplifier(after), firstDuration(after));
                    }
                }
            }

            if (splash) {
                MODIFIER.put(item, BrewingRules.ModifierKind.SPLASH);
            } else if (lingering) {
                MODIFIER.put(item, BrewingRules.ModifierKind.LINGERING);
            } else if (corrupt) {
                MODIFIER.put(item, BrewingRules.ModifierKind.CORRUPT);
            } else if (powerBase != null) {
                POWER.put(item, powerBase);
            } else if (effectBase != null) {
                EFFECT.put(item, effectBase);
            } else if (enhance != null) {
                ENHANCE.put(item, enhance);
            } else {
                unrecognised.add(String.valueOf(BuiltInRegistries.ITEM.getKey(item)));
            }
        }
    }

    /**
     * 包一层酿造查询，把参数顺序固定成「材料在前、药水在后」。
     *
     * <p>⚠ 1.20.1 的 {@code PotionBrewing.mix(ingredient, potionStack)} 是<b>材料在前</b>，
     * 而同类里的 {@code hasMix(potion, ingredient)} 又是药水在前；{@code BrewingRecipeRegistry}
     * 的 {@code getOutput(input, ingredient)} 则是<b>药水在前</b>。三处三种顺序，
     * 照着某一个的习惯写另外两个不会报错、只会永远「没有配方」。</p>
     *
     * <p>没配方时返回<b>输入的那瓶药水本身</b>（而不是空栈）：调用方全靠
     * 「药水变没变」判断有没有配方，返回空栈会让所有判定集体失效。</p>
     */
    private static ItemStack mix(ItemStack ingredient, ItemStack potionStack) {
        ItemStack output = BrewingRecipeRegistry.getOutput(potionStack.copy(), ingredient.copy());
        return output.isEmpty() ? potionStack : output;
    }

    /**
     * 所有注册药水，按「最可能命中的先问」排序。
     *
     * <p>顺序只影响「一个材料对多种药水都有配方时取哪一条」，不影响完整性；
     * 把粗制/水/浓稠放前面，是为了让原版材料在前几个查询里就定下角色。</p>
     */
    private static List<Potion> probePotions() {
        List<Potion> potions = new ArrayList<>();
        for (Potion potion : BuiltInRegistries.POTION) {
            if (potion != Potions.EMPTY) {
                potions.add(potion);
            }
        }
        potions.sort(Comparator.comparingInt(BrewingCatalog::probeRank)
                .thenComparing(potion -> String.valueOf(BuiltInRegistries.POTION.getKey(potion))));
        return potions;
    }

    private static int probeRank(Potion potion) {
        if (potion == Potions.AWKWARD) {
            return 0;
        }
        if (potion == Potions.WATER) {
            return 1;
        }
        if (potion == Potions.THICK) {
            return 2;
        }
        if (potion == Potions.SWIFTNESS) {
            return 3;
        }
        if (potion == Potions.NIGHT_VISION) {
            return 4;
        }
        return 5;
    }

    private static boolean sameEffects(List<MobEffectInstance> a, List<MobEffectInstance> b) {
        Set<MobEffect> left = new HashSet<>();
        for (MobEffectInstance instance : a) {
            left.add(instance.getEffect());
        }
        Set<MobEffect> right = new HashSet<>();
        for (MobEffectInstance instance : b) {
            right.add(instance.getEffect());
        }
        return left.equals(right);
    }

    private static int firstAmplifier(List<MobEffectInstance> list) {
        return list.get(0).getAmplifier();
    }

    private static int firstDuration(List<MobEffectInstance> list) {
        return list.get(0).getDuration();
    }

    /**
     * 调试用：把四种角色的物品数量打出来（{@code /isekai brewing catalog}）。
     * 只在命令里调，不进热路径。
     */
    public static Map<String, Integer> summary() {
        ensureBuilt();
        Map<String, Integer> result = new HashMap<>();
        result.put("power", POWER.size());
        result.put("effect", EFFECT.size());
        result.put("enhance", ENHANCE.size());
        result.put("modifier", MODIFIER.size());
        result.put("items", BuiltInRegistries.ITEM.size());
        return result;
    }
}
