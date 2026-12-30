package com.example.isekai_life.compat;

import com.example.isekai_life.enchanting.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.server.ServerLifecycleHooks;
import slimeknights.tconstruct.library.modifiers.*;
import slimeknights.tconstruct.library.recipe.TinkerRecipeTypes;
import slimeknights.tconstruct.library.recipe.modifiers.adding.*;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

/** Loaded exclusively behind the tconstruct mod gate. Runic upgrades use runic slots. */
public final class RunicTinkerModifiers implements AffixProvider {
    public static final RunicTinkerModifiers INSTANCE = new RunicTinkerModifiers();
    private static final String LEDGER = "RunicModifierLevels";
    private static final Map<String,String> FALLBACK = Map.of(
        "sharpness","melee", "reinforced","durability", "haste","harvest",
        "fiery","melee", "smite","melee", "bane_of_arthropods","melee",
        "magnetic","melee/weapon|harvest", "experienced","melee|harvest|ranged/launcher");
    private static final Set<String> BLOCKED = Set.of("writable", "draconic", "rebalanced", "harmonious",
        "recapitated", "resurrected", "embellishment", "golden", "dyed", "shiny", "trim", "empty",
        "creative_slot", "upgrade_slot", "ability_slot", "defense_slot");
    private record Option(Predicate<ItemStack> tools, int max) {}
    private record Discovery(RecipeManager manager, List<?> recipes, Map<ModifierId,List<Option>> options) {}
    private volatile Discovery cache;
    private int checkedTick = Integer.MIN_VALUE;
    private RunicTinkerModifiers() {}
    @Override public String prefix() { return "tcon:"; }
    @Override public boolean isExternalPool() { return true; }

    private static ModifierId id(String key) {
        if (key == null || !key.startsWith("tcon:")) return null;
        var rl = ResourceLocation.tryParse(key.substring(5));
        if (rl == null) return null;
        var id = new ModifierId(rl.toString());
        return ModifierManager.INSTANCE.contains(id) ? id : null;
    }
    private static int fallbackMax(ModifierId id) { return id.getPath().equals("magnetic") ? 1 : 5; }

    /** A new recipe list also detects /reload on the same RecipeManager. */
    private synchronized Map<ModifierId,List<Option>> discovered() {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return null;
        var manager = server.getRecipeManager();
        int tick = server.getTickCount();
        if (cache != null && cache.manager() == manager && checkedTick == tick) return cache.options();
        var recipes = manager.getAllRecipesFor(TinkerRecipeTypes.TINKER_STATION.get());
        checkedTick = tick;
        if (cache != null && cache.manager() == manager && cache.recipes().equals(recipes)) return cache.options();
        var found = new TreeMap<ModifierId,List<Option>>(Comparator.comparing(ModifierId::toString));
        for (var recipe : recipes) {
            if (!(recipe instanceof IModifierRecipe modifierRecipe)
                    || !(recipe instanceof IDisplayModifierRecipe display)) continue;
            var modifier = modifierRecipe.getModifier();
            var key = modifier.getId();
            if (!ModifierManager.INSTANCE.contains(key) || BLOCKED.contains(key.getPath())) continue;
            var slots = display.getSlots();
            // Slot-free and slot-granting recipes are not runic upgrades.
            if (slots == null || slots.count() <= 0
                    || display.getResultSlots().stream().anyMatch(slot -> slot.count() > 0)) continue;
            int max = display.getLevel().max();
            if (max < 1) continue;
            if (max == Integer.MAX_VALUE) max = fallbackMax(key);
            Predicate<ItemStack> requirement;
            if (recipe instanceof AbstractModifierRecipe) {
                try {
                    var field = AbstractModifierRecipe.class.getDeclaredField("toolRequirement");
                    field.setAccessible(true);
                    Ingredient ingredient = (Ingredient) field.get(recipe);
                    requirement = ingredient::test;
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // Unknown API layouts fail closed instead of accepting every tool.
                    continue;
                }
            } else {
                var tools = List.copyOf(display.getToolWithoutModifier());
                requirement = stack -> tools.stream().anyMatch(tool -> tool.getItem() == stack.getItem());
            }
            found.computeIfAbsent(key, ignored -> new ArrayList<>()).add(new Option(requirement, max));
        }
        var immutable = new LinkedHashMap<ModifierId,List<Option>>();
        found.forEach((key, options) -> immutable.put(key, List.copyOf(options)));
        cache = new Discovery(manager, List.copyOf(recipes), Collections.unmodifiableMap(immutable));
        return cache.options();
    }

