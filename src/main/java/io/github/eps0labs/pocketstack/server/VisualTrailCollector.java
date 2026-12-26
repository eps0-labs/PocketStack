package io.github.eps0labs.pocketstack.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

public final class VisualTrailCollector<K, P, V> {
    private final int maxEntries;
    private final Set<TrailKey<K, P>> seenKeys = new HashSet<>();
    private final List<V> entries;

    public VisualTrailCollector(int maxEntries) {
        this.maxEntries = Math.max(0, maxEntries);
        this.entries = new ArrayList<>(this.maxEntries);
    }

    public boolean offer(K itemKey, P targetKey, Supplier<V> entryFactory) {
        Objects.requireNonNull(itemKey, "itemKey");
        Objects.requireNonNull(targetKey, "targetKey");
        Objects.requireNonNull(entryFactory, "entryFactory");

        if (maxEntries == 0 || entries.size() >= maxEntries) {
            return false;
        }
        TrailKey<K, P> dedupKey = new TrailKey<>(itemKey, targetKey);
        if (!seenKeys.add(dedupKey)) {
            return false;
        }

        V value = entryFactory.get();
        if (value == null) {
            seenKeys.remove(dedupKey);
            return false;
        }
        entries.add(value);
        return true;
    }

    public boolean isFull() {
        return entries.size() >= maxEntries;
    }

    public int size() {
        return entries.size();
    }

    public int maxEntries() {
        return maxEntries;
    }

    public List<V> build() {
        return List.copyOf(entries);
    }

    private record TrailKey<K, P>(K itemKey, P targetKey) {
    }
}
