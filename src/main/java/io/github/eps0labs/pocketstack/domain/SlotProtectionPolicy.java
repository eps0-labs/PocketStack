package io.github.eps0labs.pocketstack.domain;

import java.util.Objects;

@FunctionalInterface
public interface SlotProtectionPolicy {
    int HOTBAR_MIN_SLOT = 0;
    int HOTBAR_MAX_SLOT = 8;
    int PLAYER_MIN_SLOT = 0;
    int PLAYER_MAX_SLOT = 35;

    boolean isProtected(int slotIndex, SlotSnapshot slot);

    default SlotProtectionPolicy or(SlotProtectionPolicy other) {
        Objects.requireNonNull(other, "other");
        return (slotIndex, slot) -> this.isProtected(slotIndex, slot) || other.isProtected(slotIndex, slot);
    }

    static SlotProtectionPolicy none() {
        return (slotIndex, slot) -> false;
    }

    static SlotProtectionPolicy hotbarExcluded() {
        return (slotIndex, slot) -> slotIndex >= HOTBAR_MIN_SLOT && slotIndex <= HOTBAR_MAX_SLOT;
    }

    static SlotProtectionPolicy pinnedBitmask(long pinnedSlotBitmask) {
        return (slotIndex, slot) ->
            slotIndex >= PLAYER_MIN_SLOT
                && slotIndex <= PLAYER_MAX_SLOT
                && (pinnedSlotBitmask & (1L << slotIndex)) != 0L;
    }

    static SlotProtectionPolicy standard(boolean includeHotbar, long pinnedSlotBitmask) {
        SlotProtectionPolicy pinned = pinnedBitmask(pinnedSlotBitmask);
        return includeHotbar ? pinned : hotbarExcluded().or(pinned);
    }
}
