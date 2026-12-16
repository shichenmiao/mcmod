package com.example.isekai_life.mixin.common;

import com.example.isekai_life.profession.MinerProspectingService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class PrecisionMiningMixin {
    @Shadow @Final protected ServerPlayer player;
    @Unique private BlockPos isekai$marked;

    @Inject(method="destroyBlock",at=@At("HEAD"),require=1)
    private void isekai$check(BlockPos pos,CallbackInfoReturnable<Boolean> ci) {
        isekai$marked=MinerProspectingService.precise(player,pos)?pos.immutable():null;
    }
    @Redirect(method="destroyBlock",at=@At(value="INVOKE",target="Lnet/minecraft/world/item/ItemStack;mineBlock(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)V"),require=1)
    private void isekai$mine(ItemStack tool,Level level,BlockState state,BlockPos pos,Player p) {
        if (!pos.equals(isekai$marked)) tool.mineBlock(level,state,pos,p);
    }
    @Inject(method="destroyBlock",at=@At("RETURN"),require=1)
    private void isekai$finish(BlockPos pos,CallbackInfoReturnable<Boolean> ci) {
        if (pos.equals(isekai$marked) && ci.getReturnValueZ()
                && !com.example.isekai_life.miner.MinerEvents.isOre(player.level().getBlockState(pos)))
            MinerProspectingService.reward(player,pos);
        isekai$marked=null;
    }
}
