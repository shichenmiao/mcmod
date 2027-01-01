package com.hm.nunchaku;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

final class Rhythm {
    private static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
        Nunchaku.id("beat"), () -> "2", "2"::equals, "2"::equals);
    // Integrated client and server use distinct entity instances and threads.
    static final Map<LivingEntity, Beat> beats = Collections.synchronizedMap(new WeakHashMap<>());
    record Sync(int entity, int stacks, int target, int duration, int verdict) {}

    static void register() {
        NET.messageBuilder(Sync.class, 0, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((s,b) -> {
                b.writeVarInt(s.entity);
                b.writeByte(s.stacks);
                b.writeVarInt(s.target);
                b.writeVarInt(s.duration);
                b.writeByte(s.verdict);
            })
            .decoder(b -> new Sync(b.readVarInt(), b.readByte(), b.readVarInt(), b.readVarInt(), b.readByte()))
            .consumerMainThread((s,ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> Client.receive(s))).add();
        MinecraftForge.EVENT_BUS.addListener(Rhythm::tick);
    }

    static boolean holding(LivingEntity p) {
        return p.isAlive() && p.getMainHandItem().is(Nunchaku.IRON.get());
    }

    static void start(ServerPlayer p, float rate) {
        long now = p.level().getGameTime();
        Beat previous = beats.get(p);
        Beat next = Beat.swing(previous != null && !previous.expired(now) ? previous : null, now, rate);
        beats.put(p, next);
        NET.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
            new Sync(p.getId(), next.stacks(), next.target(), next.duration(), next.verdict()));
    }

    static float bonus(LivingEntity p) {
        Beat b = beats.get(p);
        return b != null && holding(p) && !b.expired(p.level().getGameTime()) ? b.bonus() : 0;
    }

    private static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Player p = e.player;
        Beat b = beats.get(p);
        if (b != null && (!holding(p) || b.expired(p.level().getGameTime()))) beats.remove(p);
    }
}
