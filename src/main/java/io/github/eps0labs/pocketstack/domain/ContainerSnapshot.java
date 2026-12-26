package io.github.eps0labs.pocketstack.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record ContainerSnapshot(String containerId, double distanceSquared, List<SlotSnapshot> slots) {
    public ContainerSnapshot {
        Objects.requireNonNull(containerId, "containerId");
        if (containerId.isBlank()) {
            throw new IllegalArgumentException("containerId must not be blank");
        }
        if (!Double.isFinite(distanceSquared) || distanceSquared < 0.0) {
            throw new IllegalArgumentException("distanceSquared must be finite and >= 0.0: " + distanceSquared);
        }
        Objects.requireNonNull(slots, "slots");

        Set<Integer> seenIndices = new HashSet<>(slots.size());
        List<SlotSnapshot> normalized = new ArrayList<>(slots.size());
        for (SlotSnapshot slot : slots) {
            Objects.requireNonNull(slot, "slots must not contain null elements");
            if (!seenIndices.add(slot.slotIndex())) {
                throw new IllegalArgumentException(
                    "Duplicate slotIndex " + slot.slotIndex() + " in container '" + containerId + "'"
                );
            }
            normalized.add(slot);
        }
        normalized.sort(Comparator.comparingInt(SlotSnapshot::slotIndex));
        slots = List.copyOf(normalized);
    }
}
