package com.example.isekai_life.client;

/** Camera distances in blocks, rotations in degrees, durations in 20 Hz ticks. */
public final class BoardAnimConfig {
    private BoardAnimConfig() {}

    public static final double CAMERA_DISTANCE = 1.12, CAMERA_Y_OFFSET = -0.02;
    public static final int ENTER_TICKS = 9, EXIT_TICKS = 8;
    public static final float TARGET_PITCH_DEG = 1.5F;
    public static final float YAW_DRIFT = 3, PITCH_DRIFT = 2;
    public static final float BREATH_RAD_PER_TICK = 0.085F;
    public static final float CAMERA_BREATH = 0.002F, HAND_BREATH = 0.0012F;

    // Tip positions as fractions of GUI width/height. Scale and travel use height.
    public record Arm(float x, float y, float pitch, float yaw, float roll) {}
    public static final Arm LEFT = new Arm(0.11F, 0.74F, -42, -16, -162);
    public static final Arm RIGHT = new Arm(0.89F, 0.74F, -42, 16, 162);
    public static final float GUI_ARM_SCALE = 1.0F, HAND_DROP = 0.46F, DROP_PITCH = 14;
    public static final float SHADOW_Z = 20, REST_Z = 140, SHEET_Z = 290, GRIP_Z = 480;
    public static final float CONTACT_START = 0.65F, ARM_DEPTH = 130;
    public static final float REACH_END = 0.24F, GRIP_END = 0.34F, RETURN_TICKS = 4;
    public static final float REACH_OFFSET_X = 0.04F, REACH_START_Y = 1.38F;
    public static final float PULL_DISTANCE = 0.95F, GRIP_ROLL = 175, GRIP_PITCH = -18;
    public static final float GRIP_X = 0.36F, GRIP_Y = -0.18F;

    public static final float PAPER_FADE_START = 0.55F;
    public static final float HOVER_LIFT = 9, HOVER_SCALE = 1.08F, HOVER_RATE = 0.85F;
    public static final float MAX_TILT = 3.5F, INSPECT_TICKS = 5.5F, TEAR_TICKS = 9;
    public static final float TUG_PIXELS = 2.5F, TEAR_TILT = 12;
}
