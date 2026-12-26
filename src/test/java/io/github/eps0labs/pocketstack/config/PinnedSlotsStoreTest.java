package io.github.eps0labs.pocketstack.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinnedSlotsStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void missingFileStartsEmptyAndSavesSortedWithSchemaVersion() throws Exception {
        Path pinsPath = tempDir.resolve("config").resolve(PinnedSlotsStore.FILE_NAME);
        PinnedSlotsStore store = new PinnedSlotsStore(pinsPath);

        store.load();
        assertTrue(store.getPinnedSlots().isEmpty());

        assertTrue(store.setPinned(35, true));
        assertTrue(store.setPinned(0, true));
        assertTrue(store.setPinned(12, true));
        assertFalse(store.setPinned(12, true));
        store.save();

        JsonObject json = JsonParser.parseString(Files.readString(pinsPath, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(PinnedSlotsStore.CURRENT_SCHEMA_VERSION, json.get("schemaVersion").getAsInt());
        JsonArray slots = json.getAsJsonArray("pinnedSlots");
        assertEquals(3, slots.size());
        assertEquals(0, slots.get(0).getAsInt());
        assertEquals(12, slots.get(1).getAsInt());
        assertEquals(35, slots.get(2).getAsInt());

        PinnedSlotsStore reloaded = new PinnedSlotsStore(pinsPath);
        reloaded.load();
        assertEquals(List.of(0, 12, 35), List.copyOf(reloaded.getPinnedSlots()));
    }

    @Test
    void toggleAndSetPinnedEnforceValidSlotBounds() {
        Path pinsPath = tempDir.resolve(PinnedSlotsStore.FILE_NAME);
        PinnedSlotsStore store = new PinnedSlotsStore(pinsPath);

        assertTrue(store.toggle(0));
        assertTrue(store.isPinned(0));
        assertFalse(store.toggle(0));
        assertFalse(store.isPinned(0));

        assertTrue(store.toggle(35));
        assertTrue(store.isPinned(35));

        assertFalse(store.toggle(-1));
        assertFalse(store.toggle(36));
        assertFalse(store.setPinned(-5, true));
        assertFalse(store.setPinned(100, true));
        assertFalse(store.isPinned(-1));
        assertFalse(store.isPinned(36));
        assertEquals(Set.of(35), store.getPinnedSlots());
    }

    @Test
    void loadFiltersInvalidEntriesDuplicatesAndOutOfRangeSlots() throws Exception {
        Path pinsPath = tempDir.resolve(PinnedSlotsStore.FILE_NAME);
        Files.writeString(
            pinsPath,
            """
            {
              "schemaVersion": 1,
              "pinnedSlots": [35, -1, 0, 36, "bad", 1.5, null, true, 0, 12, 999999999999]
            }
            """,
            StandardCharsets.UTF_8
        );

        PinnedSlotsStore store = new PinnedSlotsStore(pinsPath);
        store.load();

        assertEquals(List.of(0, 12, 35), List.copyOf(store.getPinnedSlots()));
    }

    @Test
    void corruptedJsonResetsPinsSafelyWithoutCrashing() throws Exception {
        Path pinsPath = tempDir.resolve(PinnedSlotsStore.FILE_NAME);
        PinnedSlotsStore store = new PinnedSlotsStore(pinsPath);
        store.setPinned(4, true);

        Files.writeString(pinsPath, "{ corrupted", StandardCharsets.UTF_8);
        store.load();

        assertTrue(store.getPinnedSlots().isEmpty());
    }

    @Test
    void handlesMissingSchemaVersionAndNonArrayPinnedSlotsSafely() throws Exception {
        Path pinsPath = tempDir.resolve(PinnedSlotsStore.FILE_NAME);
        Files.writeString(
            pinsPath,
            """
            {
              "pinnedSlots": [8, 2]
            }
            """,
            StandardCharsets.UTF_8
        );

        PinnedSlotsStore store = new PinnedSlotsStore(pinsPath);
        store.load();
        assertEquals(List.of(2, 8), List.copyOf(store.getPinnedSlots()));

        Files.writeString(
            pinsPath,
            """
            {
              "schemaVersion": 1,
              "pinnedSlots": "not-an-array"
            }
            """,
            StandardCharsets.UTF_8
        );
        store.load();
        assertTrue(store.getPinnedSlots().isEmpty());
    }

    @Test
    void bitmaskRoundTripsValidSlotsAndIgnoresOutOfRangeBits() {
        Path pinsPath = tempDir.resolve(PinnedSlotsStore.FILE_NAME);
        PinnedSlotsStore store = new PinnedSlotsStore(pinsPath);
        store.setPinned(0, true);
        store.setPinned(8, true);
        store.setPinned(9, true);
        store.setPinned(35, true);

        long mask = store.toBitmask();
        long maskWithExtraBits = mask | (1L << 36) | (1L << 48) | (1L << 63);

        assertEquals(List.of(0, 8, 9, 35), List.copyOf(PinnedSlotsStore.fromBitmask(maskWithExtraBits)));
    }
}
