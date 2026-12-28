package com.example.isekai_life.backpack;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.brewing.ItemBrewedLingeringPotion;
import com.example.isekai_life.brewing.ItemBrewedPotion;
import com.example.isekai_life.brewing.ItemBrewedSplashPotion;
import com.example.isekai_life.brewing.ItemOilJar;
import com.example.isekai_life.curios.SinCurioValidator;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.registry.ModItems;
import com.example.isekai_life.weaver.WeaverStamp;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Set;

/**
 * 行囊物品 NBT 数据持久化层（{@code BackpackData} 子标签）。
 *
 * <h2>防溢出与无损升级</h2>
 * <ul>
 *   <li>单格数量使用 {@code RealCount}（int）持久化，原版 {@code Count} 钳制为安全正字节，
 *       彻底避免大堆叠序列化溢出；</li>
 *   <li>升级行囊时通过 {@link #upgrade(ItemStack, Item)} 完整迁移全部主槽物品、插件、挂件、
 *       过滤模式、铭文经验及织匠印记。</li>
 * </ul>
 */
public final class BackpackData {

    public static final String ROOT_TAG = "BackpackData";
    public static final String KEY_MAIN = "MainItems";
    public static final String KEY_PLUGINS = "Plugins";
    public static final String KEY_CHARMS = "Charms";
    public static final String KEY_FILTER_MODE = "FilterMode";
    public static final String KEY_STORED_XP = "StoredXp";
    public static final String KEY_SOURCE_BUFFER = "SourceBuffer";

    /** 允许挂在行囊挂扣槽的饰品白名单标签。 */
    public static final TagKey<Item> HANGABLE_TAG =
            TagKey.create(Registries.ITEM, new ResourceLocation(IsekaiLife.MOD_ID, "backpack_hangable"));

    private BackpackData() {
    }

    @Nullable
    public static BackpackKind kindOf(ItemStack pack) {
        if (pack == null || pack.isEmpty() || !(pack.getItem() instanceof ItemBackpack bp)) {
            return null;
        }
        return bp.kind();
    }

    /** 严禁套娃：禁止将任何行囊、潜影盒或自带内部容器列表的物品塞入行囊主槽。 */
    public static boolean isForbiddenInMain(ItemStack candidate) {
        if (candidate == null || candidate.isEmpty()) {
            return true;
        }
        if (candidate.getItem() instanceof ItemBackpack) {
            return true;
        }
        if (Block.byItem(candidate.getItem()) instanceof ShulkerBoxBlock) {
            return true;
        }
        CompoundTag tag = candidate.getTag();
        if (tag != null) {
            if (tag.contains(ROOT_TAG) || tag.contains("PouchContents")) {
                return true;
            }
            if (tag.contains("BlockEntityTag", Tag.TAG_COMPOUND)
                    && tag.getCompound("BlockEntityTag").contains("Items", Tag.TAG_LIST)) {
                return true;
            }
        }
        return false;
    }

    /** 插件槽准入：必须是功能插件，且同一行囊内不可重复安装同一种插件。 */
    public static boolean canAcceptPlugin(NonNullList<ItemStack> plugins, int targetSlot, ItemStack candidate) {
        if (candidate == null || candidate.isEmpty() || !(candidate.getItem() instanceof ItemBackpackPlugin incoming)) {
            return false;
        }
        for (int i = 0; i < plugins.size(); i++) {
            if (i == targetSlot) {
                continue;
            }
            ItemStack existing = plugins.get(i);
            if (!existing.isEmpty() && existing.getItem() instanceof ItemBackpackPlugin other
                    && other.type() == incoming.type()) {
                return false;
            }
        }
        return true;
    }

