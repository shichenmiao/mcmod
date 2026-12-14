package com.example.isekai_life.mixin.common;

import com.example.isekai_life.skill.TeamRules;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Vanilla checks this before applying the sweep impulse, earlier than LivingAttackEvent.
@Mixin(Entity.class)
public abstract class GuildAllianceMixin {
    @Inject(method="isAlliedTo(Lnet/minecraft/world/entity/Entity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void guildAlliance(Entity other,CallbackInfoReturnable<Boolean> result){
        if(TeamRules.isAlliedCompanion((Entity)(Object)this,other))result.setReturnValue(true);
    }
}
