package com.example.isekai_life.guild.facility;
import com.example.isekai_life.guild.*;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.registry.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;

import com.example.isekai_life.guild.slot.HallSlotManager;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.TickEvent;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.center;

@Mod.EventBusSubscriber(modid="isekai_life")
public class TrainingDojo {
    public static void registerFeedback(){
        try{
            var type=Class.forName("com.hm.efperfectblock.PerfectActionEvent").asSubclass(net.minecraftforge.eventbus.api.Event.class);
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL,false,type,TrainingDojo::feedback);
        }catch(ClassNotFoundException|LinkageError ignored){}
    }
    private static void feedback(net.minecraftforge.eventbus.api.Event event){
        try{
            var cls=event.getClass();
            var source=(net.minecraft.world.damagesource.DamageSource)cls.getMethod("getDamageSource").invoke(event);
            if(source==null||source.getEntity()==null||!source.getEntity().getTags().contains("isekai_spar"))return;
            var p=(ServerPlayer)cls.getMethod("getPlayer").invoke(event);
            int elapsed=((Number)cls.getMethod("getElapsedTicks").invoke(event)).intValue();
            String type=cls.getMethod("getType").invoke(event).toString();
            boolean batto=StackWalker.getInstance().walk(frames->frames.anyMatch(f->f.getClassName().equals("com.hm.tachiaddon.compat.BattoParry")));
            String label=batto?"居合弹反":type.contains("DODGE")?"完美闪避":"精准格挡";
            cls.getMethod("setFeedbackEnabled",boolean.class).invoke(event,false);
            p.displayClientMessage(Component.literal(label+(elapsed==0?" · 完美命中！":" · 提前 "+elapsed+" ticks")),true);
        }catch(ReflectiveOperationException ignored){}
    }
    public static void start(ServerPlayer p,CompoundTag h){
        int slot=HallSlotManager.slot(h,"training_dojo");
        require(slot>0,"需要演武场");
        var pos=center(h,slot).above();
        require(p.blockPosition().closerThan(pos,6),"请进入演武场");
        var l=p.serverLevel();
        for(var stand:l.getEntitiesOfClass(ArmorStand.class,new net.minecraft.world.phys.AABB(pos).inflate(5)))
            if(stand.getTags().contains("isekai_spar"))stand.discard();
        var dummy=new ArmorStand(l,pos.getX()+.5,pos.getY(),pos.getZ()+.5);
        dummy.addTag("isekai_spar");
        dummy.setCustomName(Component.literal("演武木桩 · 60 秒"));
        dummy.setCustomNameVisible(true);
        dummy.setInvulnerable(true);
        dummy.setNoGravity(true);
        dummy.getPersistentData().putLong("end",l.getGameTime()+1200);
        l.addFreshEntity(dummy);
    }
    @SubscribeEvent public static void hit(net.minecraftforge.event.entity.player.AttackEntityEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!(e.getTarget() instanceof ArmorStand stand)||!stand.getTags().contains("isekai_spar"))return;
        e.setCanceled(true);
        var score=child(person(p),"dojo");
        long now=p.level().getGameTime();
        if(score.getLong("hit")==now)return;
        if(now-score.getLong("hit")>60){score.putLong("start",now);score.putDouble("damage",0);}
        score.putLong("hit",now);
        float f=p.getAttackStrengthScale(.5f);
        double damage=p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)*(.2+.8*f*f);
        score.putDouble("damage",score.getDouble("damage")+damage);
        p.resetAttackStrengthTicker();
        p.displayClientMessage(Component.literal(String.format(Locale.ROOT,"预估 DPS %.1f",score.getDouble("damage")*20/Math.max(20,now-score.getLong("start")))),true);
    }
    @SubscribeEvent public static void timed(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent e){
        if(!(e.getEntity() instanceof ArmorStand stand)||!(stand.level() instanceof ServerLevel l)||!stand.getTags().contains("isekai_spar"))return;
        long left=stand.getPersistentData().getLong("end")-l.getGameTime();
        if(left<=0){stand.discard();return;}
        if(left%60==15)stand.playSound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HAT.value(),1,1);
        if(left%60==0){
            stand.playSound(net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,1,1);
            for(var p:l.players())if(p.distanceTo(stand)<2.5&&p.getHealth()>4)
                p.hurt(l.damageSources().mobAttack(stand),1);
        }
    }
}
