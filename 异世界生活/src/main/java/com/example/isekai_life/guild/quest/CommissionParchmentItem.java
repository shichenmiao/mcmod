package com.example.isekai_life.guild.quest;

import com.example.isekai_life.guild.GuildLabels;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 委托羊皮纸：从公会委托板摘取后由玩家手持的实体委托凭证。
 *
 * <p>同一件物品承载所有委托卡：字段统一放在 ItemStack NBT 的
 * {@code isekai_commission} 复合标签里。物品本身只负责展示与服务端/客户端共用的读写；
 * 盖章、进度同步与结算判定都由 {@link GuildQuestManager} 与公会前台 NPC 驱动。</p>
 */
public class CommissionParchmentItem extends Item {

    /** ItemStack NBT 上的统一根键：委托卡字段全部收在这个 compound 内。 */
    public static final String NBT_KEY = "isekai_commission";

    public CommissionParchmentItem(Properties properties) {
        super(properties);
    }

    /**
     * 用服务端 orders 中的委托卡创建一张羊皮纸。
     *
     * @param orderKey 该委托在玩家 {@code orders} 复合标签里的键（数字编号字符串）
     * @param card     委托卡：id / rank / target / count / progress / reward / chisels / state
     */
    public static ItemStack create(String orderKey, CompoundTag card) {
        ItemStack stack = new ItemStack(ModItems.COMMISSION_PARCHMENT.get());
        CompoundTag tag = new CompoundTag();
        tag.putString("orderKey", orderKey == null ? "" : orderKey);
        tag.putString("id", card == null ? "" : card.getString("id"));
        tag.putString("rank", card == null ? "F" : card.getString("rank"));
        tag.putString("target", card == null ? "" : card.getString("target"));
        tag.putInt("count", card == null ? 0 : card.getInt("count"));
        tag.putInt("progress", card == null ? 0 : card.getInt("progress"));
        tag.putInt("reward", card == null ? 0 : card.getInt("reward"));
        tag.putInt("chisels", card == null ? 0 : card.getInt("chisels"));
        String state = card == null || !card.contains("state", 8) || card.getString("state").isEmpty()
                ? "UNREGISTERED" : card.getString("state");
        tag.putString("state", state);
        stack.getOrCreateTag().put(NBT_KEY, tag);
        return stack;
    }

    public static boolean hasCommission(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getTag() != null
                && stack.getTag().contains(NBT_KEY, CompoundTag.TAG_COMPOUND);
    }

    @Nullable
    private static CompoundTag commissionTag(ItemStack stack) {
        if (!hasCommission(stack)) {
            return null;
        }
        return stack.getTag().getCompound(NBT_KEY);
    }

    public static String getCommissionId(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? "" : tag.getString("id");
    }

    /** 委托标题：与物品名使用同一套本地化标签。 */
    public static String getTitle(ItemStack stack) {
        return GuildLabels.label(getCommissionId(stack));
    }

    public static String getRank(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? "" : tag.getString("rank");
    }

    public static String getTargetDisplayName(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? "" : resolveTargetName(tag.getString("target"));
    }

    public static int getProgress(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? 0 : tag.getInt("progress");
    }

    public static int getCount(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? 0 : tag.getInt("count");
    }

    public static int getReward(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? 0 : tag.getInt("reward");
    }

    public static int getChisels(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? 0 : tag.getInt("chisels");
    }

    public static String getOrderKey(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        return tag == null ? "" : tag.getString("orderKey");
    }

    public static String getState(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        if (tag == null) {
            return "UNREGISTERED";
        }
        String state = tag.getString("state");
        return state == null || state.isEmpty() ? "UNREGISTERED" : state;
    }

    public static boolean isStamped(ItemStack stack) {
        return "ACTIVE".equals(getState(stack));
    }

