package com.example.isekai_life.network;

import com.example.isekai_life.client.render.CalamityDaggerFxManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

public record CalamityDaggerFxPacket(int casterEntityId, ItemStack daggerStack, int hoverTicks,
                                     List<Target> targets) {
    public record Target(int targetEntityId, double fallbackX, double fallbackY, double fallbackZ,
                         int flightTicks, float arcSign) {}

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(casterEntityId);
        buf.writeItem(daggerStack);
        buf.writeVarInt(hoverTicks);
        buf.writeCollection(targets, (b, t) -> {
            b.writeVarInt(t.targetEntityId());
            b.writeDouble(t.fallbackX());
            b.writeDouble(t.fallbackY());
            b.writeDouble(t.fallbackZ());
            b.writeVarInt(t.flightTicks());
            b.writeFloat(t.arcSign());
        });
    }

    public static CalamityDaggerFxPacket decode(FriendlyByteBuf buf) {
        return new CalamityDaggerFxPacket(buf.readVarInt(), buf.readItem(), buf.readVarInt(),
                buf.readList(b -> new Target(b.readVarInt(), b.readDouble(), b.readDouble(),
                        b.readDouble(), b.readVarInt(), b.readFloat())));
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> CalamityDaggerFxManager.start(this)));
        ctx.setPacketHandled(true);
    }
}
