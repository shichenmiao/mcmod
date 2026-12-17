package com.example.isekai_life.enchanting;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class IsekaiAffixProvider implements AffixProvider {
    public static final IsekaiAffixProvider INSTANCE = new IsekaiAffixProvider();

    private IsekaiAffixProvider() {}

    @Override
    public String prefix() { return "isekai:"; }

    @Override
    public boolean isExternalPool() { return false; }

    @Override
    public AffixInstance read(CompoundTag tag) {
        if (tag == null) return null;
        var type = AffixCatalog.find(tag.getString("id"));
        return type == null ? null : type.at(tag.getInt("level"), tag.getDouble("researchProgress"));
    }

    @Override
    public AffixInstance at(String affixId, int level, double researchProgress) {
        var type = AffixCatalog.find(affixId);
        return type == null ? null : type.at(level, researchProgress);
    }

    @Override
    public int maxLevel(String affixId) {
        var type = AffixCatalog.find(affixId);
        return type == null ? 0 : type.max;
    }

    @Override
    public Component label(AffixInstance instance) {
        var type = AffixCatalog.find(instance.affixId());
        return type == null ? Component.literal(instance.affixId())
                : Component.translatable("isekai.affix." + type.id).append(" " + instance.level());
    }

    @Override
    public Component description(AffixInstance instance) {
        var type = AffixCatalog.find(instance.affixId());
        return type == null ? Component.literal(instance.affixId())
                : Component.translatable(type.descKey(), type.effectValue(instance.level()));
    }

    @Override
    public boolean canApplyTo(ItemStack stack, AffixInstance instance) {
        var type = AffixCatalog.find(instance.affixId());
        return type != null && (type != AffixCatalog.TEMPER || !WeaponAffixHelper.toolParts(stack).isEmpty());
    }

    @Override
    public boolean reconcile(ItemStack stack) { return true; }
}