    @Override public int maxLevel(String affixId) {
        var key = id(affixId);
        if (key == null) return 0;
        var entries = discovered();
        var options = entries == null ? null : entries.get(key);
        return options == null ? fallbackMax(key) : options.stream().mapToInt(Option::max).max().orElse(0);
    }
    @Override public AffixInstance at(String affixId, int level, double progress) {
        var key = id(affixId);
        if (key == null) return null;
        int max = maxLevel(affixId);
        level = Math.max(1, Math.min(max, level));
        progress = level == max || !Double.isFinite(progress) ? 0 : Math.max(0, Math.min(99.9999, progress));
        var shapes = TetrominoShape.values();
        return new AffixInstance(affixId, level, Set.of(PartType.values()),
            shapes[Math.floorMod(affixId.hashCode(), shapes.length)], ModifierManager.getValue(key).getTranslationKey(), progress);
    }
    @Override public AffixInstance read(CompoundTag tag) {
        return at(tag.getString("id"), tag.getInt("level"), tag.getDouble("researchProgress"));
    }
    @Override public Component label(AffixInstance instance) {
        var key = id(instance.affixId());
        return key == null ? Component.literal(instance.affixId()) : ModifierManager.getValue(key).getDisplayName(instance.level());
    }
    @Override public Component description(AffixInstance instance) {
        var key = id(instance.affixId());
        return key == null ? Component.literal(instance.affixId()) : ModifierManager.getValue(key).getDescription(instance.level());
    }
    public static Component label(String key) {
        var entry = INSTANCE.at(key, 1, 0);
        return entry == null ? Component.literal(key) : INSTANCE.label(entry);
    }
    public static Component description(String key) {
        var entry = INSTANCE.at(key, 1, 0);
        return entry == null ? Component.literal(key) : INSTANCE.description(entry);
    }
    @Override public boolean canApplyTo(ItemStack stack, AffixInstance instance) {
        var key = id(instance.affixId());
        if (!(stack.getItem() instanceof IModifiable) || key == null || BLOCKED.contains(key.getPath())
                || instance.level() < 1 || instance.level() > maxLevel(instance.affixId())) return false;
        var entries = discovered();
        if (entries != null) return entries.getOrDefault(key, List.of()).stream()
                .anyMatch(option -> instance.level() <= option.max() && option.tools().test(stack));
        String tags = key.getNamespace().equals("tconstruct") ? FALLBACK.get(key.getPath()) : null;
        return tags != null && Arrays.stream(tags.split("\\|")).anyMatch(part ->
            stack.is(TagKey.create(Registries.ITEM, new ResourceLocation("tconstruct", "modifiable/" + part))));
    }
    @Override public List<AffixInstance> pool(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return List.of();
        boolean modifiable = stack.getItem() instanceof IModifiable;
        if (!modifiable && WeaponAffixHelper.capacity(stack) <= 0) return List.of();
        var entries = discovered();
        var keys = entries == null ? FALLBACK.keySet().stream().map(name -> "tcon:tconstruct:" + name).sorted().toList()
                : entries.keySet().stream().map(key -> "tcon:" + key).sorted().toList();
        if (!modifiable) {
            var carrierPool = new ArrayList<AffixInstance>();
            for (String key : keys) {
                var entry = at(key, 1, 0);
                if (entry != null) carrierPool.add(entry);
            }
            return List.copyOf(carrierPool);
        }
        var candidates = new ArrayList<AffixInstance>();
        var tool = ToolStack.from(stack.copy());
        for (String key : keys) {
            var entry = at(key, 1, 0);
            if (entry != null && canApplyTo(stack, entry) && tool.getModifiers().getLevel(id(key)) < maxLevel(key)) candidates.add(entry);
        }
        // Bound expensive ToolStack rebuilds; randomize first so large addon pools remain reachable.
        Collections.shuffle(candidates);
        var result = new ArrayList<AffixInstance>();
        var existing = desired(stack);
        if (existing == null) return List.of();
        for (var entry : candidates.subList(0, Math.min(32, candidates.size()))) {
            var desired = new LinkedHashMap<>(existing);
            desired.merge(id(entry.affixId()), entry.level(), Math::max);
            if (apply(stack, desired, false)) result.add(entry);
        }
        result.sort(Comparator.comparing(AffixInstance::affixId));
        return List.copyOf(result);
    }
    private Map<ModifierId,Integer> desired(ItemStack stack) {
        var desired = new LinkedHashMap<ModifierId,Integer>();
        for (String storage : List.of(WeaponAffixHelper.SLOTS, WeaponAffixHelper.GEMS)) {
            var slots = stack.getTagElement(storage);
            if (slots == null) continue;
            for (String index : slots.getAllKeys()) {
                var tag = slots.getCompound(index);
                String key = tag.getString("id");
                if (!key.startsWith("tcon:")) continue;
                var entry = read(tag);
                int level = tag.getInt("level");
                if (entry == null || !tag.contains("level", Tag.TAG_INT) || level != entry.level() || !canApplyTo(stack, entry)) return null;
                if (storage.equals(WeaponAffixHelper.SLOTS)) {
                    int part;
                    try { part = Integer.parseInt(index); } catch (NumberFormatException e) { return null; }
                    var parts = WeaponAffixHelper.parts(stack);
                    if (part < 0 || part >= parts.size() || !entry.parts().contains(parts.get(part))) return null;
                }
                desired.merge(id(key), level, Math::max);
            }
        }
        return desired;
    }
    @Override public boolean reconcile(ItemStack stack) {
        var desired = desired(stack);
        if (desired == null) return false;
        var ledger = stack.getTagElement(LEDGER);
        if (desired.isEmpty() && (ledger == null || ledger.isEmpty())) return true;
        if (!(stack.getItem() instanceof IModifiable)) return false;
        return apply(stack, desired, true);
    }
    private boolean apply(ItemStack stack, Map<ModifierId,Integer> desired, boolean commit) {
        ItemStack copy = stack.copy();
        ToolStack tool = ToolStack.from(copy);
        var old = copy.getTagElement(LEDGER);
        if (old != null) for (String key : old.getAllKeys()) {
            var modifier = id("tcon:" + key);
            if (modifier == null || !old.contains(key, Tag.TAG_INT) || old.getInt(key) < 0) return false;
            int amount = Math.min(old.getInt(key), tool.getUpgrades().getLevel(modifier));
            if (amount > 0) tool.removeModifier(modifier, amount);
        }
        var next = new CompoundTag();
        for (var entry : desired.entrySet()) {
            var modifier = entry.getKey();
            int external = tool.getModifiers().getLevel(modifier);
            int want = entry.getValue();
            if (want < 1 || want > maxLevel("tcon:" + modifier)) return false;
            if (want > external) {
                int delta = want - external;
                tool.addModifier(modifier, delta);
                next.putInt(modifier.toString(), delta);
            }
        }
        if (tool.tryValidate() != null) return false;
        if (commit) {
            tool.updateStack(copy);
            if (next.isEmpty()) copy.removeTagKey(LEDGER);
            else copy.getOrCreateTag().put(LEDGER, next);
            stack.setTag(copy.getTag());
        }
        return true;
    }
}
