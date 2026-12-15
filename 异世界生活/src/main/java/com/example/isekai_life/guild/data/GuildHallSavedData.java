package com.example.isekai_life.guild.data;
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

import net.minecraft.world.level.saveddata.SavedData;

public final class GuildHallSavedData extends SavedData {
    public final CompoundTag halls;
    private GuildHallSavedData(CompoundTag tag) { halls = tag; }
    public static GuildHallSavedData get(ServerPlayer p) { return get(p.server.overworld()); }
    public static GuildHallSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
            GuildHallSavedData::new, () -> new GuildHallSavedData(new CompoundTag()), "isekai_guilds");
    }
    public CompoundTag save(CompoundTag tag) { return tag.merge(halls); }
    public CompoundTag find(UUID player) {
        for (String id : halls.getAllKeys()) {
            CompoundTag h = halls.getCompound(id);
            if (h.getCompound("members").contains(player.toString())) return h;
        }
        return null;
    }
    public CompoundTag create(ServerPlayer p, BlockPos pos, Direction facing) {
        if (find(p.getUUID()) != null) throw new IllegalArgumentException("已有公会");
        CompoundTag h = new CompoundTag();
        h.putString("id", UUID.randomUUID().toString());
        h.putString("dimension", p.level().dimension().location().toString());
        h.putLong("origin", pos.asLong());
        h.putInt("facing", facing.get2DDataValue());
        h.putBoolean("spacious",true);
        h.putInt("entryOffset",3);
        h.putInt("level", 1);
        h.putInt("dorm", 1);
        child(h,"members").putString(key(p),"LEADER");
        for (String name : List.of("merchantHistoryLevels","pool","requests","beds")) child(h,name);
        for (int i=1;i<=4;i++) child(h,"slot"+i).putInt("level",0);
        halls.put(h.getString("id"),h);
        setDirty();
        return h;
    }
}
