package com.example.isekai_sins.curios.sins;

import com.example.isekai_life.curios.sins.CuriosLookup;

import com.example.isekai_sins.IsekaiSins;

import com.example.isekai_sins.network.*;
import com.example.isekai_sins.registry.SinItems;
import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID)
public final class TrueDelusionHandler {
    private record Snapshot(Vec3 pos,float hp,float posture,List<MobEffectInstance> effects) {
        Snapshot(LivingEntity e) {
            this(e.position(),e.getHealth(),SinCombat.posture(e),
                    e.getActiveEffects().stream().map(MobEffectInstance::new).toList());
        }
        void restore(LivingEntity e,float health) {
            if (e.level().hasChunkAt(net.minecraft.core.BlockPos.containing(pos))
                    && e.level().noCollision(e,e.getBoundingBox().move(pos.subtract(e.position()))))
                e.teleportTo(pos.x,pos.y,pos.z);
            e.setDeltaMovement(Vec3.ZERO);
            e.fallDistance=0;
            e.removeAllEffects();
            effects.forEach(f->e.addEffect(new MobEffectInstance(f)));
            e.setHealth(health);
            SinCombat.posture(e,posture);
        }
    }
    private static final class Dream {
        final ServerLevel level;
        final Snapshot self;
        final long end;
        boolean shared;
        final Map<UUID,Snapshot> targets=new HashMap<>();
        final Map<UUID,Float> damage=new HashMap<>();
        boolean wounded;
        Dream(ServerPlayer p) {
            level=p.serverLevel();
            self=new Snapshot(p);
            end=level.getGameTime()+100;
            shared=!p.server.isSingleplayer() || p.server.getPlayerCount()>1;
            for (var t:level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(24),e->SinCombat.enemy(p,e)))
                targets.put(t.getUUID(),new Snapshot(t));
        }
    }
    private static final Map<UUID,Dream> DREAMS=new HashMap<>();
    private static final String CD="isekai:dream_ready";
    private static boolean worn(ServerPlayer p) { return CuriosLookup.isWearing(p,SinItems.TRUE_DELUSION.get()); }
    public static void activate(ServerPlayer p) {
        if (!worn(p)) return;
        if (DREAMS.containsKey(p.getUUID())) { finish(p,true); return; }
        long now=p.serverLevel().getGameTime();
        if (now<p.getPersistentData().getLong(CD)) return;
        p.getPersistentData().putLong(CD,now+840);
        DREAMS.put(p.getUUID(),new Dream(p));
        visual(p,100);
    }
    private static void visual(ServerPlayer p,int ticks) {
        if (!(p instanceof net.minecraftforge.common.util.FakePlayer))
            SinNetworkHandler.sendToPlayer(p,new DelusionScreenEffectPacket(ticks));
    }
    public static boolean incoming(ServerPlayer p,float amount) {
        var d=DREAMS.get(p.getUUID());
        if (d==null || d.level!=p.level() || !worn(p)) return false;
        d.wounded=true;
        if (amount<p.getHealth()) return false;
        finish(p,true);
        return true;
    }
    public static void record(ServerPlayer p,LivingEntity t,float amount) {
        var d=DREAMS.get(p.getUUID());
        if (d==null || d.level!=t.level() || amount<=0) return;
        d.targets.computeIfAbsent(t.getUUID(),k->new Snapshot(t));
        d.damage.merge(t.getUUID(),amount,Float::sum);
    }
    public static float refunded(float start,float current,float own) {
        return Math.max(current,Math.min(start,current+own));
    }
    private static void finish(ServerPlayer p,boolean reverse) {
        var d=DREAMS.remove(p.getUUID());
        if (d==null) return;
        visual(p,0);
        if (d.level!=p.level() || !p.isAlive() || !worn(p)) return;
        if (reverse) d.self.restore(p,d.self.hp);
        boolean solo=!d.shared && p.server.getPlayerCount()<=1;
        if (reverse && solo) {
            // Also restore hostile mobs that engaged the caster but took no damage.
            for (var entry:d.targets.entrySet()) {
                if (d.level.getEntity(entry.getKey()) instanceof LivingEntity t && t.isAlive() &&
                        (d.damage.containsKey(entry.getKey()) || t instanceof net.minecraft.world.entity.Mob mob && mob.getTarget()==p))
                    entry.getValue().restore(t,entry.getValue().hp);
            }
            return;
        }
        for (var entry:d.damage.entrySet()) {
            if (!(d.level.getEntity(entry.getKey()) instanceof LivingEntity t) || !t.isAlive()) continue;
            var before=d.targets.get(entry.getKey());
            if (reverse) {
                t.setHealth(refunded(before.hp,t.getHealth(),entry.getValue()));
            } else if (!d.wounded) SinCombat.spirit(p,t,.25f*entry.getValue());
        }
    }
    public static void triggerCatFate(ServerPlayer p) {
        if (p.getPersistentData().getLong(CD)>p.serverLevel().getGameTime()) {
            NineLivesCatTailHandler.protect(p,100);
            visual(p,100);
        }
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        var d=DREAMS.get(p.getUUID());
        if (d!=null && p.server.getPlayerCount()>1) d.shared=true;
        if (d!=null && (d.level!=p.level() || !p.isAlive() || !worn(p) || d.end<=d.level.getGameTime())) finish(p,false);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { DREAMS.remove(e.getEntity().getUUID()); }
    @SubscribeEvent public static void clone(PlayerEvent.Clone e) { DREAMS.remove(e.getEntity().getUUID()); }
}
