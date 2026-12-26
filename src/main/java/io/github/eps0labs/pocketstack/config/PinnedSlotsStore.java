package io.github.eps0labs.pocketstack.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

public final class PinnedSlotsStore {
    public static final String FILE_NAME = "pocketstack-pins.json";
    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final int MIN_SLOT_INDEX = 0;
    public static final int MAX_SLOT_INDEX = 35;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path storagePath;
    private final Logger logger;
    private final NavigableSet<Integer> pinnedSlots = new TreeSet<>();

    public PinnedSlotsStore(Path storagePath) {
        this(storagePath, LoggerFactory.getLogger(PinnedSlotsStore.class));
    }

    public PinnedSlotsStore(Path storagePath, Logger logger) {
        this.storagePath = Objects.requireNonNull(storagePath, "storagePath");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public Path getStoragePath() {
        return storagePath;
    }

    public static boolean isValidSlotIndex(int slotIndex) {
        return slotIndex >= MIN_SLOT_INDEX && slotIndex <= MAX_SLOT_INDEX;
    }

    public synchronized void load() {
        pinnedSlots.clear();

        if (!Files.exists(storagePath)) {
            return;
        }

        final String raw;
        try {
            raw = Files.readString(storagePath, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            logger.warn("Failed to read PocketStack pinned slots file; starting with empty pins.", ex);
            return;
        }

        final JsonElement parsed;
        try {
            parsed = JsonParser.parseString(raw);
        } catch (JsonParseException ex) {
            logger.warn("Corrupted PocketStack pinned slots JSON; starting with empty pins.", ex);
            return;
        }

        if (parsed == null || !parsed.isJsonObject()) {
            logger.warn("PocketStack pinned slots root is not a JSON object; starting with empty pins.");
            return;
        }

        JsonObject root = parsed.getAsJsonObject();
        validateSchemaVersion(root);

        JsonElement slotsElement = root.get("pinnedSlots");
        if (slotsElement == null || !slotsElement.isJsonArray()) {
            logger.warn("PocketStack pinned slots missing valid 'pinnedSlots' array; starting with empty pins.");
            return;
        }

        JsonArray slotsArray = slotsElement.getAsJsonArray();
        for (JsonElement entry : slotsArray) {
            if (entry == null || !entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isNumber()) {
                logger.warn("Ignoring non-numeric slot entry in PocketStack pinned slots.");
                continue;
            }
            try {
                BigDecimal decimal = entry.getAsBigDecimal();
                int slotIndex = decimal.intValueExact();
                if (!isValidSlotIndex(slotIndex)) {
                    logger.warn(
                        "Ignoring out-of-range pinned slot index {} (valid range: {}..{}).",
                        slotIndex,
                        MIN_SLOT_INDEX,
                        MAX_SLOT_INDEX
                    );
                    continue;
                }
                pinnedSlots.add(slotIndex);
            } catch (ArithmeticException | NumberFormatException ex) {
                logger.warn("Ignoring invalid integer slot entry in PocketStack pinned slots.");
            }
        }
    }

    public synchronized void save() {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", CURRENT_SCHEMA_VERSION);

        JsonArray slotsArray = new JsonArray();
        for (int slotIndex : pinnedSlots) {
            slotsArray.add(slotIndex);
        }
        root.add("pinnedSlots", slotsArray);

        try {
            Path parent = storagePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(storagePath, GSON.toJson(root) + "\n", StandardCharsets.UTF_8);
        } catch (IOException ex) {
            logger.warn("Failed to save PocketStack pinned slots file.", ex);
        }
    }

    public synchronized boolean isPinned(int slotIndex) {
        return isValidSlotIndex(slotIndex) && pinnedSlots.contains(slotIndex);
    }

    public synchronized boolean setPinned(int slotIndex, boolean pinned) {
        if (!isValidSlotIndex(slotIndex)) {
            logger.warn(
                "Rejected pin update for out-of-range slot index {} (valid range: {}..{}).",
                slotIndex,
                MIN_SLOT_INDEX,
                MAX_SLOT_INDEX
            );
            return false;
        }
        return pinned ? pinnedSlots.add(slotIndex) : pinnedSlots.remove(slotIndex);
    }

    public synchronized boolean toggle(int slotIndex) {
        if (!isValidSlotIndex(slotIndex)) {
            logger.warn(
                "Rejected pin toggle for out-of-range slot index {} (valid range: {}..{}).",
                slotIndex,
                MIN_SLOT_INDEX,
                MAX_SLOT_INDEX
            );
            return false;
        }
        if (pinnedSlots.contains(slotIndex)) {
            pinnedSlots.remove(slotIndex);
            return false;
        }
        pinnedSlots.add(slotIndex);
        return true;
    }

    public synchronized void clear() {
        pinnedSlots.clear();
    }

    public synchronized Set<Integer> getPinnedSlots() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(pinnedSlots));
    }

    public synchronized long toBitmask() {
        long bitmask = 0L;
        for (int slotIndex : pinnedSlots) {
            bitmask |= (1L << slotIndex);
        }
        return bitmask;
    }

    public static Set<Integer> fromBitmask(long bitmask) {
        Set<Integer> slots = new LinkedHashSet<>();
        for (int slotIndex = MIN_SLOT_INDEX; slotIndex <= MAX_SLOT_INDEX; slotIndex++) {
            if ((bitmask & (1L << slotIndex)) != 0L) {
                slots.add(slotIndex);
            }
        }
        return Collections.unmodifiableSet(slots);
    }

    private void validateSchemaVersion(JsonObject root) {
        JsonElement versionEl = root.get("schemaVersion");
        if (versionEl == null || !versionEl.isJsonPrimitive() || !versionEl.getAsJsonPrimitive().isNumber()) {
            logger.warn(
                "PocketStack pinned slots missing valid 'schemaVersion'; migrating with schemaVersion={}.",
                CURRENT_SCHEMA_VERSION
            );
            return;
        }

        try {
            int parsedVersion = versionEl.getAsBigDecimal().intValueExact();
            if (parsedVersion != CURRENT_SCHEMA_VERSION) {
                logger.warn(
                    "PocketStack pinned slots schemaVersion={} differs from supported version {}; loading valid slots safely.",
                    parsedVersion,
                    CURRENT_SCHEMA_VERSION
                );
            }
        } catch (ArithmeticException | NumberFormatException ex) {
            logger.warn(
                "PocketStack pinned slots has non-integer 'schemaVersion'; migrating with schemaVersion={}.",
                CURRENT_SCHEMA_VERSION
            );
        }
    }
}