    /** 挂扣槽准入：必须命中 #isekai_life:backpack_hangable 白名单，严禁七宗罪饰品，且同种挂件不可重复。 */
    public static boolean canAcceptCharm(NonNullList<ItemStack> charms, int targetSlot, ItemStack candidate) {
        if (candidate == null || candidate.isEmpty()) {
            return false;
        }
        if (SinCurioValidator.unique(candidate) || SinCurioValidator.head(candidate)) {
            return false;
        }
        boolean allowed = candidate.is(HANGABLE_TAG)
                || candidate.getItem() instanceof ItemBackpackCharm
                || candidate.is(ModItems.ALCHEMY_RING.get())
                || candidate.is(ModItems.GUILD_CHARM.get());
        if (!allowed) {
            return false;
        }
        for (int i = 0; i < charms.size(); i++) {
            if (i == targetSlot) {
                continue;
            }
            ItemStack existing = charms.get(i);
            if (!existing.isEmpty() && existing.is(candidate.getItem())) {
                // 允许两枚不同效果的炼金戒指吗？设计约定同类物品在同一行囊内不重复挂载
                return false;
            }
        }
        return true;
    }

    public static NonNullList<ItemStack> readMain(ItemStack pack) {
        BackpackKind kind = kindOf(pack);
        int size = kind == null ? 0 : kind.mainSlots();
        return readList(pack, KEY_MAIN, size);
    }

    public static void writeMain(ItemStack pack, NonNullList<ItemStack> items) {
        writeList(pack, KEY_MAIN, items);
    }

    public static NonNullList<ItemStack> readPlugins(ItemStack pack) {
        BackpackKind kind = kindOf(pack);
        int size = kind == null ? 0 : kind.pluginSlots();
        return readList(pack, KEY_PLUGINS, size);
    }

    public static void writePlugins(ItemStack pack, NonNullList<ItemStack> items) {
        writeList(pack, KEY_PLUGINS, items);
    }

    public static NonNullList<ItemStack> readCharms(ItemStack pack) {
        BackpackKind kind = kindOf(pack);
        int size = kind == null ? 0 : kind.charmSlots();
        return readList(pack, KEY_CHARMS, size);
    }

    public static void writeCharms(ItemStack pack, NonNullList<ItemStack> items) {
        writeList(pack, KEY_CHARMS, items);
    }

    private static NonNullList<ItemStack> readList(ItemStack pack, String listKey, int size) {
        NonNullList<ItemStack> result = NonNullList.withSize(Math.max(0, size), ItemStack.EMPTY);
        if (size <= 0 || pack == null || pack.isEmpty()) {
            return result;
        }
        CompoundTag root = pack.getTagElement(ROOT_TAG);
        if (root == null || !root.contains(listKey, Tag.TAG_LIST)) {
            return result;
        }
        ListTag list = root.getList(listKey, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getByte("Slot") & 255;
            if (slot < size) {
                ItemStack stack = ItemStack.of(entry);
                if (!stack.isEmpty() && entry.contains("RealCount", Tag.TAG_INT)) {
                    stack.setCount(Math.max(1, Math.min(BackpackRules.MAX_EXPANDED_STACK_SIZE, entry.getInt("RealCount"))));
                }
                result.set(slot, stack);
            }
        }
        return result;
    }

