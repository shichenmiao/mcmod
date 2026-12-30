package com.example.isekai_life.client;

public final class ParchmentAnimConfig {
    private ParchmentAnimConfig() {}

    public static final float HAND_ENTER_TICKS = 4F, OPEN_TICKS = 8F, CLOSE_TICKS = 6.5F;
    public static final float INTERRUPT_TICKS = 4F;
    public static final float LOOK_DOWN_PITCH_DEG = 7.5F;
    public static final float BREATH_RAD_PER_TICK = 0.08F, HAND_BREATH = 0.002F;
    public static final float GUI_ARM_SCALE = 0.96F, ARM_DEPTH = 130F;
    public static final int PAPER_Z = 220, ROLLER_Z = 260, HAND_Z = 420;

    // Logical page units. The entire layout scales only on window resize.
    public static final int PAGE_WIDTH = 248, PAGE_HEIGHT = 190;
    public static final float WIDTH_FRACTION = 0.74F, HEIGHT_FRACTION = 0.79F;
    public static final int ROLLER_RADIUS = 6, CAP_EXTENSION = 18;
    public static final float DROP = 0.76F, CURVE = 0.014F;
    public static final float ARM_PITCH = -42F, ARM_YAW = 16F;
    public static final float LEFT_ROLL = -112F, RIGHT_ROLL = 151F;
    public static final float GRIP_EXTENSION = 0.075F;
}
