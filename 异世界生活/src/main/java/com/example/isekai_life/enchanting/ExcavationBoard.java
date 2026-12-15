package com.example.isekai_life.enchanting;

import java.util.*;
import net.minecraft.nbt.CompoundTag;

/** Only the nonce, pool and hits travel with the item. The world seed supplies the hidden layout. */
public record ExcavationBoard(long nonce, boolean tinkers, int crackLow, int crackHigh) {
    public static final int MAX_CRACKS = 3;

    public ExcavationBoard(long nonce, boolean tinkers,int hits) {
        this(nonce,tinkers,hits,hits);
    }

    public int hits() { return crackLow & crackHigh; }

    public int stage(int cell) {
        return cell<0 || cell>=30 ? 0 : ((crackLow>>>cell)&1) | (((crackHigh>>>cell)&1)<<1);
    }

    public ExcavationBoard hit(int cell) {
        if (cell<0 || cell>=30 || stage(cell)==MAX_CRACKS) return this;
        int bit=1<<cell;
        return new ExcavationBoard(nonce,tinkers,crackLow^bit,crackHigh|(crackLow&bit));
    }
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
        if (cell < 0 || cell >= 30 || (hits() & (1 << cell)) != 0) return this;
        return new ExcavationBoard(nonce, tinkers, crackLow | (1 << cell), crackHigh | (1 << cell));
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putLong("nonce", nonce);
        tag.putBoolean("tinkers", tinkers);
        tag.putInt("hits", hits());
        tag.putInt("crackLow",crackLow);
        tag.putInt("crackHigh",crackHigh);
        return tag;
    }

    public static ExcavationBoard load(CompoundTag tag) {
        if (tag.contains("crackLow") && tag.contains("crackHigh"))
            return new ExcavationBoard(tag.getLong("nonce"),tag.getBoolean("tinkers"),tag.getInt("crackLow"),tag.getInt("crackHigh"));
        return new ExcavationBoard(tag.getLong("nonce"), tag.getBoolean("tinkers"), tag.getInt("hits"));
    }
}
