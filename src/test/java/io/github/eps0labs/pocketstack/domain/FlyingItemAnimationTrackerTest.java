package io.github.eps0labs.pocketstack.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlyingItemAnimationTrackerTest {
    private static final double EPSILON = 1e-6;

    @Test
    void quadraticBezierMatchesExactEndpointsAndMidpointApexElevation() {
        BezierPoint p0 = new BezierPoint(0.0, 64.9, 0.0);
        BezierPoint p2 = new BezierPoint(4.0, 64.9, 2.0);
        BezierPoint p1 = BezierPoint.arcApex(p0, p2, FlyingItemAnimationTracker.DEFAULT_APEX_LIFT_Y);

        assertEquals(2.0, p1.x(), EPSILON);
        assertEquals(66.0, p1.y(), EPSILON); // 64.9 + 1.1
        assertEquals(1.0, p1.z(), EPSILON);

        BezierPoint start = BezierPoint.quadratic(p0, p1, p2, 0.0);
        assertEquals(p0.x(), start.x(), EPSILON);
        assertEquals(p0.y(), start.y(), EPSILON);
        assertEquals(p0.z(), start.z(), EPSILON);

        BezierPoint end = BezierPoint.quadratic(p0, p1, p2, 1.0);
        assertEquals(p2.x(), end.x(), EPSILON);
        assertEquals(p2.y(), end.y(), EPSILON);
        assertEquals(p2.z(), end.z(), EPSILON);

        // At t = 0.5: P(0.5) = 0.25*P0 + 0.5*P1 + 0.25*P2 -> midpoint lifted by +0.5 * 1.1 = +0.55
        BezierPoint mid = BezierPoint.quadratic(p0, p1, p2, 0.5);
        assertEquals(2.0, mid.x(), EPSILON);
        assertEquals(64.9 + 0.55, mid.y(), EPSILON);
        assertEquals(1.0, mid.z(), EPSILON);

        // Clamping out-of-range t stays within endpoints
        assertEquals(start, BezierPoint.quadratic(p0, p1, p2, -0.5));
        assertEquals(end, BezierPoint.quadratic(p0, p1, p2, 1.75));
    }

    @Test
    void arcApexLiftsAboveHigherEndpointForUnevenElevations() {
        BezierPoint lowPlayer = new BezierPoint(1.0, 60.9, 1.0);
        BezierPoint highChest = new BezierPoint(5.0, 64.5, 1.0);
        BezierPoint apex = BezierPoint.arcApex(lowPlayer, highChest, 1.1);

        assertEquals(3.0, apex.x(), EPSILON);
        assertEquals(65.6, apex.y(), EPSILON);
        BezierPoint mid = BezierPoint.quadratic(lowPlayer, apex, highChest, 0.5);
        assertTrue(mid.y() > (lowPlayer.y() + highChest.y()) * 0.5);
    }

    @Test
    void appliesPerItemStaggerScaleDownAndExpirationCleanup() {
        FlyingItemAnimationTracker<String> tracker = new FlyingItemAnimationTracker<>(400L, 40L, 1.1);
        BezierPoint origin = new BezierPoint(0.0, 64.9, 0.0);
        List<FlyingItemAnimationTracker.SpawnSpec<String>> specs = List.of(
            new FlyingItemAnimationTracker.SpawnSpec<>("cobble", new BezierPoint(4.0, 64.5, 0.0)),
            new FlyingItemAnimationTracker.SpawnSpec<>("iron", new BezierPoint(0.0, 64.5, 4.0)),
            new FlyingItemAnimationTracker.SpawnSpec<>("diamond", new BezierPoint(-4.0, 64.5, 0.0))
        );

        tracker.spawnBatch(origin, specs, 1_000L);
        assertEquals(3, tracker.pendingOrActiveCount());

        // At t0 = 1000ms: only item 0 is active (t = 0.0); items 1 & 2 are still staggered
        List<FlyingItemAnimationTracker.ActiveSample<String>> atStart = tracker.sampleActive(1_000L);
        assertEquals(1, atStart.size());
        assertEquals("cobble", atStart.get(0).payload());
        assertEquals(0.0, atStart.get(0).progress(), EPSILON);
        assertEquals(FlyingItemAnimationTracker.BASE_SCALE, atStart.get(0).scale(), 1e-5f);

        // At 1050ms: item 0 (elapsed 50ms) and item 1 (elapsed 10ms) active; item 2 starts at 1080ms
        List<FlyingItemAnimationTracker.ActiveSample<String>> at50 = tracker.sampleActive(1_050L);
        assertEquals(List.of("cobble", "iron"), at50.stream().map(FlyingItemAnimationTracker.ActiveSample::payload).toList());

        // At 1360ms: item 0 is at t = 0.9 (shrinking smoothly near arrival)
        List<FlyingItemAnimationTracker.ActiveSample<String>> at360 = tracker.sampleActive(1_360L);
        assertEquals(3, at360.size());
        float cobbleScale = at360.get(0).scale();
        assertTrue(cobbleScale < FlyingItemAnimationTracker.BASE_SCALE);
        assertTrue(cobbleScale > FlyingItemAnimationTracker.MIN_ARRIVAL_SCALE);

        // At 1420ms: item 0 expired (1000+400=1400) and pruned; items 1 & 2 remain active
        List<FlyingItemAnimationTracker.ActiveSample<String>> at420 = tracker.sampleActive(1_420L);
        assertEquals(List.of("iron", "diamond"), at420.stream().map(FlyingItemAnimationTracker.ActiveSample::payload).toList());
        assertEquals(2, tracker.pendingOrActiveCount());

        // At 1500ms: all items expired (last ends at 1080+400=1480) and pruned completely
        assertTrue(tracker.sampleActive(1_500L).isEmpty());
        assertEquals(0, tracker.pendingOrActiveCount());
    }

    @Test
    void clearDiscardsPendingAndActiveAnimationsImmediately() {
        FlyingItemAnimationTracker<String> tracker = new FlyingItemAnimationTracker<>();
        tracker.spawnBatch(
            new BezierPoint(0.0, 64.9, 0.0),
            List.of(new FlyingItemAnimationTracker.SpawnSpec<>("pearl", new BezierPoint(2.0, 64.5, 2.0))),
            500L
        );
        assertEquals(1, tracker.pendingOrActiveCount());

        tracker.clear();

        assertEquals(0, tracker.pendingOrActiveCount());
        assertTrue(tracker.sampleActive(600L).isEmpty());
    }
}
