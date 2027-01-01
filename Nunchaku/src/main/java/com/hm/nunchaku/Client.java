package com.hm.nunchaku;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mod.EventBusSubscriber(modid=Nunchaku.ID, value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class Client {
    static void receive(Rhythm.Sync s) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(s.entity()) instanceof LivingEntity p)
            Rhythm.beats.put(p, new Beat(level.getGameTime(), s.stacks(), s.target(), s.duration(), s.verdict()));
    }

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(Nunchaku.IRON.get(), Nunchaku.id("extension"),
            (stack,level,p,seed) -> {
                if (p == null || p.getMainHandItem() != stack) return 0;
                LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(p, LivingEntityPatch.class);
                if (patch == null || patch.getAnimator() == null) return 0;
                var animPlayer = patch.getAnimator().getPlayerFor(null);
                if (animPlayer == null || animPlayer.isEnd()) return 0;
                if (!(animPlayer.getRealAnimation().get() instanceof Swing swing)) return 0;
                float cur = animPlayer.getElapsedTime();
                float prev = animPlayer.getPrevElapsedTime();
                if (prev > cur || prev < 0f) prev = cur;
                float elapsed = Mth.lerp(Minecraft.getInstance().getFrameTime(), prev, cur);
                float t = elapsed / Math.max(0.01f, swing.getTotalTime());
                if (t < .06f || t > .85f) return 0;
                return t < .15f || t > .70f ? .25f : t < .23f || t > .57f ? .5f :
                    t < .31f || t > .49f ? .75f : 1f;
            }));
    }

    @SubscribeEvent public static void hud(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("rhythm", (gui,g,partial,w,h) -> {
            var mc = Minecraft.getInstance();
            var p = mc.player;
            if (mc.options.hideGui || p == null || !Rhythm.holding(p)) return;
            Beat b = Rhythm.beats.get(p);
            if (b == null) return;
            int x = w/2 - 45, y = h/2 + 25;
            float age = p.level().getGameTime() - b.start() + partial;
            float dur = Math.max(1f, b.duration());
            float scale = 90f / dur;
            int pos = x + Mth.clamp(Math.round(age * scale), 0, 89);
            int winStart = x + Mth.clamp(Math.round((b.target() - Beat.VISUAL_WINDOW) * scale), 0, 90);
            int winEnd = x + Mth.clamp(Math.round((b.target() + Beat.VISUAL_WINDOW) * scale), 0, 90);
            int winCenter = x + Mth.clamp(Math.round(b.target() * scale), 0, 89);
            boolean open = age >= b.target() - Beat.VISUAL_WINDOW && age <= b.target() + Beat.VISUAL_WINDOW;
            boolean missed = age > b.target() + Beat.LATE_WINDOW;
            g.fill(x-2,y-2,x+92,y+6,0xc511151c);
            g.fill(x,y,pos,y+4,0xff597788);
            g.fill(winStart, y, Math.max(winStart+2, winEnd), y+4, open ? 0xff89ffe2 : 0xff268573);
            g.fill(winCenter, y, winCenter+1, y+4, open ? 0xffffffff : 0xaa9ef5e2);
            g.fill(pos-1,y-1,pos+1,y+5,0xffffedb2);
            for (int i=0;i<Beat.MAX;i++)
                g.fill(x+i*8,y+8,x+i*8+6,y+11,i<b.stacks()?0xffffc35b:0xaa393b45);
            String key = open ? "now" : missed ? "late" :
                switch(b.verdict()) { case -1 -> "early"; case 1 -> "good"; case 2 -> "late"; default -> "start"; };
            int color = open ? 0x89ffe2 : missed ? 0xff7b7b :
                switch(b.verdict()) { case 1 -> 0x7dff9b; case -1, 2 -> 0xff9a6b; default -> 0xffedb2; };
            g.drawString(mc.font, Component.translatable("beat.efnunchaku."+key), x+44,y+6, color);
        });
    }
}
