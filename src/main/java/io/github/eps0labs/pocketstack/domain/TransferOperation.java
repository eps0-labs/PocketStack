package io.github.eps0labs.pocketstack.domain;

import java.util.Objects;

public record TransferOperation(
    int sourcePlayerSlot,
    String targetContainerId,
    int targetContainerSlot,
    ItemKey item,
    int quantity,
    boolean toppedExistingStack
) {
    public TransferOperation {
        if (sourcePlayerSlot < 0) {
            throw new IllegalArgumentException("sourcePlayerSlot must be >= 0: " + sourcePlayerSlot);
        }
        Objects.requireNonNull(targetContainerId, "targetContainerId");
        if (targetContainerId.isBlank()) {
            throw new IllegalArgumentException("targetContainerId must not be blank");
        }
        if (targetContainerSlot < 0) {
            throw new IllegalArgumentException("targetContainerSlot must be >= 0: " + targetContainerSlot);
        }
        Objects.requireNonNull(item, "item");
        if (quantity < 1) {
            throw new IllegalArgumentException("quantity must be >= 1: " + quantity);
        }
    }
}
