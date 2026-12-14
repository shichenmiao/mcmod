package com.example.isekai_life.mixin.common;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.hollingsworth.arsnouveau.common.block.tile.ScribesTile",remap=false)
public abstract class GuildScribeMixin {
    @Inject(method="setRecipe",at=@At("RETURN"),require=0)
    private void guildOwner(@Coerce Object recipe,Player player,CallbackInfo ci){
        if(player instanceof ServerPlayer p&&recipe!=null){
            var tile=(BlockEntity)(Object)this;
            tile.getPersistentData().putUUID("isekai:scribe",p.getUUID());
        }
    }
    @Inject(method="tick",at=@At(value="FIELD",target="Lcom/hollingsworth/arsnouveau/common/block/tile/ScribesTile;recipe:Lcom/hollingsworth/arsnouveau/common/crafting/recipes/GlyphRecipe;",opcode=181,ordinal=2),require=0)
    private void guildRefund(CallbackInfo ci){
        com.example.isekai_life.guild.merchant.GuildServices.inscribed((BlockEntity)(Object)this);
    }
}
