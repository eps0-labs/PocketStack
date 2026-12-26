package io.github.eps0labs.pocketstack.domain;

import java.util.Objects;

public record BezierPoint(double x, double y, double z) {
    public BezierPoint {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException(
                "BezierPoint coordinates must be finite: (" + x + ", " + y + ", " + z + ")"
            );
        }
    }

    public static BezierPoint arcApex(BezierPoint start, BezierPoint end, double liftY) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        if (!Double.isFinite(liftY)) {
            throw new IllegalArgumentException("liftY must be finite: " + liftY);
        }
        return new BezierPoint(
            (start.x + end.x) * 0.5,
            Math.max(start.y, end.y) + liftY,
            (start.z + end.z) * 0.5
        );
    }

    public static BezierPoint quadratic(BezierPoint p0, BezierPoint p1, BezierPoint p2, double t) {
        Objects.requireNonNull(p0, "p0");
        Objects.requireNonNull(p1, "p1");
        Objects.requireNonNull(p2, "p2");
        double clampedT = Math.max(0.0, Math.min(1.0, t));
        double oneMinusT = 1.0 - clampedT;
        double w0 = oneMinusT * oneMinusT;
        double w1 = 2.0 * oneMinusT * clampedT;
        double w2 = clampedT * clampedT;

        return new BezierPoint(
            w0 * p0.x + w1 * p1.x + w2 * p2.x,
            w0 * p0.y + w1 * p1.y + w2 * p2.y,
            w0 * p0.z + w1 * p1.z + w2 * p2.z
        );
    }
}
