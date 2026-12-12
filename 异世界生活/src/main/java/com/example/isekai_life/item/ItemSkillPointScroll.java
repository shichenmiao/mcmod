package com.example.isekai_life.item;

import com.example.isekai_life.Config;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 「技能点卷轴」：右键消耗 1 个，技能树点 +{@code skillPointPerScroll}（默认 1）。
 *
 * <h2>为什么做成物品而不是「升级自动给点」</h2>
 * 技能点的获取途径还没定稿。先给一个实物：它可以被 JEI 搜到、被任务/战利品表引用、
 * 被服主直接发放，后续再往它上面挂「怎么获得」的规则，不用改使用逻辑。
 *
 * <h2>创造模式不消耗</h2>
 * 和原版药水/食物一致：创造模式下使用不扣物品，方便服主现场发点。
 */
public class ItemSkillPointScroll extends Item {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/skill-scroll");

    public ItemSkillPointScroll(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            // 客户端只负责摆动手，真正加点在服务端
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.pass(stack);
        }
        SkillTreeData.ensureDefaults(serverPlayer);
        int gain = Config.SKILL_POINT_PER_SCROLL.get();
        int before = SkillTreeData.points(serverPlayer);
        SkillTreeData.setPoints(serverPlayer, before + gain);
        if (!serverPlayer.getAbilities().instabuild) {
            stack.shrink(1);
        }
        serverPlayer.displayClientMessage(
                Component.translatable("isekai.message.skill_scroll_used", gain), true);
        LOGGER.info("[skill] 技能点卷轴 player={} 技能点 {}->{}",
                serverPlayer.getGameProfile().getName(), before, before + gain);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("isekai.item.skill_point_scroll.tooltip",
                Config.SKILL_POINT_PER_SCROLL.get()).withStyle(ChatFormatting.GRAY));
    }
}
