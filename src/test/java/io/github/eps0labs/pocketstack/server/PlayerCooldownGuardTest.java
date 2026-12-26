package io.github.eps0labs.pocketstack.server;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerCooldownGuardTest {
    @Test
    void enforcesCooldownWindowAndExactBoundaryWithFakeClock() {
        AtomicLong clockMs = new AtomicLong(1_000L);
        PlayerCooldownGuard guard = new PlayerCooldownGuard(clockMs::get);
        UUID playerId = UUID.fromString("00000000-0000-0000-0000-000000000001");

        assertTrue(guard.tryAcquire(playerId, 300L));
        assertFalse(guard.tryAcquire(playerId, 300L));

        clockMs.set(1_299L);
        assertFalse(guard.tryAcquire(playerId, 300L));

        clockMs.set(1_300L);
        assertTrue(guard.tryAcquire(playerId, 300L));

        clockMs.set(1_599L);
        assertFalse(guard.tryAcquire(playerId, 300L));

        clockMs.set(1_600L);
        assertTrue(guard.tryAcquire(playerId, 300L));
    }

    @Test
    void isolatesCooldownPerPlayerAndClearsOnDisconnect() {
        AtomicLong clockMs = new AtomicLong(5_000L);
        PlayerCooldownGuard guard = new PlayerCooldownGuard(clockMs::get);
        UUID playerA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        UUID playerB = UUID.fromString("00000000-0000-0000-0000-00000000000b");

        assertTrue(guard.tryAcquire(playerA, 500L));
        assertFalse(guard.tryAcquire(playerA, 500L));
        assertTrue(guard.tryAcquire(playerB, 500L));
        assertEquals(2, guard.trackedPlayerCount());

        guard.clear(playerA);
        assertEquals(1, guard.trackedPlayerCount());
        assertTrue(guard.tryAcquire(playerA, 500L));

        guard.clearAll();
        assertEquals(0, guard.trackedPlayerCount());
    }

    @Test
    void treatsZeroOrNegativeCooldownAsImmediateAllow() {
        AtomicLong clockMs = new AtomicLong(100L);
        PlayerCooldownGuard guard = new PlayerCooldownGuard(clockMs::get);
        UUID playerId = UUID.fromString("00000000-0000-0000-0000-00000000000c");

        assertTrue(guard.tryAcquire(playerId, 0L));
        assertTrue(guard.tryAcquire(playerId, 0L));
        assertTrue(guard.tryAcquire(playerId, -50L));
    }
}
