package io.github.eps0labs.pocketstack.server;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

public final class PlayerCooldownGuard {
    private final LongSupplier clockMs;
    private final ConcurrentHashMap<UUID, Long> lastAcceptedMs = new ConcurrentHashMap<>();

    public PlayerCooldownGuard() {
        this(() -> System.nanoTime() / 1_000_000L);
    }

    public PlayerCooldownGuard(LongSupplier clockMs) {
        this.clockMs = Objects.requireNonNull(clockMs, "clockMs");
    }

    public boolean tryAcquire(UUID playerId, long cooldownMs) {
        Objects.requireNonNull(playerId, "playerId");
        long effectiveCooldown = Math.max(0L, cooldownMs);
        long now = clockMs.getAsLong();

        AtomicBoolean acquired = new AtomicBoolean(false);
        lastAcceptedMs.compute(playerId, (id, previous) -> {
            if (previous == null || (now - previous) >= effectiveCooldown) {
                acquired.set(true);
                return now;
            }
            return previous;
        });
        return acquired.get();
    }

    public void clear(UUID playerId) {
        if (playerId != null) {
            lastAcceptedMs.remove(playerId);
        }
    }

    public void clearAll() {
        lastAcceptedMs.clear();
    }

    public int trackedPlayerCount() {
        return lastAcceptedMs.size();
    }
}
