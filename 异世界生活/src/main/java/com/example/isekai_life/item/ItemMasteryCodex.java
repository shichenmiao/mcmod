package com.example.isekai_life.item;

import com.example.isekai_life.skill.BossProgressionHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 职业秘典（{@code isekai_life:mastery_codex}）—— 绕过 Boss 流程拿终极技能的第二条路。
 *
 * <h2>为什么要有这件物品</h2>
 * 终局 16 个节点在整合包场景下要求 Boss 印记（{@code SkillUnlockRequirement}）。
 * 但「必须打 Boss」会挡住两类玩家：想练技能的、以及进度被别人推掉的多人档。
 * 秘典是替代入口：整合包作者可以把对应职业的秘典塞进 Boss 掉落、任务奖励或地牢箱，
 * 玩家拿到后右键即写入 {@code codexId} 印记，与打过 Boss 完全等价。
 *
 * <h2>NBT 设计：为什么用「一个 id 字符串」而不是每职业一个物品</h2>
 * 16 个终极节点分布在 6 个 Boss 上，按职业一刀切只需要 6~7 种秘典。若每种注册一个
 * RegistryObject，{@code ModItems} 里要堆一串几乎相同的类；而整合包作者还想「这本秘典
 * 只解锁某一条分支」时，就得再加物品。用一个物品 + {@code isekai:codex_id} NBT，
 * 变体是<b>数据</b>不是<b>代码</b>：掉落表里写 {@code createWithId} 出来的 stack 即可。
 *
 * <p><b>未设置 NBT 时默认 {@code codex_universal}</b>：这是「万能秘典」——可解锁<b>任意</b>终极
 * 技能（判定见 {@code SkillUnlockRequirement#isUnlocked}）。默认值刻意选最宽松的那个，
 * 因为 {@code /give isekai_life:mastery_codex} 是管理员最常用的给法，裸 give 出来必须是能用的，
 * 不能给一本「什么都没解锁的空书」。</p>
 *
 * <p>⚠ 坑：1.20.1 的 {@code Item#use} 返回 {@link InteractionResultHolder}&lt;ItemStack&gt;，
 * 不是 1.20.5+ 的 {@code InteractionResult}（与 {@code ItemIsekaiLedger} 同一个坑）。</p>
 */
public class ItemMasteryCodex extends Item {

    /** 印记 id 的 NBT 键。与 {@code BossProgressionHandler} 里的标记同名字符串，不另立一套。 */
    public static final String NBT_CODEX_ID = "isekai:codex_id";

    /** 未设置时的默认值：万能秘典。 */
    public static final String DEFAULT_CODEX_ID = "codex_universal";

    public ItemMasteryCodex(Properties properties) {
        super(properties);
    }

    /**
     * 右键使用：写入印记并消耗一本。
     *
     * <p>「已解锁就不消耗」是有意的：玩家手里可能攒了好几本同款秘典，或者先打 Boss 拿了印记
     * 再捡到秘典。此时右键只提示「已经会了」，把物品留在手上让他能卖掉/送队友，
     * 比静默吞掉一本更符合直觉（也避免「我明明解锁了怎么书没了」的错觉）。</p>
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            // 服务端才是唯一权威：客户端只负责摆手部动画，不写 NBT、不消耗。
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }

        String codexId = getCodexId(stack);
        boolean added = BossProgressionHandler.grantMark(serverPlayer, codexId);
        if (!added) {
            serverPlayer.displayClientMessage(
                    Component.translatable("isekai.codex.already_unlocked").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.success(stack);
        }

        // 创造模式不消耗：创造玩家拿它当「测试解锁器」用，消耗掉反而每次都要重新 /give。
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        player.displayClientMessage(
                Component.translatable("isekai.codex.unlocked", codexId).withStyle(ChatFormatting.LIGHT_PURPLE),
                false);
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String codexId = getCodexId(stack);
        tooltip.add(Component.translatable("isekai.codex.tooltip.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("isekai.codex.tooltip.id", codexId).withStyle(ChatFormatting.LIGHT_PURPLE));
        if (DEFAULT_CODEX_ID.equals(codexId)) {
            tooltip.add(Component.translatable("isekai.codex.tooltip.universal").withStyle(ChatFormatting.GOLD));
        }
    }

    /** 秘典一律带附魔光效：它是终局道具，在背包里要一眼能认出来。 */
    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    /**
     * 造一本「指定 id」的秘典，供掉落表 / 任务奖励 / 命令使用。
     *
     * <p>不改动入参 {@code item} 的注册对象，只往新 stack 上写 NBT——所以同一个
     * {@code mastery_codex} 物品能造出任意多种秘典，不需要注册变体。</p>
     */
    public static ItemStack createWithId(Item item, String codexId) {
        ItemStack stack = new ItemStack(item);
        if (codexId != null && !codexId.isEmpty()) {
            CompoundTag tag = stack.getOrCreateTag();
            tag.putString(NBT_CODEX_ID, codexId);
        }
        return stack;
    }

    /**
     * 读秘典 id；未设置（或写了个空串）时返回 {@link #DEFAULT_CODEX_ID}。
     *
     * <p>空串也要兜底：{@code createWithId(item, "")} 会跳过写入，而某些数据包作者会显式写空
     * 期望「默认」。两种来源都必须落到同一个默认值，否则会出现「这本书右键没反应」。</p>
     */
    public static String getCodexId(ItemStack stack) {
        if (stack == null || !stack.hasTag()) {
            return DEFAULT_CODEX_ID;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(NBT_CODEX_ID, CompoundTag.TAG_STRING)) {
            return DEFAULT_CODEX_ID;
        }
        String id = tag.getString(NBT_CODEX_ID);
        return id == null || id.isEmpty() ? DEFAULT_CODEX_ID : id;
    }
}
