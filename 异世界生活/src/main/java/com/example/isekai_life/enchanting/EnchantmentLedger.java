package com.example.isekai_life.enchanting;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

public final class EnchantmentLedger {
    private EnchantmentLedger() {}

    public record Result(boolean ok, Map<String, Integer> mergedEnchants, Map<String, Integer> nextLedger) {
        public static Result failure() { return new Result(false, Map.of(), Map.of()); }
        public static Result success(Map<String, Integer> merged, Map<String, Integer> ledger) {
            return new Result(true, Map.copyOf(merged), Map.copyOf(ledger));
        }
    }

    public static Result reconcile(Map<String, Integer> currentEnchants, Map<String, Integer> oldLedger,
                                   Map<String, Integer> desiredRunic, BiPredicate<String, String> compatible,
                                   ToIntFunction<String> maxLevel, Predicate<String> canEnchant) {
        var external = new LinkedHashMap<String, Integer>();
        currentEnchants.forEach((id, level) -> {
            int remaining = level - oldLedger.getOrDefault(id, 0);
            if (remaining > 0) external.put(id, remaining);
        });
        for (var entry : desiredRunic.entrySet()) {
            String id = entry.getKey();
            int level = entry.getValue();
            if (level < 1 || level > maxLevel.applyAsInt(id) || !canEnchant.test(id)) return Result.failure();
            for (String other : desiredRunic.keySet()) {
                if (!id.equals(other) && !compatible.test(id, other)) return Result.failure();
            }
            for (String other : external.keySet()) {
                if (!id.equals(other) && !compatible.test(id, other)) return Result.failure();
            }
        }
        var merged = new LinkedHashMap<>(external);
        var nextLedger = new LinkedHashMap<String, Integer>();
        desiredRunic.forEach((id, level) -> {
            int externalLevel = external.getOrDefault(id, 0);
            if (level > externalLevel) {
                merged.put(id, level);
                nextLedger.put(id, level - externalLevel);
            }
        });
        return Result.success(Map.copyOf(merged), Map.copyOf(nextLedger));
    }
}
