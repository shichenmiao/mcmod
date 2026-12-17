package com.example.isekai_life.enchanting;

import com.example.isekai_life.item.ItemInscriptionTome;
import com.example.isekai_life.item.ItemRuneGem;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.ForgeRegistries;

public final class EnchantmentAffixProvider implements AffixProvider {
    public static final EnchantmentAffixProvider INSTANCE = new EnchantmentAffixProvider();
    public static final String PREFIX = "ench:";
    public static final String LEDGER = "RunicEnchLedger";

    private EnchantmentAffixProvider() {}
    @Override public String prefix() { return PREFIX; }
    @Override public boolean isExternalPool() { return true; }

    public Enchantment resolve(String affixId) {
        return affixId == null || !affixId.startsWith(PREFIX) ? null : resolveKey(affixId.substring(PREFIX.length()));
    }

    private static Enchantment resolveKey(String id) {
        var key = ResourceLocation.tryParse(id);
        return key == null ? null : ForgeRegistries.ENCHANTMENTS.getValue(key);
    }

    public Set<PartType> partsFor(Enchantment ench) {
        var category = ench.category;
        return category == EnchantmentCategory.WEAPON || category == EnchantmentCategory.TRIDENT
                || category == EnchantmentCategory.BOW || category == EnchantmentCategory.CROSSBOW
                || category == EnchantmentCategory.DIGGER ? Set.of(PartType.BLADE)
                : Set.of(PartType.BLADE, PartType.GUARD, PartType.GRIP);
    }

    @Override public AffixInstance at(String affixId, int level, double researchProgress) {
        var ench = resolve(affixId);
        if (ench == null || ench.isCurse() || ench.getMaxLevel() <= 0) return null;
        int max = ench.getMaxLevel();
        level = Math.max(1, Math.min(max, level));
        double progress = level == max || !Double.isFinite(researchProgress) ? 0
                : Math.max(0, Math.min(99.9999, researchProgress));
        var shapes = TetrominoShape.values();
        return new AffixInstance(affixId, level, partsFor(ench), shapes[Math.floorMod(affixId.hashCode(), shapes.length)],
                ench.getDescriptionId(), progress);
    }

    @Override public AffixInstance read(CompoundTag tag) {
        return at(tag.getString("id"), tag.getInt("level"), tag.getDouble("researchProgress"));
    }
    @Override public int maxLevel(String affixId) {
        var ench = resolve(affixId);
        return ench == null ? 0 : Math.max(0, ench.getMaxLevel());
    }
    @Override public Component label(AffixInstance instance) {
        var ench = resolve(instance.affixId());
        return ench == null ? Component.literal(instance.affixId()) : ench.getFullname(instance.level());
    }
    @Override public Component description(AffixInstance instance) {
        var ench = resolve(instance.affixId());
        if (ench == null) return Component.literal(instance.affixId());
        var rl = ResourceLocation.tryParse(instance.affixId().substring(PREFIX.length()));
        if (rl == null) return Component.literal(instance.affixId());
        return Component.translatable("isekai.affix.ench.desc", rl.getNamespace(), instance.level(), ench.getMaxLevel());
    }
    @Override public boolean canApplyTo(ItemStack stack, AffixInstance instance) {
        var ench = resolve(instance.affixId());
        return applicable(ench, stack);
    }
    private static boolean applicable(Enchantment ench, ItemStack stack) {
        return ench != null && !ench.isCurse() && (ench.canEnchant(stack) || ench.canApplyAtEnchantingTable(stack));
    }

    @Override public List<AffixInstance> pool(ItemStack stack) {
        if (stack.isEmpty()) return List.of();
        boolean carrier = stack.getItem() instanceof ItemRuneGem || stack.getItem() instanceof ItemInscriptionTome;
        var result = new ArrayList<AffixInstance>();
        var keys = new ArrayList<>(ForgeRegistries.ENCHANTMENTS.getKeys());
        keys.sort(Comparator.comparing(ResourceLocation::toString));
        for (var key : keys) {
            var ench = ForgeRegistries.ENCHANTMENTS.getValue(key);
            if (ench == null || ench.isCurse() || !ench.isDiscoverable()) continue;
            var category = ench.category;
            boolean allowed = carrier ? category == EnchantmentCategory.WEAPON || category == EnchantmentCategory.TRIDENT
                    || category == EnchantmentCategory.BREAKABLE || category == EnchantmentCategory.VANISHABLE
                    : applicable(ench, stack);
            if (allowed) {
                var entry = at(PREFIX + key, 1, 0);
                if (entry != null) result.add(entry);
            }
        }
        return List.copyOf(result);
    }

    @Override public boolean reconcile(ItemStack stack) {
        var desired = new LinkedHashMap<String, Integer>();
        for (String container : List.of(WeaponAffixHelper.SLOTS, WeaponAffixHelper.GEMS)) {
            var slots = stack.getTagElement(container);
            if (slots == null) continue;
            for (String index : slots.getAllKeys()) {
                var tag = slots.getCompound(index);
                String id = tag.getString("id");
                if (!id.startsWith(PREFIX)) continue;
                var entry = read(tag);
                int level = tag.getInt("level");
                if (entry == null || !tag.contains("level", Tag.TAG_INT) || level < 1 || level > maxLevel(id)) return false;
                if (container.equals(WeaponAffixHelper.SLOTS)) {
                    int partIndex;
                    try { partIndex = Integer.parseInt(index); }
                    catch (NumberFormatException e) { return false; }
                    var parts = WeaponAffixHelper.parts(stack);
                    if (partIndex < 0 || partIndex >= parts.size() || !entry.parts().contains(parts.get(partIndex))) return false;
                }
                var key = ForgeRegistries.ENCHANTMENTS.getKey(resolve(id));
                if (key == null) return false;
                desired.merge(key.toString(), level, Math::max);
            }
        }
        var oldLedger = new LinkedHashMap<String, Integer>();
        var ledgerTag = stack.getTagElement(LEDGER);
        if (ledgerTag != null) {
            for (String key : ledgerTag.getAllKeys()) {
                if (!ledgerTag.contains(key, Tag.TAG_INT) || ledgerTag.getInt(key) < 0) return false;
                oldLedger.put(key, ledgerTag.getInt(key));
            }
        }
        if (oldLedger.isEmpty() && desired.isEmpty()) return true;
        var current = new LinkedHashMap<String, Integer>();
        for (var entry : EnchantmentHelper.getEnchantments(stack).entrySet()) {
            var key = ForgeRegistries.ENCHANTMENTS.getKey(entry.getKey());
            if (key == null) return false;
            current.put(key.toString(), entry.getValue());
        }
        var result = EnchantmentLedger.reconcile(current, oldLedger, desired, (a, b) -> {
            var first = resolveKey(a);
            var second = resolveKey(b);
            return first != null && second != null && (first == second || first.isCompatibleWith(second));
        }, id -> {
            var ench = resolveKey(id);
            return ench == null ? 0 : ench.getMaxLevel();
        }, id -> applicable(resolveKey(id), stack));
        if (!result.ok()) return false;
        var merged = new LinkedHashMap<Enchantment, Integer>();
        for (var entry : result.mergedEnchants().entrySet()) {
            var ench = resolveKey(entry.getKey());
            if (ench == null) return false;
            merged.put(ench, entry.getValue());
        }
        var next = new CompoundTag();
        result.nextLedger().forEach(next::putInt);
        EnchantmentHelper.setEnchantments(merged, stack);
        if (next.isEmpty()) stack.removeTagKey(LEDGER);
        else stack.getOrCreateTag().put(LEDGER, next);
        return true;
    }
}
