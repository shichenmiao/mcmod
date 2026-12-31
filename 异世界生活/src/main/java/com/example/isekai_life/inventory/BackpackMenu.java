package com.example.isekai_life.inventory;

import com.example.isekai_life.backpack.BackpackData;
import com.example.isekai_life.backpack.BackpackKind;
import com.example.isekai_life.backpack.BackpackPluginType;
import com.example.isekai_life.backpack.BackpackRules;
import com.example.isekai_life.backpack.ItemBackpack;
import com.example.isekai_life.backpack.ItemBackpackPlugin;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 异世界行囊容器菜单：主存储网格（9×rows） + 右侧功能插件槽 + 右侧饰品挂扣槽 + 玩家 36 格物品栏。
 *
 * <p>支持单格最高 {@code 127} 的扩容堆叠与炼药箱同药效 {@code 8} 瓶叠放，
 * 并在鼠标点击、右键半取、Shift 快速转移以及拔出扩容插件时保证数量精确与零吞物品。</p>
 */
public class BackpackMenu extends AbstractContainerMenu {

    public static final int BTN_CYCLE_FILTER = 0;
    public static final int BTN_WITHDRAW_XP = 1;
    public static final int BTN_SORT = 2;

    public final BackpackKind kind;
    public final int rows;
    public final int mainCount;
    public final int pluginCount;
    public final int charmCount;
    public final int playerStartIndex;

    private final ItemStack bag;
    private final int origin;
    private final Player viewer;
    private final boolean professionActive;
    private final SimpleContainer mainBox;
    private final SimpleContainer pluginBox;
    private final SimpleContainer charmBox;
    private final ContainerData syncData;
    private boolean syncing = false;

