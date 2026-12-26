package io.github.eps0labs.pocketstack.domain;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

public final class FlyingItemAnimationTracker<T> {
    public static final long DEFAULT_DURATION_MS = 400L;
    public static final long DEFAULT_STAGGER_MS = 35L;
    public static final double DEFAULT_APEX_LIFT_Y = 1.1;
    public static final float BASE_SCALE = 0.85f;
    public static final float MIN_ARRIVAL_SCALE = 0.25f;
    public static final float SCALE_SHRINK_START_T = 0.7f;

    private final long durationMs;
    private final long staggerMs;
    private final double apexLiftY;
    private final List<Entry<T>> activeEntries = new ArrayList<>();

    public FlyingItemAnimationTracker() {
        this(DEFAULT_DURATION_MS, DEFAULT_STAGGER_MS, DEFAULT_APEX_LIFT_Y);
    }

    public FlyingItemAnimationTracker(long durationMs, long staggerMs, double apexLiftY) {
        if (durationMs <= 0L) {
            throw new IllegalArgumentException("durationMs must be > 0: " + durationMs);
        }
        if (staggerMs < 0L) {
            throw new IllegalArgumentException("staggerMs must be >= 0: " + staggerMs);
        }
        if (!Double.isFinite(apexLiftY)) {
            throw new IllegalArgumentException("apexLiftY must be finite: " + apexLiftY);
        }
        this.durationMs = durationMs;
        this.staggerMs = staggerMs;
        this.apexLiftY = apexLiftY;
    }

    public synchronized void spawnBatch(BezierPoint origin, List<SpawnSpec<T>> specs, long nowMs) {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(specs, "specs");

        for (int i = 0; i < specs.size(); i++) {
            SpawnSpec<T> spec = Objects.requireNonNull(specs.get(i), "specs must not contain null");
            long startTimeMs = nowMs + (i * staggerMs);
            BezierPoint apex = BezierPoint.arcApex(origin, spec.target(), apexLiftY);
            activeEntries.add(new Entry<>(spec.payload(), origin, apex, spec.target(), startTimeMs, durationMs));
        }
    }

    public synchronized List<ActiveSample<T>> sampleActive(long nowMs) {
        if (activeEntries.isEmpty()) {
            return List.of();
        }

        List<ActiveSample<T>> samples = new ArrayList<>(activeEntries.size());
        Iterator<Entry<T>> iterator = activeEntries.iterator();
        while (iterator.hasNext()) {
            Entry<T> entry = iterator.next();
            long elapsedMs = nowMs - entry.startTimeMs;
            if (elapsedMs < 0L) {
                continue;
            }
            if (elapsedMs >= entry.durationMs) {
                iterator.remove();
                continue;
            }

            double t = (double) elapsedMs / (double) entry.durationMs;
            BezierPoint pos = BezierPoint.quadratic(entry.start, entry.apex, entry.end, t);
            float scale = computeScale(t);
            float spinDegrees = (float) (t * 360.0);
            samples.add(new ActiveSample<>(entry.payload, pos, t, scale, spinDegrees));
        }
        return List.copyOf(samples);
    }

    public synchronized void clear() {
        activeEntries.clear();
    }

    public synchronized int pendingOrActiveCount() {
        return activeEntries.size();
    }

    public static float computeScale(double t) {
        double clampedT = Math.max(0.0, Math.min(1.0, t));
        if (clampedT <= SCALE_SHRINK_START_T) {
            return BASE_SCALE;
        }
        double shrinkProgress = (clampedT - SCALE_SHRINK_START_T) / (1.0 - SCALE_SHRINK_START_T);
        return (float) (BASE_SCALE - (BASE_SCALE - MIN_ARRIVAL_SCALE) * shrinkProgress);
    }

    public record SpawnSpec<T>(T payload, BezierPoint target) {
        public SpawnSpec {
            Objects.requireNonNull(payload, "payload");
            Objects.requireNonNull(target, "target");
        }
    }

    public record ActiveSample<T>(T payload, BezierPoint position, double progress, float scale, float spinDegrees) {
    }

    private record Entry<T>(
        T payload,
        BezierPoint start,
        BezierPoint apex,
        BezierPoint end,
        long startTimeMs,
        long durationMs
    ) {
    }
}
