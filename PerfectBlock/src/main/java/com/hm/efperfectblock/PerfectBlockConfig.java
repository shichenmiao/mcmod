package com.hm.efperfectblock;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 通用配置（{@code config/efperfectblock-common.toml}）。
 *
 * <p>分三组：完美格挡、完美闪避、屏幕提示。全部为服务端判定项，所以用 COMMON 类型；
 * 改完建议重启游戏/服务器（Forge 对 COMMON 配置的热重载不保证对 {@code defineInRange} 值即时生效）。</p>
 */
public final class PerfectBlockConfig {
    /** 音效给谁听：附近玩家（默认，和 Epic Fight 自己的 CLASH 一致）还是仅本人。 */
    public enum SoundScope {
        NEARBY,
        SELF
    }

    public static final ForgeConfigSpec SPEC;

    // ---- 完美格挡 ----
    public static final ForgeConfigSpec.DoubleValue WINDOW_SECONDS;
    public static final ForgeConfigSpec.DoubleValue VOLUME;
    public static final ForgeConfigSpec.DoubleValue PITCH;
    public static final ForgeConfigSpec.EnumValue<SoundScope> SOUND_SCOPE;
    public static final ForgeConfigSpec.BooleanValue PARTICLES;
    public static final ForgeConfigSpec.BooleanValue LOG;
    public static final ForgeConfigSpec.BooleanValue DEBUG_COMMANDS;
    /** 完美格挡时自动播出 WOM「反击」的招架动画（需要装 WOM；玩家自带该技能时不重复播）。 */
    public static final ForgeConfigSpec.BooleanValue WOM_COUNTER_ATTACK;

    // ---- 完美闪避 ----
    public static final ForgeConfigSpec.DoubleValue DODGE_WINDOW_SECONDS;
    public static final ForgeConfigSpec.BooleanValue PLAY_DODGE_SOUND;
    public static final ForgeConfigSpec.DoubleValue DODGE_SOUND_PITCH;
    public static final ForgeConfigSpec.BooleanValue ANY_EVASIVE_ACTION;

    // ---- 屏幕提示 ----
    public static final ForgeConfigSpec.BooleanValue HUD_ENABLED;
    public static final ForgeConfigSpec.ConfigValue<String> HUD_BLOCK_TEXT;
    public static final ForgeConfigSpec.ConfigValue<String> HUD_DODGE_TEXT;
    public static final ForgeConfigSpec.ConfigValue<String> HUD_BLOCK_COLOR;
    public static final ForgeConfigSpec.ConfigValue<String> HUD_DODGE_COLOR;
    public static final ForgeConfigSpec.IntValue HUD_FADE_MS;
    public static final ForgeConfigSpec.BooleanValue EXAMPLE_LISTENER_LOG;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Perfect Block: a block that lands within the window below is a perfect block.").push("perfect_block");

        WINDOW_SECONDS = builder
                .comment("Window length in seconds, counted from the tick the guard is raised.",
                        "Default 0.4 s = 8 ticks. 0 disables the feature.")
                .defineInRange("windowSeconds", 0.4D, 0.0D, 5.0D);

        VOLUME = builder
                .comment("Volume of the chime (vanilla note block pling by default).")
                .defineInRange("volume", 1.0D, 0.0D, 4.0D);

        PITCH = builder
                .comment("Pitch of the chime. 1.0 = original, 1.6-2.0 sounds like a bright 'ding'.")
                .defineInRange("pitch", 1.7D, 0.5D, 2.0D);

        SOUND_SCOPE = builder
                .comment("NEARBY: every player within the sound range (16 blocks) hears it.",
                        "SELF: only the blocking player hears it.")
                .defineEnum("soundScope", SoundScope.NEARBY);

        PARTICLES = builder
                .comment("Spawn a few vanilla crit particles as extra feedback.")
                .define("particles", false);

        LOG = builder
                .comment("Print a log line for every perfect block / perfect dodge (debugging only).")
                .define("logPerfectBlock", false);

        DEBUG_COMMANDS = builder
                .comment("Enable /efperfectblock debug ... commands used by the self-test guide.",
                        "Off by default; they only exist to make the 0.4 s window reproducible in game.")
                .define("debugCommands", false);

        WOM_COUNTER_ATTACK = builder
                .comment("Play WOM's counter-attack (ADVANCED_GUARD) animation on every perfect block,",
                        "so players no longer need to unlock wom:counter_attack first.",
                        "NOTE: this is a REAL attack animation - it lands one counter hit and a short dash.",
                        "      Stamina and buffs are NOT copied (WOM's own version costs 3 stamina).",
                        "Requires WOM; skipped when the player already has wom:counter_attack in the guard slot.")
                .define("womCounterAttack", true);

        builder.pop();

        builder.comment("Perfect Dodge: a dodge that avoids an attack within the window below is a perfect dodge.")
                .push("perfect_dodge");

        DODGE_WINDOW_SECONDS = builder
                .comment("Window length in seconds, counted from the tick the dodge (roll) starts.",
                        "Default 0.4 s = 8 ticks.",
                        "NOTE: Epic Fight's own dodge invulnerability only lasts ~5 ticks (DodgeLocationIndicator),",
                        "so a successful dodge can only be reported inside roughly the first 6 ticks anyway.")
                .defineInRange("windowSeconds", 0.4D, 0.0D, 5.0D);

        PLAY_DODGE_SOUND = builder
                .comment("Play the same chime (higher pitch) on a perfect dodge. Off by default:",
                        "the requirement only asks for the on-screen text.")
                .define("playSound", false);

