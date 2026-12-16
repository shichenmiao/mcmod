package com.example.isekai_life.brewing;

import com.example.isekai_life.registry.ModItems;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 成装药水的容器形态：普通 / 喷溅 / 滞留 / 油膏 / 弹壳 / 秘药。
 *
 * <h2>为什么容器不是「效果」</h2>
 * 火药与龙息不改变药水里有什么效果，只改变<b>这瓶药怎么用</b>（喝、砸、留云雾）。
 * 所以它是兵种信息，必须存在 BlockEntity 里并在起锅时决定产物物品，
 * 而不是混进 {@code CustomPotionEffects}。
 *
 * <p>转换顺序按原版：普通 → (火药) 喷溅 → (龙息) 滞留。反过来（先龙息再火药）
 * 原版没有配方，但我们的锅允许，结果以「最后一次容器修饰」为准——玩家不会因为顺序
 * 被卡住，代价是可能白投一份材料。</p>
 */
public enum BrewedPotionType {

    /** 可以直接喝的药水。 */
    NORMAL("isekai.potion_type.normal"),

    /** 砸出去的喷溅药水。 */
    SPLASH("isekai.potion_type.splash"),

    /** 砸出去并留下药水云的滞留药水。 */
    LINGERING("isekai.potion_type.lingering"),

    /** 油膏罐：涂抹武器用的刃油形态。 */
    OIL("isekai.potion_type.oil"),

    /** 炼金弹壳：右键投掷的投弹形态。 */
    FLASK("isekai.potion_type.flask"),

    /** 秘药水晶瓶：饮用更快、堆叠 1 的秘药形态。 */
    ELIXIR("isekai.potion_type.elixir");

    private final String nameKey;

    BrewedPotionType(String nameKey) {
        this.nameKey = nameKey;
    }

    public String nameKey() {
        return this.nameKey;
    }

    /** 界面/提示用的形态名（「喷溅型」）。 */
    public net.minecraft.network.chat.Component displayNameComponent() {
        return net.minecraft.network.chat.Component.translatable(this.nameKey);
    }

    /**
     * 依次应用容器修饰剂后的形态；非容器修饰剂（发酵蛛眼）不改容器。
     *
     * <p>只升不降：滞留型再投火药仍是滞留型。原版酿造台里「滞留 + 火药」没有配方，
     * 而玩家投火药的理由是「想变成喷溅」，不会是「想把滞留退回去」——
     * 降级只会让人白丢一份材料。</p>
     */
    public BrewedPotionType with(BrewingRules.ModifierKind kind) {
        if (kind == BrewingRules.ModifierKind.SPLASH) {
            return this == LINGERING ? LINGERING : SPLASH;
        }
        if (kind == BrewingRules.ModifierKind.LINGERING) {
            return LINGERING;
        }
        return this;
    }

    /** 存档/网络包里的稳定序号；越界回落到普通药水。 */
    public static BrewedPotionType byOrdinal(int ordinal) {
        BrewedPotionType[] all = values();
        if (ordinal < 0 || ordinal >= all.length) {
            return NORMAL;
        }
        return all[ordinal];
    }

    /** 对应的物品（喷溅/滞留各有自己的类，才能正确表现「砸出去」的行为）。 */
    public Item item() {
        return switch (this) {
            case NORMAL -> ModItems.BREWED_POTION.get();
            case SPLASH -> ModItems.BREWED_SPLASH_POTION.get();
            case LINGERING -> ModItems.BREWED_LINGERING_POTION.get();
            case OIL -> ModItems.OIL_JAR.get();
            case FLASK -> ModItems.ALCHEMY_FLASK.get();
            case ELIXIR -> ModItems.ELIXIR_VIAL.get();
        };
    }

    /** 造一瓶成装药水（效果、颜色、炼药人档案三件套）。 */
    public ItemStack create(List<MobEffectInstance> effects, BrewerStamp stamp) {
        return ItemBrewedPotion.create(this, effects, stamp);
    }
}
