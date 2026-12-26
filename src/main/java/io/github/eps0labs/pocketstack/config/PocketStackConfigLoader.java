package io.github.eps0labs.pocketstack.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

public final class PocketStackConfigLoader {
    public static final String FILE_NAME = "pocketstack.json";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path configPath;
    private final Logger logger;

    public PocketStackConfigLoader(Path configPath) {
        this(configPath, LoggerFactory.getLogger(PocketStackConfigLoader.class));
    }

    public PocketStackConfigLoader(Path configPath, Logger logger) {
        this.configPath = Objects.requireNonNull(configPath, "configPath");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public Path getConfigPath() {
        return configPath;
    }

    public PocketStackConfig load() {
        if (!Files.exists(configPath)) {
            PocketStackConfig defaults = PocketStackConfig.defaults();
            save(defaults);
            return defaults;
        }

        final String raw;
        try {
            raw = Files.readString(configPath, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            logger.warn("Failed to read PocketStack config file; falling back to defaults.", ex);
            return PocketStackConfig.defaults();
        }

        final JsonElement parsed;
        try {
            parsed = JsonParser.parseString(raw);
        } catch (JsonParseException ex) {
            logger.warn("Corrupted PocketStack config JSON; falling back to defaults.", ex);
            return PocketStackConfig.defaults();
        }

        if (parsed == null || !parsed.isJsonObject()) {
            logger.warn("PocketStack config root is not a JSON object; falling back to defaults.");
            return PocketStackConfig.defaults();
        }

        JsonObject root = parsed.getAsJsonObject();
        validateSchemaVersion(root);

        int searchRadius = readClampedInt(
            root,
            "searchRadius",
            PocketStackConfig.DEFAULT_SEARCH_RADIUS,
            PocketStackConfig.MIN_SEARCH_RADIUS,
            PocketStackConfig.MAX_SEARCH_RADIUS
        );
        boolean matchComponentsStrict = readBoolean(
            root,
            "matchComponentsStrict",
            PocketStackConfig.DEFAULT_MATCH_COMPONENTS_STRICT
        );
        boolean includeHotbar = readBoolean(
            root,
            "includeHotbar",
            PocketStackConfig.DEFAULT_INCLUDE_HOTBAR
        );
        int cooldownMs = readClampedInt(
            root,
            "cooldownMs",
            PocketStackConfig.DEFAULT_COOLDOWN_MS,
            PocketStackConfig.MIN_COOLDOWN_MS,
            PocketStackConfig.MAX_COOLDOWN_MS
        );
        boolean blockDropOnPinnedSlots = readBoolean(
            root,
            "blockDropOnPinnedSlots",
            PocketStackConfig.DEFAULT_BLOCK_DROP_ON_PINNED_SLOTS
        );
        boolean enableFlyingVisuals = readBoolean(
            root,
            "enableFlyingVisuals",
            PocketStackConfig.DEFAULT_ENABLE_FLYING_VISUALS
        );
        int maxVisualTrails = readClampedInt(
            root,
            "maxVisualTrails",
            PocketStackConfig.DEFAULT_MAX_VISUAL_TRAILS,
            PocketStackConfig.MIN_VISUAL_TRAILS,
            PocketStackConfig.MAX_VISUAL_TRAILS
        );
        boolean enableSoundFeedback = readBoolean(
            root,
            "enableSoundFeedback",
            PocketStackConfig.DEFAULT_ENABLE_SOUND_FEEDBACK
        );
        float soundVolume = readClampedFloat(
            root,
            "soundVolume",
            PocketStackConfig.DEFAULT_SOUND_VOLUME,
            PocketStackConfig.MIN_SOUND_VOLUME,
            PocketStackConfig.MAX_SOUND_VOLUME
        );

        return new PocketStackConfig(
            PocketStackConfig.CURRENT_SCHEMA_VERSION,
            searchRadius,
            matchComponentsStrict,
            includeHotbar,
            cooldownMs,
            blockDropOnPinnedSlots,
            enableFlyingVisuals,
            maxVisualTrails,
            enableSoundFeedback,
            soundVolume
        );
    }

    public void save(PocketStackConfig config) {
        Objects.requireNonNull(config, "config");

        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", PocketStackConfig.CURRENT_SCHEMA_VERSION);
        root.addProperty("searchRadius", config.searchRadius());
        root.addProperty("matchComponentsStrict", config.matchComponentsStrict());
        root.addProperty("includeHotbar", config.includeHotbar());
        root.addProperty("cooldownMs", config.cooldownMs());
        root.addProperty("blockDropOnPinnedSlots", config.blockDropOnPinnedSlots());
        root.addProperty("enableFlyingVisuals", config.enableFlyingVisuals());
        root.addProperty("maxVisualTrails", config.maxVisualTrails());
        root.addProperty("enableSoundFeedback", config.enableSoundFeedback());
        root.addProperty("soundVolume", config.soundVolume());

        try {
            Path parent = configPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(configPath, GSON.toJson(root) + "\n", StandardCharsets.UTF_8);
        } catch (IOException ex) {
            logger.warn("Failed to save PocketStack config file.", ex);
        }
    }

    private void validateSchemaVersion(JsonObject root) {
        JsonElement versionEl = root.get("schemaVersion");
        if (versionEl == null || !versionEl.isJsonPrimitive() || !versionEl.getAsJsonPrimitive().isNumber()) {
            logger.warn(
                "PocketStack config missing valid 'schemaVersion'; migrating with schemaVersion={}.",
                PocketStackConfig.CURRENT_SCHEMA_VERSION
            );
            return;
        }

        try {
            BigDecimal rawVersion = versionEl.getAsBigDecimal();
            int parsedVersion = rawVersion.intValueExact();
            if (parsedVersion != PocketStackConfig.CURRENT_SCHEMA_VERSION) {
                logger.warn(
                    "PocketStack config schemaVersion={} differs from supported version {}; loading recognized fields safely.",
                    parsedVersion,
                    PocketStackConfig.CURRENT_SCHEMA_VERSION
                );
            }
        } catch (ArithmeticException | NumberFormatException ex) {
            logger.warn(
                "PocketStack config has non-integer 'schemaVersion'; migrating with schemaVersion={}.",
                PocketStackConfig.CURRENT_SCHEMA_VERSION
            );
        }
    }

    private int readClampedInt(JsonObject root, String key, int defaultValue, int min, int max) {
        JsonElement element = root.get(key);
        if (element == null || element.isJsonNull()) {
            logger.warn("PocketStack config missing '{}'; using default {}.", key, defaultValue);
            return defaultValue;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            logger.warn("PocketStack config '{}' is not a number; using default {}.", key, defaultValue);
            return defaultValue;
        }

        try {
            BigDecimal decimal = element.getAsBigDecimal();
            if (decimal.stripTrailingZeros().scale() > 0) {
                logger.warn("PocketStack config '{}' is not an integer; using default {}.", key, defaultValue);
                return defaultValue;
            }
            BigDecimal minBd = BigDecimal.valueOf(min);
            BigDecimal maxBd = BigDecimal.valueOf(max);
            if (decimal.compareTo(minBd) < 0) {
                logger.warn("PocketStack config '{}'={} is below minimum {}; clamping to {}.", key, decimal, min, min);
                return min;
            }
            if (decimal.compareTo(maxBd) > 0) {
                logger.warn("PocketStack config '{}'={} exceeds maximum {}; clamping to {}.", key, decimal, max, max);
                return max;
            }
            return decimal.intValueExact();
        } catch (ArithmeticException | NumberFormatException ex) {
            logger.warn("PocketStack config '{}' has invalid numeric value; using default {}.", key, defaultValue);
            return defaultValue;
        }
    }

    private boolean readBoolean(JsonObject root, String key, boolean defaultValue) {
        JsonElement element = root.get(key);
        if (element == null || element.isJsonNull()) {
            logger.warn("PocketStack config missing '{}'; using default {}.", key, defaultValue);
            return defaultValue;
        }
        if (!element.isJsonPrimitive()) {
            logger.warn("PocketStack config '{}' is not a boolean; using default {}.", key, defaultValue);
            return defaultValue;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (!primitive.isBoolean()) {
            logger.warn("PocketStack config '{}' is not a boolean; using default {}.", key, defaultValue);
            return defaultValue;
        }
        return primitive.getAsBoolean();
    }

    private float readClampedFloat(JsonObject root, String key, float defaultValue, float min, float max) {
        JsonElement element = root.get(key);
        if (element == null || element.isJsonNull()) {
            logger.warn("PocketStack config missing '{}'; using default {}.", key, defaultValue);
            return defaultValue;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            logger.warn("PocketStack config '{}' is not a number; using default {}.", key, defaultValue);
            return defaultValue;
        }

        try {
            double raw = element.getAsDouble();
            if (!Double.isFinite(raw)) {
                logger.warn("PocketStack config '{}' is not finite; using default {}.", key, defaultValue);
                return defaultValue;
            }
            float value = (float) raw;
            if (value < min || value > max) {
                float clamped = PocketStackConfig.clampFloat(value, defaultValue, min, max);
                logger.warn("PocketStack config '{}'={} is out of range [{}..{}]; clamping to {}.", key, value, min, max, clamped);
                return clamped;
            }
            return value;
        } catch (NumberFormatException ex) {
            logger.warn("PocketStack config '{}' has invalid float value; using default {}.", key, defaultValue);
            return defaultValue;
        }
    }
}
