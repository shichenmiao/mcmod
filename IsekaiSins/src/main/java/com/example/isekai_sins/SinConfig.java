package com.example.isekai_sins;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * DLC 独立配置。
 */
public final class SinConfig {

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    /** Boss 地形破坏总开关，默认开启。 */
    public static final ForgeConfigSpec.BooleanValue ENABLE_BOSS_BLOCK_BREAKING =
            BUILDER.comment("Whether sin bosses may break blocks.")
                    .define("enableBossBlockBreaking", true);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    private SinConfig() {
    }
}
