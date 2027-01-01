package com.hm.nunchaku;

import java.util.HashSet;
import java.util.Set;

public class BeatTest {
    public static void main(String[] args) {
        Beat b = Beat.swing(null, 100, 1f, 0.5);
        assert b.duration() == 18 && b.stacks() == 0;
        assert b.target() >= 8 && b.target() <= 16;

        Set<Integer> targets = new HashSet<>();
        for (int i = 1; i <= 30; i++) {
            long due = b.start() + b.target();
            assert Beat.swing(b, due - 3, 1f, 0.2).verdict() == -1;
            assert Beat.swing(b, due + 4, 1f, 0.2).verdict() == 2;
            assert Beat.swing(b, due - 3, 1f, 0.2).stacks() == 0;
            assert Beat.swing(b, due + 4, 1f, 0.2).stacks() == 0;
            assert !b.expired(b.start() + b.duration() + 4);
            assert b.expired(b.start() + b.duration() + 5);
            for (int delta = -Beat.EARLY_WINDOW; delta <= Beat.LATE_WINDOW; delta++) {
                Beat hit = Beat.swing(b, due + delta, 1f, (i % 5) * 0.2);
                assert hit.verdict() == 1;
                assert hit.stacks() == Math.min(i, 5);
                assert hit.target() <= hit.duration() - Beat.VISUAL_WINDOW;
            }
            b = Beat.swing(b, due, 1f, (i * 0.37) % 1.0);
            targets.add(b.target());
        }
        assert targets.size() >= 3 : "Random target did not vary: " + targets;
        assert b.duration() == 12;
        assert Beat.DAMAGE * b.bonus() == 3f && Beat.SPEED * b.bonus() == .8f;
        Beat fast = Beat.swing(b, b.start() + b.target(), 2f, 0.5);
        assert fast.duration() == 9 && fast.target() >= 4 && fast.target() <= 7;
        System.out.println("BeatTest OK (targets=" + targets + ")");
    }
}
