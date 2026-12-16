package com.example.isekai_life.cooking;

import com.example.isekai_life.profession.ChefTalent;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 野战盛宴箱：长按 3 秒（60 tick，BOW 动画）在玩家前方地面布置蛋糕宴席，
 * 并登记到 {@link ChefFeastSavedData}。消耗 1 个补给箱。
 */
public class ItemFieldFeastCrate extends Item {

    public ItemFieldFeastCrate(Properties properties) {
        super(properties);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 60;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player) || !(level instanceof ServerLevel serverLevel)) {
            return stack;
        }
        BlockPos target = findPlacement(serverLevel, player);
        if (target == null) {
            player.displayClientMessage(Component.literal("前方没有可放置宴席的空位"), true);
            return stack;
        }
        serverLevel.setBlock(target, Blocks.CAKE.defaultBlockState(), 3);

        ChefStamp.Stamp stamp = ChefStamp.read(stack);
        boolean chef = ProfessionData.has(player, Profession.CHEF);
        Set<String> talents = ProfessionTalentData.learned(player);
        UUID chefUuid = stamp != null ? stamp.chefUuid() : player.getUUID();
        String chefName = stamp != null ? stamp.chefName() : player.getGameProfile().getName();
        int chefLevel = stamp != null ? stamp.chefLevel() : (chef ? ProfessionData.level(player) : 1);
        int feastLevel = stamp != null ? stamp.feastLevel() : ChefFeastHandler.feastLevelFor(chefLevel);
        boolean sameChef = chef && (stamp == null || stamp.chefUuid().equals(player.getUUID()));
        boolean slowBraise = sameChef && talents.contains(ChefTalent.SLOW_BRAISE.id());
        boolean grandFeast = sameChef && talents.contains(ChefTalent.GRAND_FEAST.id());
        ChefFeastSavedData.get(serverLevel).putFeast(target, new ChefFeastSavedData.FeastEntry(
                chefUuid, chefName, chefLevel, feastLevel, grandFeast, slowBraise, new HashSet<>()));

        player.displayClientMessage(Component.literal("已在身前布置宴席（盛宴等级 " + feastLevel + "）"), true);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return stack;
    }

    private static BlockPos findPlacement(ServerLevel level, ServerPlayer player) {
        BlockPos base = player.blockPosition().relative(player.getDirection());
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos pos = base.offset(0, dy, 0);
            if (level.isEmptyBlock(pos) && !level.isEmptyBlock(pos.below())) {
                return pos;
            }
        }
        return null;
    }
}