    public BackpackMenu(int id, Inventory inv, int origin, ItemStack bag, boolean professionActive) {
        super(WorkMenus.BACKPACK.get(), id);
        this.bag = bag;
        this.origin = origin;
        this.viewer = inv.player;
        this.professionActive = professionActive;
        BackpackKind resolved = BackpackData.kindOf(bag);
        this.kind = resolved != null ? resolved : BackpackKind.COARSE;
        this.rows = this.kind.rows();
        this.mainCount = this.kind.mainSlots();
        this.pluginCount = this.kind.pluginSlots();
        this.charmCount = this.kind.charmSlots();
        this.playerStartIndex = this.mainCount + this.pluginCount + this.charmCount;

        this.mainBox = new SimpleContainer(this.mainCount) {
            @Override
            public int getMaxStackSize() {
                return BackpackRules.MAX_EXPANDED_STACK_SIZE;
            }
        };
        this.pluginBox = new SimpleContainer(this.pluginCount) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }
        };
        this.charmBox = new SimpleContainer(this.charmCount) {
            @Override
            public int getMaxStackSize() {
                return 1;
            }
        };

        this.syncing = true;
        NonNullList<ItemStack> initialMain = BackpackData.readMain(bag);
        for (int i = 0; i < this.mainCount; i++) {
            this.mainBox.setItem(i, initialMain.get(i));
        }
        NonNullList<ItemStack> initialPlugins = BackpackData.readPlugins(bag);
        for (int i = 0; i < this.pluginCount; i++) {
            this.pluginBox.setItem(i, initialPlugins.get(i));
        }
        NonNullList<ItemStack> initialCharms = BackpackData.readCharms(bag);
        for (int i = 0; i < this.charmCount; i++) {
            this.charmBox.setItem(i, initialCharms.get(i));
        }
        this.syncing = false;

        // 1. 主存储槽 (0 .. mainCount - 1)
        for (int i = 0; i < this.mainCount; i++) {
            int col = i % 9;
            int row = i / 9;
            addSlot(new Slot(this.mainBox, i, 8 + col * 18, 18 + row * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !BackpackData.isForbiddenInMain(stack);
                }

                @Override
                public int getMaxStackSize() {
                    return BackpackRules.MAX_EXPANDED_STACK_SIZE;
                }

                @Override
                public int getMaxStackSize(ItemStack stack) {
                    return computeMainSlotLimit(stack);
                }
            });
        }

        // 2. 右侧侧翼：插件槽 (mainCount .. mainCount + pluginCount - 1)
        for (int i = 0; i < this.pluginCount; i++) {
            final int pluginIdx = i;
            int px = 183 + (i % 2) * 20;
            int py = 28 + (i / 2) * 20;
            addSlot(new Slot(this.pluginBox, i, px, py) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return BackpackData.canAcceptPlugin(snapshot(pluginBox), pluginIdx, stack);
                }

                @Override
                public boolean mayPickup(Player player) {
                    ItemStack cur = getItem();
                    if (cur.getItem() instanceof ItemBackpackPlugin plugin
                            && plugin.type() == BackpackPluginType.STACK
                            && hasOversizedMainStacksWithoutStackPlugin()) {
                        if (!player.level().isClientSide) {
                            player.displayClientMessage(
                                    Component.translatable("isekai.backpack.msg.stack_plugin_in_use"), true);
                        }
                        return false;
                    }
                    return super.mayPickup(player);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public int getMaxStackSize(ItemStack stack) {
                    return 1;
                }
            });
        }

        // 3. 右侧侧翼：饰品挂扣槽 (mainCount + pluginCount .. playerStartIndex - 1)
        int charmBaseY = this.pluginCount > 2 ? 84 : 66;
        for (int i = 0; i < this.charmCount; i++) {
            final int charmIdx = i;
            int cx = 183 + (i % 2) * 20;
            int cy = charmBaseY + (i / 2) * 20;
            addSlot(new Slot(this.charmBox, i, cx, cy) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return BackpackData.canAcceptCharm(snapshot(charmBox), charmIdx, stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public int getMaxStackSize(ItemStack stack) {
                    return 1;
                }
            });
        }

        // 4. 玩家背包 3×9 + 快捷栏 1×9
        int invY = 32 + this.rows * 18;
        int hotbarY = invY + 58;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                int invIndex = c + r * 9 + 9;
                addSlot(createLockedPlayerSlot(inv, invIndex, 8 + c * 18, invY + r * 18));
            }
        }
        for (int c = 0; c < 9; c++) {
            final int invIndex = c;
            addSlot(createLockedPlayerSlot(inv, invIndex, 8 + c * 18, hotbarY));
        }

        this.mainBox.addListener(container -> persistToBag(inv));
        this.pluginBox.addListener(container -> persistToBag(inv));
        this.charmBox.addListener(container -> persistToBag(inv));

        this.syncData = new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> BackpackData.filterMode(bag);
                    case 1 -> BackpackData.storedXp(bag);
                    case 2 -> BackpackData.sourceBuffer(bag);
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                switch (index) {
                    case 0 -> BackpackData.setFilterMode(bag, value);
                    case 1 -> BackpackData.setStoredXp(bag, value);
                    case 2 -> BackpackData.setSourceBuffer(bag, value);
                    default -> {
                    }
                }
            }

            @Override
            public int getCount() {
                return 3;
            }
        };
        addDataSlots(this.syncData);
    }

    private Slot createLockedPlayerSlot(Inventory inv, int invIndex, int x, int y) {
        return new Slot(inv, invIndex, x, y) {
            @Override
            public boolean mayPickup(Player player) {
                return invIndex != origin && getItem() != bag;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return invIndex != origin && getItem() != bag;
            }
        };
    }

    private static NonNullList<ItemStack> snapshot(SimpleContainer box) {
        NonNullList<ItemStack> list = NonNullList.withSize(box.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < box.getContainerSize(); i++) {
            list.set(i, box.getItem(i));
        }
        return list;
    }

    private boolean hasStackPluginNow() {
        for (int i = 0; i < this.pluginBox.getContainerSize(); i++) {
            ItemStack s = this.pluginBox.getItem(i);
            if (!s.isEmpty() && s.getItem() instanceof ItemBackpackPlugin plugin
                    && plugin.type() == BackpackPluginType.STACK) {
                return true;
            }
        }
        return false;
    }

    private boolean hasOversizedMainStacksWithoutStackPlugin() {
        for (int i = 0; i < this.mainBox.getContainerSize(); i++) {
            ItemStack s = this.mainBox.getItem(i);
            if (!s.isEmpty()) {
                int limitWithout = BackpackData.slotLimitFor(this.bag, this.professionActive, false, s);
                if (s.getCount() > limitWithout) {
                    return true;
                }
            }
        }
        return false;
    }

    public int computeMainSlotLimit(ItemStack candidate) {
        return BackpackData.slotLimitFor(this.bag, this.professionActive, hasStackPluginNow(), candidate);
    }

    private void persistToBag(Inventory inv) {
        if (this.syncing || inv.player.level().isClientSide) {
            return;
        }
        BackpackData.writeMain(this.bag, snapshot(this.mainBox));
        BackpackData.writePlugins(this.bag, snapshot(this.pluginBox));
        BackpackData.writeCharms(this.bag, snapshot(this.charmBox));
        inv.setChanged();
    }

    public int getFilterMode() {
        return this.syncData.get(0);
    }

    public int getStoredXp() {
        return this.syncData.get(1);
    }

    public int getSourceBuffer() {
        return this.syncData.get(2);
    }

    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        if (!stillValid(player)) {
            return false;
        }
        if (buttonId == BTN_CYCLE_FILTER) {
            if (!player.level().isClientSide) {
                int next = BackpackRules.nextFilterMode(BackpackData.filterMode(this.bag));
                BackpackData.setFilterMode(this.bag, next);
                broadcastChanges();
            }
            return true;
        }
        if (buttonId == BTN_WITHDRAW_XP && this.kind == BackpackKind.RUNESMITH) {
            if (!player.level().isClientSide) {
                int xp = BackpackData.storedXp(this.bag);
                if (xp > 0) {
                    BackpackData.setStoredXp(this.bag, 0);
                    player.giveExperiencePoints(xp);
                    player.level().playSound(null, player.blockPosition(),
                            SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7F, 1.2F);
                    broadcastChanges();
                }
            }
            return true;
        }
        if (buttonId == BTN_SORT) {
            if (!player.level().isClientSide) {
                sortMainContainer();
            }
            return true;
        }
        return false;
    }

    private void sortMainContainer() {
        List<ItemStack> merged = new ArrayList<>();
        for (int i = 0; i < this.mainCount; i++) {
            ItemStack cur = this.mainBox.getItem(i);
            if (cur.isEmpty()) {
                continue;
            }
            ItemStack remaining = cur.copy();
            int limit = computeMainSlotLimit(remaining);
            for (ItemStack bucket : merged) {
                if (ItemStack.isSameItemSameTags(bucket, remaining) && bucket.getCount() < limit) {
                    int add = Math.min(remaining.getCount(), limit - bucket.getCount());
                    bucket.grow(add);
                    remaining.shrink(add);
                    if (remaining.isEmpty()) {
                        break;
                    }
                }
            }
            while (!remaining.isEmpty()) {
                int chunk = Math.min(remaining.getCount(), limit);
                ItemStack piece = remaining.copy();
                piece.setCount(chunk);
                merged.add(piece);
                remaining.shrink(chunk);
            }
        }
        // A profession bonus may have expired since these stacks were stored.
        if (!BackpackRules.sortedStacksFit(merged.size(), this.mainCount)) {
            return;
        }
        merged.sort(Comparator
                .comparingInt(BackpackMenu::sortPriority)
                .thenComparing(stack -> {
                    ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
                    return key == null ? "" : key.toString();
                })
                .thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed()));

        this.syncing = true;
        for (int i = 0; i < this.mainCount; i++) {
            this.mainBox.setItem(i, i < merged.size() ? merged.get(i) : ItemStack.EMPTY);
        }
        this.syncing = false;
        persistToBag(this.viewer.getInventory());
        broadcastChanges();
    }

    private static int sortPriority(ItemStack stack) {
        // 铭文匣或普通整理时，典籍与附魔书排在最前，方便检阅
        if (stack.getItem() instanceof com.example.isekai_life.item.ItemInscriptionTome) {
            return 0;
        }
        if (stack.getItem() instanceof EnchantedBookItem) {
            return 1;
        }
        return 2;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && !player.isSpectator()
                && !this.bag.isEmpty()
                && ItemBackpack.resolveBag(player, this.origin) == this.bag;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if ((!player.level().isClientSide && !stillValid(player))
                || clickType == ClickType.SWAP
                || clickType == ClickType.CLONE) {
            return;
        }
        // 处理大堆叠槽（或炼金箱 8 瓶药水槽）的 Q / Ctrl+Q 丢弃，防止把超原版上限的单个 ItemStack 丢到地上
        if (slotId >= 0 && slotId < this.mainCount && clickType == ClickType.THROW && (button == 0 || button == 1)) {
            Slot slot = this.slots.get(slotId);
            ItemStack inSlot = slot.getItem();
            if (!inSlot.isEmpty() && slot.mayPickup(player)) {
                int maxVanilla = Math.max(1, inSlot.getMaxStackSize());
                if (inSlot.getCount() > maxVanilla) {
                    int dropCount = button == 0 ? 1 : maxVanilla;
                    ItemStack dropped = slot.remove(dropCount);
                    slot.setChanged();
                    if (!player.level().isClientSide && !dropped.isEmpty()) {
                        player.drop(dropped, true);
                    }
                    return;
                }
            }
        }
        // 专门处理大堆叠槽（或炼金箱 8 瓶药水槽）的左/右键拾取与合并，防止原版游标超 64/1 截断
        if (slotId >= 0 && slotId < this.mainCount && clickType == ClickType.PICKUP && (button == 0 || button == 1)) {
            Slot slot = this.slots.get(slotId);
            ItemStack inSlot = slot.getItem();
            ItemStack carried = getCarried();

            if (carried.isEmpty() && !inSlot.isEmpty()) {
                int maxCarried = Math.max(1, inSlot.getMaxStackSize());
                if (inSlot.getCount() > maxCarried) {
                    int take = button == 0 ? maxCarried : Math.min(maxCarried, (inSlot.getCount() + 1) / 2);
                    setCarried(slot.remove(take));
                    slot.setChanged();
                    return;
                }
            } else if (!carried.isEmpty() && slot.mayPlace(carried)) {
                int limit = slot.getMaxStackSize(carried);
                if (inSlot.isEmpty()) {
                    int put = button == 0 ? Math.min(carried.getCount(), limit) : 1;
                    ItemStack placed = carried.copy();
                    placed.setCount(put);
                    slot.set(placed);
                    carried.shrink(put);
                    return;
                } else if (ItemStack.isSameItemSameTags(inSlot, carried)) {
                    int room = limit - inSlot.getCount();
                    if (room > 0) {
                        int add = button == 0 ? Math.min(carried.getCount(), room) : 1;
                        inSlot.grow(add);
                        carried.shrink(add);
                        slot.setChanged();
                    }
                    return;
                } else if (inSlot.getCount() > inSlot.getMaxStackSize()) {
                    // 槽内数量超过游标能拿的上限时，禁止与不同物品直接互换导致超限游标
                    return;
                }
            }
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack snapshotCopy = stack.copy();
        int totalPackSlots = this.playerStartIndex;

        if (index < totalPackSlots) {
            // 从行囊（主槽 / 插件槽 / 挂扣槽）转移回玩家背包（严格遵守原版 maxStackSize 拆分）
            if (!moveOutToPlayer(stack, totalPackSlots, this.slots.size())) {
                return ItemStack.EMPTY;
            }
        } else {
            // 从玩家背包 Shift 点击：优先匹配插件槽 → 挂扣槽 → 主存储槽
            boolean moved = false;
            if (stack.getItem() instanceof ItemBackpackPlugin) {
                moved = moveIntoRange(stack, this.mainCount, this.mainCount + this.pluginCount);
            } else if (this.charmCount > 0 && BackpackData.canAcceptCharm(snapshot(this.charmBox), -1, stack)) {
                moved = moveIntoRange(stack, this.mainCount + this.pluginCount, this.playerStartIndex);
            }
            if (!moved) {
                if (BackpackData.isForbiddenInMain(stack) || !moveIntoRange(stack, 0, this.mainCount)) {
                    return ItemStack.EMPTY;
                }
            }
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return snapshotCopy;
    }

    private boolean moveIntoRange(ItemStack incoming, int startInclusive, int endExclusive) {
        boolean movedAny = false;
        // 1. 先合并已有同款槽位
        for (int i = startInclusive; i < endExclusive && !incoming.isEmpty(); i++) {
            Slot target = this.slots.get(i);
            ItemStack existing = target.getItem();
            if (!existing.isEmpty() && ItemStack.isSameItemSameTags(existing, incoming) && target.mayPlace(incoming)) {
                int limit = target.getMaxStackSize(incoming);
                if (existing.getCount() < limit) {
                    int add = Math.min(incoming.getCount(), limit - existing.getCount());
                    existing.grow(add);
                    incoming.shrink(add);
                    target.setChanged();
                    movedAny = true;
                }
            }
        }
        // 2. 再放入空槽位
        for (int i = startInclusive; i < endExclusive && !incoming.isEmpty(); i++) {
            Slot target = this.slots.get(i);
            if (!target.hasItem() && target.mayPlace(incoming)) {
                int limit = target.getMaxStackSize(incoming);
                int put = Math.min(incoming.getCount(), limit);
                ItemStack placed = incoming.copy();
                placed.setCount(put);
                target.set(placed);
                incoming.shrink(put);
                movedAny = true;
            }
        }
        return movedAny;
    }

    private boolean moveOutToPlayer(ItemStack source, int startInclusive, int endExclusive) {
        boolean movedAny = false;
        int vanillaLimit = Math.max(1, source.getMaxStackSize());
        if (vanillaLimit > 1) {
            for (int i = endExclusive - 1; i >= startInclusive && !source.isEmpty(); i--) {
                Slot target = this.slots.get(i);
                ItemStack existing = target.getItem();
                if (!existing.isEmpty() && ItemStack.isSameItemSameTags(existing, source) && target.mayPlace(source)) {
                    int limit = Math.min(target.getMaxStackSize(), vanillaLimit);
                    if (existing.getCount() < limit) {
                        int add = Math.min(source.getCount(), limit - existing.getCount());
                        existing.grow(add);
                        source.shrink(add);
                        target.setChanged();
                        movedAny = true;
                    }
                }
            }
        }
        for (int i = endExclusive - 1; i >= startInclusive && !source.isEmpty(); i--) {
            Slot target = this.slots.get(i);
            if (!target.hasItem() && target.mayPlace(source)) {
                int limit = Math.min(target.getMaxStackSize(), vanillaLimit);
                int put = Math.min(source.getCount(), limit);
                ItemStack placed = source.copy();
                placed.setCount(put);
                target.set(placed);
                source.shrink(put);
                movedAny = true;
            }
        }
        return movedAny;
    }
}
