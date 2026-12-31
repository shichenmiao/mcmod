package com.example.isekai_life.client;

import com.example.isekai_life.backpack.BackpackKind;

public final class BackpackAnimConfig {
    private BackpackAnimConfig() {}

    public static final float OPEN_TICKS = 7.0F, COMBAT_OPEN_TICKS = 3.0F, CLOSE_TICKS = 5.5F;
    public static final float LIFT_PORTION = 0.36F;
    public static final int COMBAT_WINDOW = 100;
    public static final float LOOK_DOWN_PITCH_DEG = 9.0F, FOV_ZOOM_DEG = 5.0F;
    public static final float BREATH_RAD_PER_TICK = 0.08F, HAND_BREATH = 0.0018F;
    public static final float OPEN_VOLUME = 0.50F, OPEN_PITCH = 1.14F;
    public static final float CLOSE_VOLUME = 0.40F, CLOSE_PITCH = 0.84F;

    public static final float GUI_ARM_SCALE = 0.90F, ARM_DEPTH = 130F;
    public static final float ARM_PITCH = -42F, ARM_YAW = 16F;
    public static final float LEFT_ROLL = -16F, RIGHT_ROLL = 164F, FOLDED_ROLL = 28F;
    public static final int RIM_Z = 205, HAND_Z = 270, MIN_BLOCK_LIGHT = 12;
    public static final int FLAP_HEIGHT = 17, BASE_HEIGHT = 13, CLOSED_HEIGHT = 108;
    public static final int STITCH_STEP = 6, STITCH_LENGTH = 3, CLASP_HALF = 6;
    public static final int GRIP_INSET = 28;

    public record Palette(int leather, int cloth, int trim, int metal) {}

    public static final Palette ADVENTURER = new Palette(0xff864326, 0xffb96b36, 0xffffc379, 0xffffd36a);

    public static Palette palette(BackpackKind kind) {
        return switch (kind) {
            case COARSE -> new Palette(0xff73482e, 0xffa78154, 0xffeac992, 0xffd39c56);
            case MAGEWEAVE -> new Palette(0xff443163, 0xff7752a3, 0xffcf9aff, 0xff79eaff);
            case ASTRAL -> new Palette(0xff203258, 0xff385b95, 0xff92dfff, 0xffffdf85);
            case DIMENSIONAL -> new Palette(0xff302044, 0xff60378a, 0xffb583ff, 0xff59ffce);
            case MINER -> new Palette(0xff453a32, 0xff626069, 0xffefaa42, 0xffd6e6eb);
            case ALCHEMIST -> new Palette(0xff244339, 0xff39856b, 0xff94ebaa, 0xffffce64);
            case FORGESMITH -> new Palette(0xff392e2b, 0xff813e2e, 0xffff8640, 0xffe3c29a);
            case CHEF -> new Palette(0xff86332a, 0xffc88e63, 0xffffefd2, 0xffffca6c);
            case RUNESMITH -> new Palette(0xff222f48, 0xff346176, 0xff58e4e7, 0xffebb6ff);
            case WEAVER -> new Palette(0xff623553, 0xffaa5979, 0xffffb7d2, 0xffffdf9f);
        };
    }
}
