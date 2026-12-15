package com.example.isekai_life.enchanting;

import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** Only the nonce, pool and hits travel with the item. The world seed supplies the hidden layout. */
public record ExcavationBoard(long nonce, boolean tinkers, int hits) {
    public record Deposit(AffixCatalog type, int mask, int level) {
        public boolean complete(int hits) { return (hits & mask) == mask; }
    }

    public List<Deposit> deposits(long seed) {
        var random = new Random(seed ^ nonce);
        var pool = new ArrayList<>(List.of(AffixCatalog.values()));
        if (!tinkers) pool.remove(AffixCatalog.TEMPER);
        Collections.shuffle(pool, random);
        int count = 2 + random.nextInt(2);
        var result = new ArrayList<Deposit>();
        int occupied = 0;
        for (var entry : pool) {
            int mask = entry.at(1,0).shape().place(random, occupied);
            if (mask == 0) continue;
            result.add(new Deposit(entry, mask, Math.min(entry.max, 1 + random.nextInt(2))));
            occupied |= mask;
            if (result.size() == count) break;
        }
        return result;
    }

    public ExcavationBoard reveal(int cell) {
        if (cell < 0 || cell >= 30 || (hits & (1 << cell)) != 0) return this;
        return new ExcavationBoard(nonce, tinkers, hits | (1 << cell));
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putLong("nonce", nonce);
        tag.putBoolean("tinkers", tinkers);
        tag.putInt("hits", hits);
        return tag;
    }

    public static ExcavationBoard load(CompoundTag tag) {
        return new ExcavationBoard(tag.getLong("nonce"), tag.getBoolean("tinkers"), tag.getInt("hits"));
    }
}
