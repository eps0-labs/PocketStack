package io.github.eps0labs.pocketstack.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PocketStackConfigLoaderTest {
    @TempDir
    Path tempDir;

    @Test
    void createsDefaultConfigFileWhenMissing() throws Exception {
        Path configPath = tempDir.resolve("config").resolve(PocketStackConfigLoader.FILE_NAME);
        PocketStackConfigLoader loader = new PocketStackConfigLoader(configPath);

        PocketStackConfig loaded = loader.load();

        assertEquals(PocketStackConfig.defaults(), loaded);
        assertTrue(Files.exists(configPath));

        JsonObject json = JsonParser.parseString(Files.readString(configPath, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(PocketStackConfig.CURRENT_SCHEMA_VERSION, json.get("schemaVersion").getAsInt());
        assertEquals(PocketStackConfig.DEFAULT_SEARCH_RADIUS, json.get("searchRadius").getAsInt());
    }

    @Test
    void savesAndReloadsValidCustomConfig() {
        Path configPath = tempDir.resolve(PocketStackConfigLoader.FILE_NAME);
        PocketStackConfigLoader loader = new PocketStackConfigLoader(configPath);
        PocketStackConfig custom = new PocketStackConfig(
            PocketStackConfig.CURRENT_SCHEMA_VERSION,
            12,
            false,
            true,
            750,
            false,
            false,
            40,
            false,
            0.25f
        );

        loader.save(custom);
        PocketStackConfig reloaded = loader.load();

        assertEquals(custom, reloaded);
    }

    @Test
    void clampsOutOfRangeAndOverflowNumericValues() throws Exception {
        Path configPath = tempDir.resolve(PocketStackConfigLoader.FILE_NAME);
        Files.writeString(
            configPath,
            """
            {
              "schemaVersion": 1,
              "searchRadius": 0,
              "matchComponentsStrict": true,
              "includeHotbar": false,
              "cooldownMs": 999999999999,
              "blockDropOnPinnedSlots": true,
              "enableFlyingVisuals": true,
              "maxVisualTrails": -5,
              "enableSoundFeedback": true,
              "soundVolume": 2.75
            }
            """,
            StandardCharsets.UTF_8
        );

        PocketStackConfig lowHigh = new PocketStackConfigLoader(configPath).load();
        assertEquals(PocketStackConfig.MIN_SEARCH_RADIUS, lowHigh.searchRadius());
        assertEquals(PocketStackConfig.MAX_COOLDOWN_MS, lowHigh.cooldownMs());
        assertEquals(PocketStackConfig.MIN_VISUAL_TRAILS, lowHigh.maxVisualTrails());
        assertEquals(PocketStackConfig.MAX_SOUND_VOLUME, lowHigh.soundVolume());

        Files.writeString(
            configPath,
            """
            {
              "schemaVersion": 1,
              "searchRadius": 99,
              "matchComponentsStrict": false,
              "includeHotbar": true,
              "cooldownMs": 10,
              "blockDropOnPinnedSlots": false,
              "enableFlyingVisuals": false,
              "maxVisualTrails": 512,
              "enableSoundFeedback": false,
              "soundVolume": -0.5
            }
            """,
            StandardCharsets.UTF_8
        );

        PocketStackConfig highLow = new PocketStackConfigLoader(configPath).load();
        assertEquals(PocketStackConfig.MAX_SEARCH_RADIUS, highLow.searchRadius());
        assertEquals(PocketStackConfig.MIN_COOLDOWN_MS, highLow.cooldownMs());
        assertEquals(PocketStackConfig.MAX_VISUAL_TRAILS, highLow.maxVisualTrails());
        assertEquals(PocketStackConfig.MIN_SOUND_VOLUME, highLow.soundVolume());
    }

    @Test
    void fallsBackSafelyOnPartialAndInvalidTypedFields() throws Exception {
        Path configPath = tempDir.resolve(PocketStackConfigLoader.FILE_NAME);
        Files.writeString(
            configPath,
            """
            {
              "schemaVersion": 1,
              "searchRadius": "eight",
              "matchComponentsStrict": false,
              "includeHotbar": "yes",
              "cooldownMs": 300.5,
              "maxVisualTrails": 16
            }
            """,
            StandardCharsets.UTF_8
        );

        PocketStackConfig loaded = new PocketStackConfigLoader(configPath).load();

        assertEquals(PocketStackConfig.CURRENT_SCHEMA_VERSION, loaded.schemaVersion());
        assertEquals(PocketStackConfig.DEFAULT_SEARCH_RADIUS, loaded.searchRadius());
        assertFalse(loaded.matchComponentsStrict());
        assertEquals(PocketStackConfig.DEFAULT_INCLUDE_HOTBAR, loaded.includeHotbar());
        assertEquals(PocketStackConfig.DEFAULT_COOLDOWN_MS, loaded.cooldownMs());
        assertEquals(PocketStackConfig.DEFAULT_BLOCK_DROP_ON_PINNED_SLOTS, loaded.blockDropOnPinnedSlots());
        assertEquals(PocketStackConfig.DEFAULT_ENABLE_FLYING_VISUALS, loaded.enableFlyingVisuals());
        assertEquals(16, loaded.maxVisualTrails());
        assertEquals(PocketStackConfig.DEFAULT_ENABLE_SOUND_FEEDBACK, loaded.enableSoundFeedback());
        assertEquals(PocketStackConfig.DEFAULT_SOUND_VOLUME, loaded.soundVolume());
    }

    @Test
    void fallsBackToDefaultsOnCorruptedJsonWithoutOverwritingFile() throws Exception {
        Path configPath = tempDir.resolve(PocketStackConfigLoader.FILE_NAME);
        String corrupted = "{ this is not valid json";
        Files.writeString(configPath, corrupted, StandardCharsets.UTF_8);

        PocketStackConfig loaded = new PocketStackConfigLoader(configPath).load();

        assertEquals(PocketStackConfig.defaults(), loaded);
        assertEquals(corrupted, Files.readString(configPath, StandardCharsets.UTF_8));
    }

    @Test
    void fallsBackToDefaultsOnNonObjectRoot() throws Exception {
        Path configPath = tempDir.resolve(PocketStackConfigLoader.FILE_NAME);
        Files.writeString(configPath, "[1, 2, 3]", StandardCharsets.UTF_8);

        PocketStackConfig loaded = new PocketStackConfigLoader(configPath).load();

        assertEquals(PocketStackConfig.defaults(), loaded);
    }

    @Test
    void normalizesFutureOrMissingSchemaVersionWhileKeepingValidFields() throws Exception {
        Path configPath = tempDir.resolve(PocketStackConfigLoader.FILE_NAME);
        Files.writeString(
            configPath,
            """
            {
              "schemaVersion": 99,
              "searchRadius": 14,
              "includeHotbar": true
            }
            """,
            StandardCharsets.UTF_8
        );

        PocketStackConfig loaded = new PocketStackConfigLoader(configPath).load();

        assertEquals(PocketStackConfig.CURRENT_SCHEMA_VERSION, loaded.schemaVersion());
        assertEquals(14, loaded.searchRadius());
        assertTrue(loaded.includeHotbar());
    }

    @Test
    void recordConstructorClampsAndSanitizesDirectInputs() {
        PocketStackConfig config = new PocketStackConfig(
            42,
            -10,
            false,
            true,
            50000,
            false,
            false,
            -3,
            false,
            Float.NaN
        );

        assertEquals(PocketStackConfig.CURRENT_SCHEMA_VERSION, config.schemaVersion());
        assertEquals(PocketStackConfig.MIN_SEARCH_RADIUS, config.searchRadius());
        assertEquals(PocketStackConfig.MAX_COOLDOWN_MS, config.cooldownMs());
        assertEquals(PocketStackConfig.MIN_VISUAL_TRAILS, config.maxVisualTrails());
        assertEquals(PocketStackConfig.DEFAULT_SOUND_VOLUME, config.soundVolume());
    }
}
