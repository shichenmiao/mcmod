package com.hm.nunchaku;

import java.util.concurrent.ThreadLocalRandom;

record Beat(long start, int stacks, int target, int duration, int verdict) {
    static final int VISUAL_WINDOW = 2;
    static final int EARLY_WINDOW = 2;
    static final int LATE_WINDOW = 3;
    static final int MAX = 5;
    static final float DAMAGE = 6, SPEED = 1.6f;

    static Beat swing(Beat last, long now, float baseRate) {
        return swing(last, now, baseRate, ThreadLocalRandom.current().nextDouble());
    }

    static Beat swing(Beat last, long now, float baseRate, double roll) {
        long error = last == null ? 0 : now - last.start - last.target;
        int grade = last == null ? 0 : error < -EARLY_WINDOW ? -1 : error > LATE_WINDOW ? 2 : 1;
        int level = grade == 1 ? Math.min(MAX, last.stacks + 1) : 0;
        float rate = Math.max(.1f, baseRate + level * .1f);

        int dur = Math.max(9, Math.round(18f / rate));
        int minT = Math.max(4, (int) Math.ceil(6.8f / rate) + 1);
        int maxT = Math.max(minT, dur - VISUAL_WINDOW);

        int span = maxT - minT + 1;
        double clamped = Math.max(0.0, Math.min(0.999999, roll));
        int nextTarget = minT + Math.min(span - 1, (int) (clamped * span));
        if (last != null && span >= 3) {
            float prevRatio = (float) last.target / Math.max(1, last.duration);
            float nextRatio = (float) nextTarget / Math.max(1, dur);
            if (Math.abs(nextRatio - prevRatio) < 0.08f) {
                nextTarget = minT + ((nextTarget - minT + (span / 2)) % span);
            }
        }
        return new Beat(now, level, nextTarget, dur, grade);
    }

    boolean expired(long now) {
        return now < start || now > start + duration + 4;
    }

    float bonus() { return stacks * .1f; }
}
