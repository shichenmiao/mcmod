package com.example.isekai_life.enchanting;

import java.util.*;
import static com.example.isekai_life.enchanting.PartType.*;

public enum AffixCatalog {
    EDGE("edge", 5, BLADE),
    DRAIN("drain", 5, BLADE, GRIP),
    WARD("ward", 3, GUARD),
    DRAW("draw", 5, BLADE, GRIP),
    TEMPO("tempo", 3, GRIP),
    REBOUND("rebound", 1, GUARD),
    TEMPER("temper", 5, BLADE, GUARD, GRIP);

    public final String id;
    public final int max;
    public final Set<PartType> parts;

    AffixCatalog(String id, int max, PartType... parts) {
        this.id = id;
        this.max = max;
        this.parts = Set.of(parts);
    }

    public String descKey() { return "isekai.affix." + id + ".desc"; }

    public String fullId() { return "isekai:" + id; }

    public int effectValue(int level) {
        return Math.max(0, Math.min(max,level)) * switch (this) {
            case EDGE, WARD -> 1;
            case DRAIN -> 3;
            case DRAW -> 10;
            case TEMPO, TEMPER -> 5;
            case REBOUND -> 2;
        };
    }

    public AffixInstance at(int level, double progress) {
        level = Math.max(1, Math.min(max, level));
        return new AffixInstance(fullId(), level, parts, TetrominoShape.values()[ordinal()],
                "isekai.metaphor." + id, level == max || !Double.isFinite(progress) ? 0 : Math.max(0, Math.min(99.9999, progress)));
    }

    public static AffixCatalog find(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String id = raw.startsWith("isekai:") ? raw.substring("isekai:".length()) : raw;
        for (var entry : values()) if (entry.id.equals(id)) return entry;
        return null;
    }
}
