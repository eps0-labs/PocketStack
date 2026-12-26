package io.github.eps0labs.pocketstack.config;

public record PocketStackConfig(
    int schemaVersion,
    int searchRadius,
    boolean matchComponentsStrict,
    boolean includeHotbar,
    int cooldownMs,
    boolean blockDropOnPinnedSlots,
    boolean enableFlyingVisuals,
    int maxVisualTrails,
    boolean enableSoundFeedback,
    float soundVolume
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public static final int DEFAULT_SEARCH_RADIUS = 8;
    public static final int MIN_SEARCH_RADIUS = 1;
    public static final int MAX_SEARCH_RADIUS = 16;

    public static final boolean DEFAULT_MATCH_COMPONENTS_STRICT = true;
    public static final boolean DEFAULT_INCLUDE_HOTBAR = false;

    public static final int DEFAULT_COOLDOWN_MS = 300;
    public static final int MIN_COOLDOWN_MS = 100;
    public static final int MAX_COOLDOWN_MS = 2000;

    public static final boolean DEFAULT_BLOCK_DROP_ON_PINNED_SLOTS = true;
    public static final boolean DEFAULT_ENABLE_FLYING_VISUALS = true;

    public static final int DEFAULT_MAX_VISUAL_TRAILS = 24;
    public static final int MIN_VISUAL_TRAILS = 0;
    public static final int MAX_VISUAL_TRAILS = 64;

    public static final boolean DEFAULT_ENABLE_SOUND_FEEDBACK = true;
    public static final float DEFAULT_SOUND_VOLUME = 0.6f;
    public static final float MIN_SOUND_VOLUME = 0.0f;
    public static final float MAX_SOUND_VOLUME = 1.0f;

    public PocketStackConfig {
        schemaVersion = CURRENT_SCHEMA_VERSION;
        searchRadius = clampInt(searchRadius, MIN_SEARCH_RADIUS, MAX_SEARCH_RADIUS);
        cooldownMs = clampInt(cooldownMs, MIN_COOLDOWN_MS, MAX_COOLDOWN_MS);
        maxVisualTrails = clampInt(maxVisualTrails, MIN_VISUAL_TRAILS, MAX_VISUAL_TRAILS);
        soundVolume = clampFloat(soundVolume, DEFAULT_SOUND_VOLUME, MIN_SOUND_VOLUME, MAX_SOUND_VOLUME);
    }

    public static PocketStackConfig defaults() {
        return new PocketStackConfig(
            CURRENT_SCHEMA_VERSION,
            DEFAULT_SEARCH_RADIUS,
            DEFAULT_MATCH_COMPONENTS_STRICT,
            DEFAULT_INCLUDE_HOTBAR,
            DEFAULT_COOLDOWN_MS,
            DEFAULT_BLOCK_DROP_ON_PINNED_SLOTS,
            DEFAULT_ENABLE_FLYING_VISUALS,
            DEFAULT_MAX_VISUAL_TRAILS,
            DEFAULT_ENABLE_SOUND_FEEDBACK,
            DEFAULT_SOUND_VOLUME
        );
    }

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static float clampFloat(float value, float fallback, float min, float max) {
        if (!Float.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }
}
