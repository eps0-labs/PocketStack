package io.github.eps0labs.pocketstack.domain;

import java.util.Objects;

public record ItemKey(String itemId, String componentSignature) {
    public ItemKey {
        Objects.requireNonNull(itemId, "itemId");
        if (itemId.isBlank()) {
            throw new IllegalArgumentException("itemId must not be blank");
        }
        componentSignature = componentSignature == null ? "" : componentSignature;
    }

    public static ItemKey of(String itemId) {
        return new ItemKey(itemId, "");
    }

    public boolean matchesContainerRule(ItemKey other, boolean matchComponentsStrict) {
        if (other == null) {
            return false;
        }
        return matchComponentsStrict
            ? this.equals(other)
            : this.itemId.equals(other.itemId);
    }

    public boolean canStackWith(ItemKey other) {
        return other != null && this.equals(other);
    }
}
