package io.github.eps0labs.pocketstack.domain;

import java.util.List;
import java.util.Objects;

public record TransferPlan(
    List<TransferOperation> operations,
    int totalItemsMoved,
    int affectedContainerCount
) {
    public TransferPlan {
        Objects.requireNonNull(operations, "operations");
        operations = List.copyOf(operations);
        if (totalItemsMoved < 0) {
            throw new IllegalArgumentException("totalItemsMoved must be >= 0: " + totalItemsMoved);
        }
        if (affectedContainerCount < 0) {
            throw new IllegalArgumentException("affectedContainerCount must be >= 0: " + affectedContainerCount);
        }
    }

    public static TransferPlan empty() {
        return new TransferPlan(List.of(), 0, 0);
    }

    public boolean isEmpty() {
        return operations.isEmpty();
    }
}