    public static boolean isCompleted(ItemStack stack) {
        if (!isStamped(stack)) {
            return false;
        }
        CompoundTag tag = commissionTag(stack);
        if (tag == null) {
            return false;
        }
        int count = tag.getInt("count");
        return count > 0 && tag.getInt("progress") >= count;
    }

    /**
     * 把服务端 orders 中最新的进度与状态写回羊皮纸。
     * 只覆盖服务端权威字段：progress / state / count / reward（以及 orderKey）。
     */
    public static void syncFromCard(ItemStack stack, String orderKey, CompoundTag card) {
        if (stack == null || stack.isEmpty() || card == null) {
            return;
        }
        CompoundTag tag;
        if (hasCommission(stack)) {
            tag = stack.getTag().getCompound(NBT_KEY);
        } else {
            tag = new CompoundTag();
            stack.getOrCreateTag().put(NBT_KEY, tag);
        }
        if (orderKey != null && !orderKey.isEmpty()) {
            tag.putString("orderKey", orderKey);
        }
        tag.putInt("progress", card.getInt("progress"));
        tag.putString("state", card.getString("state"));
        tag.putInt("count", card.getInt("count"));
        tag.putInt("reward", card.getInt("reward"));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!hasCommission(stack)) {
            if (!level.isClientSide) {
                player.sendSystemMessage(Component.literal("空白委托羊皮纸 · 请到公会委托板摘取委托"));
            }
            return InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.example.isekai_life.client.gui.ParchmentReadScreen.open(hand, stack));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public Component getName(ItemStack stack) {
        CompoundTag tag = commissionTag(stack);
        String id = tag == null ? "" : tag.getString("id");
        if (id == null || id.isEmpty()) {
            return super.getName(stack);
        }
        String prefix = isStamped(stack) ? "委托书（已盖章）· " : "委托羊皮纸 · ";
        return Component.literal(prefix + GuildLabels.label(id));
    }

    /** 已完成（可交付）的羊皮纸带附魔微光，背包里一眼可见。 */
    @Override
    public boolean isFoil(ItemStack stack) {
        return isCompleted(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag tag = commissionTag(stack);
        if (tag == null) {
            tooltip.add(Component.literal("空白委托羊皮纸 · 请到公会委托板摘取委托").withStyle(ChatFormatting.GRAY));
            return;
        }
        String rank = tag.getString("rank");
        String target = tag.getString("target");
        int progress = tag.getInt("progress");
        int count = tag.getInt("count");
        int reward = tag.getInt("reward");
        int chisels = tag.getInt("chisels");
        tooltip.add(Component.literal("评级 " + rank).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("目标 " + resolveTargetName(target) + "  " + progress + "/" + count)
                .withStyle(ChatFormatting.YELLOW));
        tooltip.add(Component.literal("赏金 " + reward + " 铜" + (chisels > 0 ? " + 刻凿×" + chisels : ""))
                .withStyle(ChatFormatting.GREEN));
        if (!isStamped(stack)) {
            tooltip.add(Component.literal("未登记 · 请手持交予公会前台莉雅盖章").withStyle(ChatFormatting.GRAY));
        } else if (isCompleted(stack)) {
            tooltip.add(Component.literal("已完成 · 请手持交回公会前台莉雅结算").withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.literal("已盖章 · 进行中").withStyle(ChatFormatting.GRAY));
        }
    }

    /** 将目标注册名（如 minecraft:wheat、minecraft:zombie）解析为本地化显示名。 */
    private static String resolveTargetName(String target) {
        if (target == null || target.isEmpty()) {
            return "";
        }
        ResourceLocation rl = ResourceLocation.tryParse(target);
        if (rl != null) {
            Item item = ForgeRegistries.ITEMS.getValue(rl);
            if (item != null && item != Items.AIR) {
                return item.getDescription().getString();
            }
            EntityType<?> entityType = ForgeRegistries.ENTITY_TYPES.getValue(rl);
            if (entityType != null) {
                return entityType.getDescription().getString();
            }
        }
        return GuildLabels.label(target);
    }
}
