package com.example.isekai_life.backpack;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.curios.CuriosSlotRegistry;
import com.example.isekai_life.inventory.BackpackMenu;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.weaver.WeaverStamp;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 异世界行囊物品本体（10 款规格共用）。
 *
 * <h2>佩戴口径</h2>
 * <ul>
 *   <li>安装 Curios 时：读取独立 {@code pack} 行囊槽中的行囊；</li>
 *   <li>未装 Curios 时：按副手 → 快捷栏（0~8）→ 主物品栏（9~35）查找第一只行囊作为生效行囊；</li>
 *   <li>手持任意行囊右键也可直接打开该行囊（界面内自动锁定该物品栏槽位，禁止自我塞入或丢弃）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ItemBackpack extends Item {

    private final BackpackKind kind;

    public ItemBackpack(BackpackKind kind) {
        super(new Properties()
                .stacksTo(1)
                .fireResistant()
                .rarity(rarityFor(kind)));
        this.kind = kind;
    }

    private static Rarity rarityFor(BackpackKind kind) {
        return switch (kind.tier()) {
            case 1 -> Rarity.COMMON;
            case 2 -> Rarity.UNCOMMON;
            case 3 -> Rarity.RARE;
            default -> Rarity.EPIC;
        };
    }

    public BackpackKind kind() {
        return this.kind;
    }

    /** 查询玩家当前生效的已装备行囊（Curios {@code pack} 槽优先，无 Curios 时回退物品栏扫描）。 */
    public static ItemStack equipped(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        if (ModList.get().isLoaded("curios")) {
            return CuriosSlotRegistry.findPack(player);
        }
        if (player.getOffhandItem().getItem() instanceof ItemBackpack) {
            return player.getOffhandItem();
        }
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            ItemStack s = player.getInventory().items.get(i);
            if (s.getItem() instanceof ItemBackpack) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            int origin = hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : 40;
            open(sp, origin);
        }
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    /**
     * 打开行囊界面。
     *
     * @param player 服务端玩家
     * @param origin {@code -1} 表示通过快捷键打开已佩戴行囊；{@code 0..35} 为主背包槽；{@code 40} 为副手
     */
    public static void open(ServerPlayer player, int origin) {
        if (!player.isAlive() || player.isSpectator()) return;
        ItemStack bag = resolveBag(player, origin);
        if (bag.isEmpty() || !(bag.getItem() instanceof ItemBackpack)) {
            if (origin < 0) {
                player.displayClientMessage(Component.translatable("isekai.backpack.msg.none_equipped"), true);
            }
            return;
        }
        boolean profActive = BackpackRules.isProfessionPassiveActive(
                BackpackData.kindOf(bag), com.example.isekai_life.profession.ProfessionData.profession(player));
        NetworkHooks.openScreen(
                player,
                new SimpleMenuProvider(
                        (id, inv, user) -> new BackpackMenu(id, inv, origin, bag, profActive),
                        bag.getHoverName()
                ),
                buf -> {
                    buf.writeInt(origin);
                    buf.writeItem(bag);
                    buf.writeBoolean(profActive);
                }
        );
    }

    public static ItemStack resolveBag(Player player, int origin) {
        if (origin < 0) {
            return equipped(player);
        }
        if (origin == 40) {
            return player.getOffhandItem();
        }
        if (origin >= 0 && origin < player.getInventory().items.size()) {
            return player.getInventory().items.get(origin);
        }
        return ItemStack.EMPTY;
    }

    /** 防爆与防销毁保护：矿工勘探工程包或挂载了【羽落缓降扣】的行囊掉落物免疫爆炸、岩浆与仙人掌。 */
    public static boolean isProtectedDrop(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ItemBackpack bp)) {
            return false;
        }
        return bp.kind() == BackpackKind.MINER || BackpackData.hasCharm(stack, BackpackCharmType.FEATHER_CLASP);
    }

    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        event.getAffectedEntities().removeIf(entity ->
                entity instanceof ItemEntity drop && isProtectedDrop(drop.getItem()));
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof ItemEntity drop && isProtectedDrop(drop.getItem())) {
            drop.setInvulnerable(true);
        }
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (isProtectedDrop(stack)) {
            if (!entity.isInvulnerable()) {
                entity.setInvulnerable(true);
            }
            if (entity.isInLava()) {
                entity.setDeltaMovement(entity.getDeltaMovement().x * 0.9D,
                        Math.max(0.08D, entity.getDeltaMovement().y + 0.04D),
                        entity.getDeltaMovement().z * 0.9D);
            }
        }
        return false;
    }

    @Override
    public boolean canFitInsideContainerItems() {
        // 原版潜影盒与收纳袋通用钩子：返回 false 禁止塞入原版收纳袋/潜影盒
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        NonNullList<ItemStack> main = BackpackData.readMain(stack);
        int occupied = 0;
        for (ItemStack s : main) {
            if (!s.isEmpty()) {
                occupied++;
            }
        }
        lines.add(Component.translatable("isekai.backpack.tooltip.spec",
                        occupied, this.kind.mainSlots(), this.kind.pluginSlots(), this.kind.charmSlots())
                .withStyle(ChatFormatting.GOLD));

        Profession prof = this.kind.profession();
        if (prof != null) {
            lines.add(Component.translatable("isekai.backpack.tooltip.profession", prof.displayName())
                    .withStyle(ChatFormatting.AQUA));
        }
        if (this.kind == BackpackKind.RUNESMITH) {
            lines.add(Component.translatable("isekai.backpack.tooltip.stored_xp",
                            BackpackData.storedXp(stack), BackpackRules.MAX_STORED_XP)
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        } else if (this.kind == BackpackKind.WEAVER) {
            lines.add(Component.translatable("isekai.backpack.tooltip.source_buffer",
                            BackpackData.sourceBuffer(stack), BackpackRules.MAX_WEAVER_SOURCE_BUFFER)
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        WeaverStamp.appendTooltip(stack, lines);
    }
}
