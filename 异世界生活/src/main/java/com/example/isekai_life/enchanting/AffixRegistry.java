package com.example.isekai_life.enchanting;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class AffixRegistry {
    private static final ConcurrentHashMap<String, AffixProvider> PROVIDERS = new ConcurrentHashMap<>();
    private static final LinkedHashSet<String> ORDER = new LinkedHashSet<>();

    static { register(IsekaiAffixProvider.INSTANCE); }

    private AffixRegistry() {}

    public static synchronized void register(AffixProvider provider) {
        Objects.requireNonNull(provider, "provider");
        String prefix = provider.prefix();
        if (prefix == null || prefix.isEmpty() || !prefix.endsWith(":")) {
            throw new IllegalArgumentException("Provider prefix must be nonempty and end with ':'");
        }
        PROVIDERS.put(prefix, provider);
        ORDER.add(prefix);
    }

    public static synchronized void unregister(String prefix) {
        if (prefix == null) return;
        PROVIDERS.remove(prefix);
        ORDER.remove(prefix);
    }

    public static synchronized Collection<AffixProvider> providers() {
        return ORDER.stream().map(PROVIDERS::get).toList();
    }

    public static AffixProvider providerFor(String affixId) {
        if (affixId == null || affixId.isEmpty()) return null;
        int colon = affixId.indexOf(':');
        return PROVIDERS.get(colon < 0 ? "isekai:" : affixId.substring(0, colon + 1));
    }

    public static AffixInstance read(CompoundTag tag) {
        if (tag == null) return null;
        var provider = providerFor(tag.getString("id"));
        return provider == null ? null : provider.read(tag);
    }

    public static AffixInstance at(String affixId, int level, double progress) {
        var provider = providerFor(affixId);
        return provider == null ? null : provider.at(affixId, level, progress);
    }

    public static int maxLevel(String affixId) {
        var provider = providerFor(affixId);
        return provider == null ? 0 : provider.maxLevel(affixId);
    }

    public static Component label(AffixInstance instance) {
        var provider = providerFor(instance.affixId());
        return provider == null ? Component.literal(instance.affixId()) : provider.label(instance);
    }

    public static Component description(AffixInstance instance) {
        var provider = providerFor(instance.affixId());
        return provider == null ? Component.literal(instance.affixId()) : provider.description(instance);
    }

    public static boolean canApplyTo(ItemStack stack, AffixInstance instance) {
        var provider = providerFor(instance.affixId());
        return provider != null && provider.canApplyTo(stack, instance);
    }

    public static List<AffixInstance> externalPool(ItemStack stack) {
        var entries = new LinkedHashMap<String, AffixInstance>();
        for (var provider : providers()) {
            if (!provider.isExternalPool()) continue;
            var pool = provider.pool(stack);
            if (pool == null) continue;
            for (var instance : pool) {
                if (instance != null) entries.putIfAbsent(instance.affixId(), instance);
            }
        }
        return List.copyOf(entries.values());
    }

    public static boolean reconcileAll(ItemStack stack) {
        ItemStack copy = stack.copy();
        for (var provider : providers()) {
            if (!provider.reconcile(copy)) return false;
        }
        stack.setTag(copy.getTag());
        return true;
    }
}
