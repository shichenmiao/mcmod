package com.example.isekai_life.brewing;

import com.example.isekai_life.profession.AlchemistTalentRules;
import com.example.isekai_life.profession.ProfessionTalentData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 武器刃油挂载。
 *
 * <h2>数据格式</h2>
 * 刃油直接写在武器 ItemStack 的 NBT 里（{@code isekai:blade_oils} → ListTag），
 * 每个元素是一层刃油：{@code effect / amplifier / duration / charges / max_charges / beneficial}。
 * 这样普通武器与匠魂工具（同样是 ItemStack NBT）走同一套读写，不需要额外的 Capability。
 *
 * <h2>层数与次数</h2>
 * <ul>
 *   <li>默认最多 1 层；点出 {@code VENOM_TEMPER}（百炼毒淬）后最多 2 层不同效果；</li>
 *   <li>默认 20 次有效；点出 {@code BLADE_COATING} 后按
 *       {@link AlchemistTalentRules#oilChargesMultiplier} 提升 40% → 28 次；</li>
 *   <li>未点出 {@code BLADE_COATING} 时拒绝注入任何非正面（负面/转化）效果。</li>
 * </ul>
 */
public final class BladeOilHelper {

    /** 刃油列表在 ItemStack NBT 中的键。 */
    public static final String TAG_BLADE_OILS = "isekai:blade_oils";

    /** 基础有效次数。 */
    public static final int BASE_CHARGES = 20;

    private BladeOilHelper() {
    }

    // ------------------------------------------------------------------
    // 公开入口
    // ------------------------------------------------------------------

    /**
     * 把油膏罐里的效果涂到武器上。
     *
     * <p>同一效果再次涂抹只刷新该层（等级/时长/次数），不同效果各占一层；
     * 超过层数上限、或未点出 {@code BLADE_COATING} 却想注入负面效果时直接拒绝整次涂抹。</p>
     */
    public static boolean applyOilToMainHand(Player player,ItemStack oil) {
        return ItemOilJar.applyOilToWeapon(player,oil,player.getMainHandItem());
    }

    public static boolean applyOil(Player player, ItemStack weapon, List<MobEffectInstance> effects) {
        if (player == null || weapon == null || weapon.isEmpty() || effects == null || effects.isEmpty()) {
            return false;
        }
        if (!isWeapon(weapon)) {
            player.displayClientMessage(Component.translatable("isekai.message.blade_oil.not_weapon"), true);
            return false;
        }
        Set<String> talents = ProfessionTalentData.learned(player);
        boolean allowNegative = AlchemistTalentRules.allowNegativeOil(talents);

        List<MobEffectInstance> usable = new ArrayList<>();
        for (MobEffectInstance instance : effects) {
            if (instance == null || instance.getEffect() == null) {
                continue;
            }
            if (effectId(instance.getEffect()) == null) {
                continue;
            }
            if (!instance.getEffect().isBeneficial() && !allowNegative) {
                player.displayClientMessage(
                        Component.translatable("isekai.message.blade_oil.need_blade_coating"), true);
                return false;
            }
            usable.add(instance);
        }
        if (usable.isEmpty()) {
            return false;
        }

        int maxLayers = Math.max(1, AlchemistTalentRules.maxOilLayers(talents));
        int charges = Math.max(1, (int) Math.round(
                BASE_CHARGES * AlchemistTalentRules.oilChargesMultiplier(talents)));
        ListTag layers = readLayers(weapon);

        // 预检层数：同一批里重复的同一效果只算一层，避免写进去一半才发现超限
        Set<String> planned = new LinkedHashSet<>();
        for (int i = 0; i < layers.size(); i++) {
            planned.add(layers.getCompound(i).getString("effect"));
        }
        int newLayers = 0;
        for (MobEffectInstance instance : usable) {
            if (planned.add(effectId(instance.getEffect()))) {
                newLayers++;
            }
        }
        if (layers.size() + newLayers > maxLayers) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.blade_oil.layer_full", maxLayers), true);
            return false;
        }

        for (MobEffectInstance instance : usable) {
            String id = effectId(instance.getEffect());
            CompoundTag existing = findLayer(layers, id);
            if (existing != null) {
                existing.putInt("amplifier", Math.max(0, instance.getAmplifier()));
                existing.putInt("duration", Math.max(1, instance.getDuration()));
                existing.putInt("charges", charges);
                existing.putInt("max_charges", charges);
                existing.putBoolean("beneficial", instance.getEffect().isBeneficial());
            } else {
                layers.add(makeLayer(instance, charges));
            }
        }
        weapon.getOrCreateTag().put(TAG_BLADE_OILS, layers);
        player.displayClientMessage(
                Component.translatable("isekai.message.blade_oil.applied", layers.size(), charges), true);
        return true;
    }

    /**
     * 武器命中时触发全部刃油层。
     *
     * <p>正面效果作用于攻击者自身，负面效果作用于目标；每层每次命中扣 1 次，
     * 归零的层被移除并提示耗尽。点出 {@code VENOM_TEMPER} 且本次是完美格挡/重击时，
     * 本次施加的时长翻倍、等级翻倍（{@code amplifier = (amplifier + 1) * 2 - 1}）。</p>
     */
    public static void onWeaponHit(Player attacker, LivingEntity target, ItemStack weapon, boolean isParryOrCrit) {
        if (attacker == null || target == null || weapon == null || weapon.isEmpty()) {
            return;
        }
        ListTag layers = readLayers(weapon);
        if (layers.isEmpty()) {
            return;
        }
        Set<String> talents = ProfessionTalentData.learned(attacker);
        boolean doubled = isParryOrCrit && AlchemistTalentRules.doubleOilOnParryOrCrit(talents);

        ListTag kept = new ListTag();
        List<String> depleted = new ArrayList<>();
        for (int i = 0; i < layers.size(); i++) {
            CompoundTag layer = layers.getCompound(i);
            MobEffect effect = resolveEffect(layer.getString("effect"));
            if (effect == null) {
                // 注册表里已不存在的效果（删模组/改名）直接丢弃，避免空转
                continue;
            }
            int amplifier = Math.max(0, layer.getInt("amplifier"));
            int duration = Math.max(1, layer.getInt("duration"));
            boolean beneficial = layer.contains("beneficial", Tag.TAG_BYTE)
                    && layer.getBoolean("beneficial");
            if (!layer.contains("beneficial", Tag.TAG_BYTE)) {
                beneficial = effect.isBeneficial();
            }

            int effectiveDuration = doubled ? duration * 2 : duration;
            int effectiveAmplifier = doubled ? amplifier * 2 + 1 : amplifier;
            MobEffectInstance applied = new MobEffectInstance(
                    effect, Math.max(1, effectiveDuration), Math.max(0, effectiveAmplifier), false, true);
            if (beneficial) {
                attacker.addEffect(applied);
            } else {
                target.addEffect(applied);
            }

            int charges = layer.getInt("charges") - 1;
            if (charges <= 0) {
                depleted.add(effect.getDisplayName().getString());
            } else {
                layer.putInt("charges", charges);
                kept.add(layer);
            }
        }

        if (kept.isEmpty()) {
            if (weapon.getTag() != null) {
                weapon.getTag().remove(TAG_BLADE_OILS);
            }
        } else {
            weapon.getOrCreateTag().put(TAG_BLADE_OILS, kept);
        }
        if (!depleted.isEmpty()) {
            attacker.displayClientMessage(
                    Component.translatable("isekai.message.blade_oil.depleted", String.join(", ", depleted)),
                    true);
        }
    }

    /** 武器 Tooltip：逐层显示效果名、等级与剩余/最大次数。 */
    public static void appendTooltip(ItemStack weapon, List<Component> tooltip) {
        if (weapon == null || weapon.isEmpty() || tooltip == null) {
            return;
        }
        ListTag layers = readLayers(weapon);
        if (layers.isEmpty()) {
            return;
        }
        tooltip.add(Component.literal("刃油").withStyle(ChatFormatting.GOLD));
        for (int i = 0; i < layers.size(); i++) {
            CompoundTag layer = layers.getCompound(i);
            MobEffect effect = resolveEffect(layer.getString("effect"));
            if (effect == null) {
                continue;
            }
            int level = Math.max(0, layer.getInt("amplifier")) + 1;
            int charges = Math.max(0, layer.getInt("charges"));
            int maxCharges = Math.max(charges, layer.getInt("max_charges"));
            Component line = effect.getDisplayName().copy()
                    .append(Component.literal(" " + level + " · " + charges + "/" + maxCharges))
                    .withStyle(ChatFormatting.GRAY);
            tooltip.add(line);
        }
    }

    /** 武器上是否还有刃油层（事件钩子的快速短路）。 */
    public static boolean hasOil(ItemStack weapon) {
        return weapon != null && !weapon.isEmpty() && !readLayers(weapon).isEmpty();
    }

    /** 是否是可涂抹刃油的武器：原版武器/工具、匠魂工具，或其他带主手攻击属性的物品。 */
    public static boolean isWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getItem() instanceof ItemOilJar) {
            return false;
        }
        if (stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem
                || stack.getItem() instanceof TridentItem || stack.getItem() instanceof BowItem
                || stack.getItem() instanceof CrossbowItem || stack.getItem() instanceof TieredItem) {
            return true;
        }
        if (isTinkersTool(stack)) {
            return true;
        }
        try {
            return stack.getAttributeModifiers(net.minecraft.world.entity.EquipmentSlot.MAINHAND)
                    .containsKey(Attributes.ATTACK_DAMAGE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // NBT 读写
    // ------------------------------------------------------------------

    private static ListTag readLayers(ItemStack stack) {
        if (stack == null || !stack.hasTag()) {
            return new ListTag();
        }
        CompoundTag tag = stack.getTag();
        return tag.getList(TAG_BLADE_OILS, Tag.TAG_COMPOUND);
    }

    @Nullable
    private static CompoundTag findLayer(ListTag layers, String effectId) {
        for (int i = 0; i < layers.size(); i++) {
            CompoundTag layer = layers.getCompound(i);
            if (effectId.equals(layer.getString("effect"))) {
                return layer;
            }
        }
        return null;
    }

    private static CompoundTag makeLayer(MobEffectInstance instance, int charges) {
        CompoundTag tag = new CompoundTag();
        tag.putString("effect", effectId(instance.getEffect()));
        tag.putInt("amplifier", Math.max(0, instance.getAmplifier()));
        tag.putInt("duration", Math.max(1, instance.getDuration()));
        tag.putInt("charges", charges);
        tag.putInt("max_charges", charges);
        tag.putBoolean("beneficial", instance.getEffect().isBeneficial());
        return tag;
    }

    @Nullable
    private static String effectId(MobEffect effect) {
        if (effect == null) {
            return null;
        }
        ResourceLocation key = BuiltInRegistries.MOB_EFFECT.getKey(effect);
        return key == null ? null : key.toString();
    }

    @Nullable
    private static MobEffect resolveEffect(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? null : BuiltInRegistries.MOB_EFFECT.get(key);
    }

    /** 匠魂工具判定走反射，避免把匠魂类型带进编译期常量池。 */
    private static boolean isTinkersTool(ItemStack stack) {
        if (!ModList.get().isLoaded("tconstruct")) {
            return false;
        }
        try {
            Class<?> modifiable = Class.forName("slimeknights.tconstruct.library.tools.item.IModifiable");
            return modifiable.isInstance(stack.getItem());
        } catch (Throwable ignored) {
            return false;
        }
    }
}
