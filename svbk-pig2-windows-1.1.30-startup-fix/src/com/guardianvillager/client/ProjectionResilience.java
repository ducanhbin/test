package com.guardianvillager.client;

import com.guardianvillager.ProjectionClock;
import com.guardianvillager.ProjectionMotion;
import com.guardianvillager.ProjectionNet;

/** Restore client clock only from the last authoritative server packet. */
public final class ProjectionResilience {
    private static long lastAttemptNanos;
    private static long recoveries;
    private static long invalidStates;

    private ProjectionResilience() {}

    public static void reconcile() {
        ProjectionMotion motion = ProjectionNet.MOTION.enabled ? ProjectionNet.MOTION : ProjectionContinuity.snapshot();
        if (motion == null || !motion.enabled || ProjectionNet.dimension.isEmpty()) return;
        if (!valid(motion)) {
            invalidStates++;
            motion = ProjectionContinuity.snapshot();
            if (motion == null || !valid(motion)) return;
        }
        boolean healthy = false;
        try {
            ProjectionMotion.Frame frame = ProjectionClock.frame();
            healthy = frame != null && Double.isFinite(frame.x()) && Double.isFinite(frame.y()) && Double.isFinite(frame.z())
                && Float.isFinite(frame.yaw()) && ProjectionNet.dimension.equals(ProjectionClock.dimension());
        } catch (RuntimeException damagedClock) { healthy = false; }
        if (healthy) return;
        long now = System.nanoTime();
        if (now - lastAttemptNanos < 1_000_000_000L && lastAttemptNanos != 0) return;
        lastAttemptNanos = now;
        if (ProjectionClock.accept(motion, ProjectionNet.dimension, ProjectionNet.now(), now)) recoveries++;
    }

    public static boolean valid(ProjectionMotion m) {
        if (m == null) return false;
        for (double value : new double[]{m.hx,m.hy,m.hz,m.fx,m.fy,m.fz,m.tx,m.ty,m.tz,m.baseStride,m.fromYaw,m.toYaw})
            if (!Double.isFinite(value)) return false;
        return true;
    }

    public static void reset() { lastAttemptNanos = 0; }
    public static long recoveries() { return recoveries; }
    public static long invalidStates() { return invalidStates; }
}