    private static void writeList(ItemStack pack, String listKey, NonNullList<ItemStack> items) {
        if (pack == null || pack.isEmpty()) {
            return;
        }
        CompoundTag root = pack.getOrCreateTagElement(ROOT_TAG);
        ListTag list = new ListTag();
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            int realCount = Math.min(BackpackRules.MAX_EXPANDED_STACK_SIZE, stack.getCount());
            ItemStack copy = stack.copy();
            copy.setCount(Math.min(64, realCount));
            CompoundTag entry = new CompoundTag();
            entry.putByte("Slot", (byte) i);
            copy.save(entry);
            entry.putInt("RealCount", realCount);
            list.add(entry);
        }
        root.put(listKey, list);
    }

    public static Set<BackpackPluginType> installedPlugins(ItemStack pack) {
        Set<BackpackPluginType> set = EnumSet.noneOf(BackpackPluginType.class);
        for (ItemStack s : readPlugins(pack)) {
            if (!s.isEmpty() && s.getItem() instanceof ItemBackpackPlugin plugin) {
                set.add(plugin.type());
            }
        }
        return set;
    }

    public static boolean hasPlugin(ItemStack pack, BackpackPluginType type) {
        for (ItemStack s : readPlugins(pack)) {
            if (!s.isEmpty() && s.getItem() instanceof ItemBackpackPlugin plugin && plugin.type() == type) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasCharm(ItemStack pack, BackpackCharmType type) {
        for (ItemStack s : readCharms(pack)) {
            if (!s.isEmpty() && s.getItem() instanceof ItemBackpackCharm charm && charm.type() == type) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasCharmItem(ItemStack pack, Item target) {
        for (ItemStack s : readCharms(pack)) {
            if (!s.isEmpty() && s.is(target)) {
                return true;
            }
        }
        return false;
    }

    public static int filterMode(ItemStack pack) {
        CompoundTag root = pack == null ? null : pack.getTagElement(ROOT_TAG);
        return root == null ? 0 : BackpackRules.normalizeFilterMode(root.getInt(KEY_FILTER_MODE));
    }

    public static void setFilterMode(ItemStack pack, int mode) {
        if (pack != null && !pack.isEmpty()) {
            pack.getOrCreateTagElement(ROOT_TAG).putInt(KEY_FILTER_MODE, BackpackRules.normalizeFilterMode(mode));
        }
    }

    public static int storedXp(ItemStack pack) {
        CompoundTag root = pack == null ? null : pack.getTagElement(ROOT_TAG);
        return root == null ? 0 : Math.max(0, Math.min(BackpackRules.MAX_STORED_XP, root.getInt(KEY_STORED_XP)));
    }

    public static void setStoredXp(ItemStack pack, int xp) {
        if (pack != null && !pack.isEmpty()) {
            pack.getOrCreateTagElement(ROOT_TAG).putInt(KEY_STORED_XP,
                    Math.max(0, Math.min(BackpackRules.MAX_STORED_XP, xp)));
        }
    }

    public static int sourceBuffer(ItemStack pack) {
        CompoundTag root = pack == null ? null : pack.getTagElement(ROOT_TAG);
        return root == null ? 0 : Math.max(0, Math.min(BackpackRules.MAX_WEAVER_SOURCE_BUFFER, root.getInt(KEY_SOURCE_BUFFER)));
    }

    public static void setSourceBuffer(ItemStack pack, int buffer) {
        if (pack != null && !pack.isEmpty()) {
            pack.getOrCreateTagElement(ROOT_TAG).putInt(KEY_SOURCE_BUFFER,
                    Math.max(0, Math.min(BackpackRules.MAX_WEAVER_SOURCE_BUFFER, buffer)));
        }
    }

    /** 判定物品在给定玩家与行囊下的单格最大堆叠数。 */
    public static int slotLimitFor(ItemStack pack, @Nullable Player viewer, boolean hasStackPlugin, ItemStack candidate) {
        BackpackKind kind = kindOf(pack);
        Profession prof = viewer == null ? Profession.NONE : ProfessionData.profession(viewer);
        boolean profActive = BackpackRules.isProfessionPassiveActive(kind, prof);
        return slotLimitFor(pack, profActive, hasStackPlugin, candidate);
    }

    public static int slotLimitFor(ItemStack pack, boolean profActive, boolean hasStackPlugin, ItemStack candidate) {
        BackpackKind kind = kindOf(pack);
        if (kind == null || candidate == null || candidate.isEmpty()) {
            return 64;
        }
        return BackpackRules.effectiveSlotLimit(
                kind,
                profActive,
                hasStackPlugin,
                candidate.getMaxStackSize(),
                isStackablePotion(candidate),
                isMetalOrOre(candidate),
                candidate.isEdible(),
                candidate.is(ModItems.FIELD_FEAST_CRATE.get()),
                candidate.is(ModItems.RUNE_GEM.get())
        );
    }

    public static boolean isStackablePotion(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item instanceof PotionItem
                || item instanceof ItemBrewedPotion
                || item instanceof ItemBrewedSplashPotion
                || item instanceof ItemBrewedLingeringPotion
                || item instanceof ItemOilJar;
    }

    public static boolean isMetalOrOre(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.is(Tags.Items.INGOTS)
                || stack.is(Tags.Items.RAW_MATERIALS)
                || stack.is(Tags.Items.STORAGE_BLOCKS)
                || stack.is(Tags.Items.ORES)
                || stack.is(ModItems.FORGE_STEEL_INGOT.get());
    }

    /**
     * 向行囊主槽尝试插入物品（供过滤拾取、矿工直收、空瓶回收调用）。
     *
     * @return 未能塞入的剩余物品（全部塞入时返回 {@link ItemStack#EMPTY}）
     */
    public static ItemStack insertIntoPack(ItemStack pack, @Nullable Player owner, ItemStack incoming) {
        if (pack == null || pack.isEmpty() || incoming == null || incoming.isEmpty() || isForbiddenInMain(incoming)) {
            return incoming;
        }
        NonNullList<ItemStack> main = readMain(pack);
        boolean hasStack = hasPlugin(pack, BackpackPluginType.STACK);
        int limit = slotLimitFor(pack, owner, hasStack, incoming);
        ItemStack remaining = incoming.copy();
        boolean changed = false;

        // 1. 优先合并进已有同款同 NBT 槽位
        for (int i = 0; i < main.size() && !remaining.isEmpty(); i++) {
            ItemStack existing = main.get(i);
            if (!existing.isEmpty() && ItemStack.isSameItemSameTags(existing, remaining) && existing.getCount() < limit) {
                int add = Math.min(remaining.getCount(), limit - existing.getCount());
                if (add > 0) {
                    existing.grow(add);
                    remaining.shrink(add);
                    changed = true;
                }
            }
        }
        // 2. 再填入空槽位
        for (int i = 0; i < main.size() && !remaining.isEmpty(); i++) {
            if (main.get(i).isEmpty()) {
                int put = Math.min(remaining.getCount(), limit);
                ItemStack placed = remaining.copy();
                placed.setCount(put);
                main.set(i, placed);
                remaining.shrink(put);
                changed = true;
            }
        }

        if (changed) {
            writeMain(pack, main);
        }
        return remaining.isEmpty() ? ItemStack.EMPTY : remaining;
    }

    /** 检查行囊内是否包含与给定物品同类型的物品（用于过滤模式 0 与虚空销毁判定）。 */
    public static boolean containsSameItem(ItemStack pack, ItemStack sample) {
        if (pack == null || pack.isEmpty() || sample == null || sample.isEmpty()) {
            return false;
        }
        for (ItemStack existing : readMain(pack)) {
            if (!existing.isEmpty() && existing.is(sample.getItem())) {
                return true;
            }
        }
        return false;
    }

    /** 虚空销毁条件：安装虚空插件 + 普通无特殊 NBT 可堆叠物品 + 包内已有至少 1 格满格同类物品。 */
    public static boolean shouldVoidOverflow(ItemStack pack, @Nullable Player owner, ItemStack leftover) {
        if (leftover == null || leftover.isEmpty() || leftover.getMaxStackSize() <= 1 || leftover.hasTag()) {
            return false;
        }
        if (!hasPlugin(pack, BackpackPluginType.VOID)) {
            return false;
        }
        boolean hasStack = hasPlugin(pack, BackpackPluginType.STACK);
        int limit = slotLimitFor(pack, owner, hasStack, leftover);
        for (ItemStack existing : readMain(pack)) {
            if (!existing.isEmpty() && existing.is(leftover.getItem()) && existing.getCount() >= limit) {
                return true;
            }
        }
        return false;
    }

    /** 无损升级：把旧行囊的全部内部数据与织匠印记迁移到更高阶的新行囊实例上。 */
    public static ItemStack upgrade(ItemStack oldPack, Item targetBackpackItem) {
        ItemStack upgraded = new ItemStack(targetBackpackItem);
        if (oldPack != null && oldPack.hasTag()) {
            CompoundTag oldTag = oldPack.getTag();
            if (oldTag != null) {
                if (oldTag.contains(ROOT_TAG, Tag.TAG_COMPOUND)) {
                    upgraded.getOrCreateTag().put(ROOT_TAG, oldTag.getCompound(ROOT_TAG).copy());
                }
                if (oldTag.contains(WeaverStamp.TAG, Tag.TAG_COMPOUND)) {
                    upgraded.getOrCreateTag().put(WeaverStamp.TAG, oldTag.getCompound(WeaverStamp.TAG).copy());
                }
                if (oldPack.hasCustomHoverName()) {
                    upgraded.setHoverName(oldPack.getHoverName());
                }
            }
        }
        return upgraded;
    }
}