        DODGE_SOUND_PITCH = builder
                .comment("Pitch used for the perfect dodge chime when playSound is true.")
                .defineInRange("soundPitch", 2.0D, 0.5D, 2.0D);

        ANY_EVASIVE_ACTION = builder
                .comment("true  = every action whose attack-result is MISSED counts as a dodge (default):",
                        "        this covers Epic Fight's DodgeAnimation, its step/wake-up animations, and",
                        "        third-party dodge animations that simply flip ATTACK_RESULT to MISSED.",
                        "false = strict mode, only Epic Fight's own DodgeAnimation counts,",
                        "        plain invincibility frames are ignored.")
                .define("anyEvasiveAction", true);

        builder.pop();

        builder.comment("On-screen text shown in the middle of the player's screen (HUD overlay, not chat).")
                .push("hud");

        HUD_ENABLED = builder
                .comment("Master switch for the on-screen text.")
                .define("enabled", true);

        HUD_BLOCK_TEXT = builder
                .comment("Custom text for a perfect block. Leave EMPTY to use the language file",
                        "(efperfectblock.hud.perfect_block, which follows the client's language).",
                        "NOTE: the server reads this file with the platform default charset on Java 17,",
                        "so non-ASCII custom text can arrive as mojibake. Prefer the language file or ASCII.")
                .define("perfectBlockText", "");

        HUD_DODGE_TEXT = builder
                .comment("Custom text for a perfect dodge. Leave EMPTY to use the language file",
                        "(efperfectblock.hud.perfect_dodge, which follows the client's language).")
                .define("perfectDodgeText", "");

        HUD_BLOCK_COLOR = builder
                .comment("Colour for the perfect block text, RRGGBB (no '#').")
                .define("perfectBlockColor", "FFD54A");

        HUD_DODGE_COLOR = builder
                .comment("Colour for the perfect dodge text, RRGGBB (no '#').")
                .define("perfectDodgeColor", "6FD8FF");

        HUD_FADE_MS = builder
                .comment("Total on-screen time in milliseconds (holds, then fades out). 0 = no text.",
                        "Default 1600 ms; the upper bound is generous only for debugging/screenshots.")
                .defineInRange("fadeMilliseconds", 1600, 0, 60000);

        builder.pop();

        EXAMPLE_LISTENER_LOG = builder
                .comment("Ship-in example: an external-mod style listener that logs every PerfectActionEvent.",
                        "Turn on to verify that third-party listeners can receive both event types.")
                .define("exampleListenerLog", false);

        SPEC = builder.build();
    }

    private PerfectBlockConfig() {
    }

    /** 兼容旧调用：默认取完美格挡的窗口。 */
    public static int windowTicks() {
        return windowTicks(PerfectActionType.PERFECT_BLOCK);
    }

    /** 指定类型的窗口 tick 数；配置未加载时按默认 0.4 s 处理，避免崩服。 */
    public static int windowTicks(PerfectActionType type) {
        double seconds = type == PerfectActionType.PERFECT_DODGE ? safeGet(DODGE_WINDOW_SECONDS, 0.4D)
                : safeGet(WINDOW_SECONDS, 0.4D);

        return PerfectBlockWindow.secondsToTicks(seconds);
    }

    /**
     * HUD 要显示的文案：配置里填了自定义文本就用它，否则返回语言文件的 key。
     *
     * <p>为什么不直接把中文写进 toml：Java 17 在 Windows 上 {@code file.encoding} 仍是平台默认（GBK），
     * Forge 读 toml 时会把 UTF-8 的中文读成乱码；语言文件由客户端按 UTF-8 读取，不会有这个问题。</p>
     */
    public static String hudText(PerfectActionType type) {
        if (!safeGet(HUD_ENABLED, true)) {
            return "";
        }

        String custom = safeGet(type == PerfectActionType.PERFECT_DODGE ? HUD_DODGE_TEXT : HUD_BLOCK_TEXT, "");

        if (custom != null && !custom.trim().isEmpty()) {
            return custom;
        }

        return hudLangKey(type);
    }

    /** 文案是「语言 key」还是「自定义文本」。 */
    public static boolean hudTranslatable(PerfectActionType type) {
        String custom = safeGet(type == PerfectActionType.PERFECT_DODGE ? HUD_DODGE_TEXT : HUD_BLOCK_TEXT, "");

        return custom == null || custom.trim().isEmpty();
    }

    public static String hudLangKey(PerfectActionType type) {
        return type == PerfectActionType.PERFECT_DODGE ? "efperfectblock.hud.perfect_dodge"
                : "efperfectblock.hud.perfect_block";
    }

    /** HUD 颜色（ARGB 的 RGB 部分）。解析失败时回退到白色。 */
    public static int hudColor(PerfectActionType type) {
        String raw = type == PerfectActionType.PERFECT_DODGE ? safeGet(HUD_DODGE_COLOR, "6FD8FF")
                : safeGet(HUD_BLOCK_COLOR, "FFD54A");

        if (raw == null) {
            return 0xFFFFFF;
        }

        String cleaned = raw.trim().replace("#", "");

        try {
            return Integer.parseInt(cleaned, 16) & 0xFFFFFF;
        } catch (NumberFormatException invalid) {
            return 0xFFFFFF;
        }
    }

    /** 配置读不到（尚未加载）时给默认值，避免初始化阶段崩溃。包内共享。 */
    static <T> T safeGet(ForgeConfigSpec.ConfigValue<T> value, T fallback) {
        try {
            T current = value.get();
            return current == null ? fallback : current;
        } catch (IllegalStateException | NullPointerException notLoadedYet) {
            return fallback;
        }
    }
}
