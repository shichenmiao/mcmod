package com.example.isekai_life.cooking;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 已放置宴席的持久化记录（按维度：每个 {@link ServerLevel} 有各自的 DataStorage）。
 *
 * <p>记录宴席坐标 → 厨师快照 + 吃过的人。放置时写入，玩家右键时追加 eater，
 * 光盘/破坏时移除。</p>
 */
public final class ChefFeastSavedData extends SavedData {

    private static final String DATA_NAME = "isekai_chef_feasts";

    /** 一份已放置宴席的档案。{@code eaters} 是可变集合，用于记录交互者。 */
    public record FeastEntry(UUID chefUuid, String chefName, int chefLevel, int feastLevel,
                             boolean grandFeast, boolean slowBraise, Set<UUID> eaters) {
        public FeastEntry {
            eaters = eaters == null ? new HashSet<>() : eaters;
        }
    }

    private final Map<BlockPos, FeastEntry> feasts = new LinkedHashMap<>();

    private ChefFeastSavedData() {
    }

    public static ChefFeastSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                ChefFeastSavedData::load, ChefFeastSavedData::new, DATA_NAME);
    }

    public void putFeast(BlockPos pos, FeastEntry entry) {
        if (pos == null || entry == null) {
            return;
        }
        this.feasts.put(pos.immutable(), entry);
        this.setDirty();
    }

    public boolean recordEater(BlockPos pos, UUID uuid) {
        if (pos == null || uuid == null) {
            return false;
        }
        FeastEntry entry = this.feasts.get(pos);
        if (entry == null) {
            return false;
        }
        if (entry.eaters().add(uuid)) {
            this.setDirty();
            return true;
        }
        return false;
    }

    public FeastEntry getFeast(BlockPos pos) {
        return pos == null ? null : this.feasts.get(pos);
    }

    public void removeFeast(BlockPos pos) {
        if (pos != null && this.feasts.remove(pos) != null) {
            this.setDirty();
        }
    }

    public static ChefFeastSavedData load(CompoundTag tag) {
        ChefFeastSavedData data = new ChefFeastSavedData();
        ListTag list = tag.getList("feasts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            try {
                BlockPos pos = BlockPos.of(c.getLong("pos"));
                UUID chefId = UUID.fromString(c.getString("chef_uuid"));
                Set<UUID> eaters = new HashSet<>();
                ListTag eatersTag = c.getList("eaters", Tag.TAG_STRING);
                for (int j = 0; j < eatersTag.size(); j++) {
                    try {
                        eaters.add(UUID.fromString(eatersTag.getString(j)));
                    } catch (IllegalArgumentException ignored) {
                        // 单条坏 UUID 跳过，不拖垮整份记录
                    }
                }
                FeastEntry entry = new FeastEntry(
                        chefId,
                        c.getString("chef_name"),
                        Math.max(1, c.getInt("chef_level")),
                        Math.max(1, Math.min(4, c.getInt("feast_level"))),
                        c.getBoolean("grand_feast"),
                        c.getBoolean("slow_braise"),
                        eaters);
                data.feasts.put(pos, entry);
            } catch (IllegalArgumentException ignored) {
                // 坏条目直接跳过
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, FeastEntry> e : this.feasts.entrySet()) {
            FeastEntry entry = e.getValue();
            CompoundTag c = new CompoundTag();
            c.putLong("pos", e.getKey().asLong());
            c.putString("chef_uuid", entry.chefUuid().toString());
            c.putString("chef_name", entry.chefName());
            c.putInt("chef_level", entry.chefLevel());
            c.putInt("feast_level", entry.feastLevel());
            c.putBoolean("grand_feast", entry.grandFeast());
            c.putBoolean("slow_braise", entry.slowBraise());
            ListTag eaters = new ListTag();
            for (UUID uuid : entry.eaters()) {
                eaters.add(StringTag.valueOf(uuid.toString()));
            }
            c.put("eaters", eaters);
            list.add(c);
        }
        tag.put("feasts", list);
        return tag;
    }
}
