package dev.theoria.core;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Player-facing settings only. Balance numbers never live here: they come from data/balance (CLAUDE.md).
 * Read values after configs have loaded (not from the mod constructor).
 */
public final class TheoriaConfig {
    private static final ModConfigSpec.Builder LOCAL_BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue VERBOSE = LOCAL_BUILDER
            .comment("Print passing checks too in /theoria test, and extra diagnostics in the log.")
            .translation("theoria.configuration.verbose")
            .define("verbose", false);

    /** Phase 11 (ADR-007 K5): off = the classic Curios screen opens as Curios made it. */
    public static final ModConfigSpec.BooleanValue CURIOS_MAX = LOCAL_BUILDER
            .comment("Open the Curios Max screen (slot-type tabs, search, cosmetic armor) from the Curios key and button. Off: Curios' own screen.")
            .translation("theoria.configuration.curios_max_screen")
            .define("curios_max_screen", true);

    /** Faz 13 essentials (/sethome /home /back /tpa): limits and cooldowns. */
    public static final ModConfigSpec.IntValue HOME_LIMIT = LOCAL_BUILDER
            .comment("How many named homes each player may set (/sethome).")
            .translation("theoria.configuration.home_limit")
            .defineInRange("home_limit", 5, 1, 100);
    public static final ModConfigSpec.IntValue TELEPORT_COOLDOWN = LOCAL_BUILDER
            .comment("Seconds between two /home, /back or accepted /tpa teleports (operators are exempt).")
            .translation("theoria.configuration.teleport_cooldown_seconds")
            .defineInRange("teleport_cooldown_seconds", 10, 0, 3600);
    public static final ModConfigSpec.IntValue TPA_EXPIRY = LOCAL_BUILDER
            .comment("Seconds a /tpa or /tpahere request stays open.")
            .translation("theoria.configuration.tpa_expiry_seconds")
            .defineInRange("tpa_expiry_seconds", 60, 5, 3600);

    /** The player name used in the player's own worlds (essentials/client/LocalName); empty = the account name. */
    public static final ModConfigSpec.ConfigValue<String> LOCAL_WORLD_NAME = LOCAL_BUILDER
            .comment("Player name in your own (singleplayer / LAN-hosted) worlds: 3-16 of A-Z a-z 0-9 _. Empty = your account name. Applies the next time a world is opened.")
            .translation("theoria.configuration.local_world_name")
            .define("local_world_name", "");

    /** Dedicated servers / LAN guests may be refused {@code /nick} (the host's own name is always theirs). */
    public static final ModConfigSpec.BooleanValue ALLOW_NAME_CHANGE = LOCAL_BUILDER
            .comment("Let players choose the name they play under with /nick (applies when they join again).")
            .translation("theoria.configuration.allow_name_change")
            .define("allow_name_change", true);

    /** Soft UI font (font/client/SmoothFont): a TrueType file path, or "tahoma" for the system's own; empty = vanilla font. */
    public static final ModConfigSpec.ConfigValue<String> UI_FONT_FILE = LOCAL_BUILDER
            .comment("Soft UI font: path of a .ttf file, or \"tahoma\" for the system's Tahoma. Empty = Minecraft's pixel font.")
            .translation("theoria.configuration.ui_font_file")
            .define("ui_font_file", "");
    public static final ModConfigSpec.DoubleValue UI_FONT_SIZE = LOCAL_BUILDER
            .comment("Size of the soft font in GUI pixels.")
            .translation("theoria.configuration.ui_font_size")
            .defineInRange("ui_font_size", 9.5, 6.0, 14.0);
    public static final ModConfigSpec.DoubleValue UI_FONT_WEIGHT = LOCAL_BUILDER
            .comment("Extra stroke thickness of the soft font in GUI pixels (0 = as the font was drawn).")
            .translation("theoria.configuration.ui_font_weight")
            .defineInRange("ui_font_weight", 0.08, 0.0, 0.6);

    public static final ModConfigSpec LOCAL = LOCAL_BUILDER.build();

    private TheoriaConfig() {}

    public static void init(ModContainer container) {
        container.registerConfig(ModConfig.Type.LOCAL, LOCAL);
    }

    public static boolean curiosMax() {
        return !LOCAL.isLoaded() || CURIOS_MAX.get();
    }

    public static String localWorldName() {
        return !LOCAL.isLoaded() ? "" : LOCAL_WORLD_NAME.get().strip();
    }

    public static void setLocalWorldName(String name) {
        if (!LOCAL.isLoaded()) return;
        LOCAL_WORLD_NAME.set(name);
        LOCAL_WORLD_NAME.save();
    }

    public static boolean allowNameChange() {
        return !LOCAL.isLoaded() || ALLOW_NAME_CHANGE.get();
    }

    public static String uiFontFile() {
        return !LOCAL.isLoaded() ? "" : UI_FONT_FILE.get().strip();
    }

    public static double uiFontSize() {
        return !LOCAL.isLoaded() ? 9.5 : UI_FONT_SIZE.get();
    }

    public static double uiFontWeight() {
        return !LOCAL.isLoaded() ? 0.08 : UI_FONT_WEIGHT.get();
    }

    public static int homeLimit() {
        return !LOCAL.isLoaded() ? 5 : HOME_LIMIT.get();
    }

    public static int teleportCooldownSeconds() {
        return !LOCAL.isLoaded() ? 10 : TELEPORT_COOLDOWN.get();
    }

    public static int tpaExpirySeconds() {
        return !LOCAL.isLoaded() ? 60 : TPA_EXPIRY.get();
    }

    public static boolean verbose() {
        return LOCAL.isLoaded() && VERBOSE.get();
    }
}
