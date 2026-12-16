package com.example.isekai_life.guild.artisan;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

public class ArtisanOrderSavedData extends SavedData {
    private final CompoundTag orders;
    public ArtisanOrderSavedData(CompoundTag data){orders=data;}
    public static ArtisanOrderSavedData get(ServerPlayer p){
        return p.server.overworld().getDataStorage().computeIfAbsent(ArtisanOrderSavedData::new,
                ()->new ArtisanOrderSavedData(new CompoundTag()),"isekai_artisan_orders");
    }
    public CompoundTag order(ServerPlayer p){return orders.getCompound(p.getStringUUID()).copy();}
    public void replace(ServerPlayer p,CompoundTag order){
        if (order.isEmpty()) orders.remove(p.getStringUUID()); else orders.put(p.getStringUUID(),order.copy());
        setDirty();
    }
    public CompoundTag save(CompoundTag out){return out.merge(orders);}
}
