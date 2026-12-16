package com.example.isekai_life.curios.sins;

import com.example.isekai_life.skill.TeamRules;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.damagesource.*;
import net.minecraftforge.fml.ModList;

public final class SinCombat {
    public static final ResourceKey<DamageType> SPIRIT=ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.tryParse("isekai_life:spirit"));
    public static boolean ally(Player p, LivingEntity t) {
        return TeamRules.isFriendly(p==t,p.isAlliedTo(t),t instanceof TamableAnimal pet && pet.isOwnedBy(p),
                TeamRules.isAlliedCompanion(p,t) || t instanceof net.minecraft.world.entity.npc.Npc ||
                t instanceof com.example.isekai_life.guild.npc.GuildReceptionistEntity ||
                t instanceof com.example.isekai_life.entity.MirageDecoyEntity);
    }
    public static boolean enemy(Player p, LivingEntity t) {
        return !ally(p,t) && (t instanceof net.minecraft.world.entity.monster.Enemy ||
                t instanceof Mob m && m.getTarget()==p || t instanceof Player q && p.canHarmPlayer(q)
                && p.getServer()!=null && p.getServer().isPvpAllowed() && !q.isCreative() && !q.isSpectator());
    }
    public static void spirit(Player p,LivingEntity t,float damage) {
        if (damage>0 && t.isAlive()) t.hurt(new DamageSource(t.level().registryAccess().registryOrThrow(
                Registries.DAMAGE_TYPE).getHolderOrThrow(SPIRIT),p),damage);
    }
    public static float posture(LivingEntity e) { return shield(e,null); }
    public static void posture(LivingEntity e,float n) { if (n>=0) shield(e,n); }
    private static float shield(LivingEntity e,Float set) {
        if (!ModList.get().isLoaded("epicfight")) return -1;
        try {
            Class<?> cap=Class.forName("yesman.epicfight.world.capabilities.EpicFightCapabilities");
            Class<?> type=Class.forName("yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch");
            var patch=cap.getMethod("getEntityPatch",Entity.class,Class.class).invoke(null,e,type);
            if (patch==null) return -1;
            if (set!=null) type.getMethod("setStunShield",float.class).invoke(patch,set);
            return (float)type.getMethod("getStunShield").invoke(patch);
        } catch (ReflectiveOperationException | LinkageError ignored) { return -1; }
    }
}
