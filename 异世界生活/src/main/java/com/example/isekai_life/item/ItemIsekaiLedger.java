package com.example.isekai_life.item;

import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.OpenOathScreenPacket;
import com.example.isekai_life.network.OpenProfessionScreenPacket;
import com.example.isekai_life.profession.ProfessionHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 「冒险者凭证」——玩家在整合包里发现这套系统的唯一入口。
 *
 * <p>做成物品而不是只给命令，理由有三条，而且都不是「好看」：</p>
 * <ol>
 *   <li><b>JEI / REI 可搜</b>：整合包玩家查东西的第一反应是搜 JEI，不是翻 wiki。</li>
 *   <li><b>FTB Quests / 任务系统能按 item id 识别</b>，命令做不到。</li>
 *   <li><b>零键位冲突</b>：这个整合包装了 60 多个模组，任何自定义键位都有概率撞车。</li>
 * </ol>
 *
 * <p>物品本身无耐久、不可堆叠、右键只发一个开屏包——真正的逻辑全在服务端命令层。</p>
 *
 * <p>⚠ 坑：1.20.1 的 {@code Item#use} 返回的是 {@link InteractionResultHolder}&lt;ItemStack&gt;，
 * <b>不是</b> {@code InteractionResult}。后者是 1.20.5+ 才改的签名，照着新版本写会得到
 * 「返回类型不兼容，方法不会覆盖超类型」的编译错误。</p>
 */
public class ItemIsekaiLedger extends Item {

    public ItemIsekaiLedger(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        openLedger(level, player);
        // sidedSuccess：客户端走 SUCCESS（会摆动手），服务端走 PASS，避免服务端重复处理
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /**
     * 对着方块右键也要能翻开冒险者凭证。
     *
     * <p>⚠ 坑（本轮真机实测踩到）：只覆盖 {@link #use} 的话，玩家对着方块右键走的是
     * {@code useOn}，而 {@code Item#useOn} 的默认实现<b>不会</b>回调 {@code use}。
     * 表现是「冒险者凭证在手上，对着地面右键毫无反应」，对着空气反而能开——
     * 而玩家九成会先对着方块右键。所以这条必须显式接上，不然界面等于打不开。</p>
     */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        openLedger(context.getLevel(), player);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    /**
     * 只有服务端发包；客户端收到 {@code OpenOathScreenPacket} 后自己开界面。
     *
     * <p>潜行右键 = 直接翻到「副职业」页：炼药师整天在炼药锅边上，让他每次先开职业页
     * 再点右上角，属于纯粹的摩擦。两个入口共用同一个「谁开屏由服务端决定」的规则，
     * 客户端不自己 new Screen，这样将来加权限/条件时只改服务端。</p>
     */
    private static void openLedger(Level level, Player player) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            com.example.isekai_life.guild.currency.IsekaiCurrency.sync(serverPlayer,0);
            com.example.isekai_life.network.SyncProfilePacket.send(serverPlayer);
            if (player.isShiftKeyDown()) {
                // 顺手把副职业状态推一遍，保证翻到的页面是最新的（不依赖上一次登录时的同步）
                ProfessionHandler.syncNow(serverPlayer);
                NetworkHandler.sendToPlayer(serverPlayer, new OpenProfessionScreenPacket());
                return;
            }
            NetworkHandler.sendToPlayer(serverPlayer, new OpenOathScreenPacket());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if(level!=null&&level.isClientSide)com.example.isekai_life.client.WalletView.tooltip(tooltip);
        tooltip.add(Component.translatable("isekai.item.ledger.tooltip.use")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("isekai.item.ledger.tooltip.profession")
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("isekai.item.ledger.tooltip.points")
                .withStyle(ChatFormatting.DARK_RED));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
