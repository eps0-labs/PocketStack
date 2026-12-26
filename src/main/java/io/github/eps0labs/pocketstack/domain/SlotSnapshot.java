package io.github.eps0labs.pocketstack.domain;

import java.util.Objects;

public record SlotSnapshot(int slotIndex, ItemKey item, int count, int maxStackSize) {
    public SlotSnapshot {
        if (slotIndex < 0) {
            throw new IllegalArgumentException("slotIndex must be >= 0: " + slotIndex);
        }
        if (item == null) {
            if (count != 0) {
                throw new IllegalArgumentException("Empty slot must have count == 0: " + count);
            }
            if (maxStackSize < 0) {
                throw new IllegalArgumentException("maxStackSize must be >= 0: " + maxStackSize);
            }
            maxStackSize = 0;
        } else {
            if (maxStackSize < 1) {
                throw new IllegalArgumentException("Occupied slot maxStackSize must be >= 1: " + maxStackSize);
            }
            if (count < 1 || count > maxStackSize) {
                throw new IllegalArgumentException(
                    "Occupied slot count must be in [1.." + maxStackSize + "]: " + count
                );
            }
        }
    }

    public static SlotSnapshot empty(int slotIndex) {
        return new SlotSnapshot(slotIndex, null, 0, 0);
    }

    public static SlotSnapshot of(int slotIndex, ItemKey item, int count, int maxStackSize) {
        return new SlotSnapshot(slotIndex, Objects.requireNonNull(item, "item"), count, maxStackSize);
    }

    public boolean isEmpty() {
        return item == null;
    }

    public int remainingCapacity() {
        return item == null ? 0 : maxStackSize - count;
    }
}
