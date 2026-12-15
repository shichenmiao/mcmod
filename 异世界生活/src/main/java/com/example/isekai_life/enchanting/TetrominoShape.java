package com.example.isekai_life.enchanting;

import java.util.Random;

public enum TetrominoShape {
    I(0,1,2,3), O(0,1,6,7), T(0,1,2,7), L(0,6,12,13),
    J(1,7,12,13), S(1,2,6,7), Z(0,1,7,8);

    public final int silhouette;
    TetrominoShape(int... cells) {
        int mask = 0;
        for (int i : cells) mask |= 1 << i;
        silhouette = mask;
    }

    public int place(Random random, int occupied) {
        int choice = 0, count = 0;
        for (int y = 0; y < 5; y++) for (int x = 0; x < 6; x++) {
            int mask = silhouette << (6*y+x);
            if ((mask & occupied) != 0 || (mask >>> 30) != 0 || Integer.bitCount(mask) != 4) continue;
            if (((silhouette & 63) << x) >= 64) continue;
            boolean wrap = false;
            for (int row = 1; row < 3; row++)
                if ((((silhouette >>> (6*row)) & 63) << x) >= 64) wrap = true;
            if (!wrap && random.nextInt(++count) == 0) choice = mask;
        }
        return choice;
    }
}
