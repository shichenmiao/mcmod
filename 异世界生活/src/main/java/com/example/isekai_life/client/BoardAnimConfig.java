package com.example.isekai_life.client;

/** Distances in blocks, rotations in degrees, durations in 20 Hz ticks. */
public final class BoardAnimConfig {
    private BoardAnimConfig() {}

    public static final double CAMERA_DISTANCE = 1.12, CAMERA_Y_OFFSET = -0.02;
    public static final int ENTER_TICKS = 7, EXIT_TICKS = 6;
    public static final float TARGET_PITCH_DEG = 1.5F;
    public static final float YAW_DRIFT = 3, PITCH_DRIFT = 2;
    public static final float BREATH_RAD_PER_TICK = 0.085F;
    public static final float CAMERA_BREATH = 0.002F, HAND_BREATH = 0.005F;

    // Wrist anchors in first-person camera space.
    public record Arm(float x, float y, float z, float pitch, float yaw, float roll) {}
    public static final Arm LEFT = new Arm(-0.53F, -0.39F, -0.90F, -68, -19, -9);
    public static final Arm RIGHT = new Arm(0.53F, -0.39F, -0.90F, -68, 19, 9);
    public static final float ARM_SCALE = 0.84F, HAND_DROP = 0.62F;
    public static final float REACH_END = 0.20F, GRIP_END = 0.27F, RETURN_TICKS = 4;
    public static final float PULL_DISTANCE = 1.12F, GRIP_ROLL = 23;

    public static final float PAPER_FADE_START = 0.55F;
    public static final float HOVER_LIFT = 9, HOVER_SCALE = 1.08F, HOVER_RATE = 0.85F;
    public static final float MAX_TILT = 3.5F, INSPECT_TICKS = 5.5F, TEAR_TICKS = 9;
    public static final float TUG_PIXELS = 2.5F, TEAR_TILT = 12;
}
