package com.guardianvillager.client;

import com.guardianvillager.ProjectionClock;
import com.guardianvillager.ProjectionControl;
import com.guardianvillager.ProjectionMotion;
import com.guardianvillager.ProjectionNet;

/** Hold the projection when moving between worlds in the same client session. */
public final class ProjectionContinuity {
    private static volatile boolean carried;
    private static ProjectionMotion mirror;
    private ProjectionContinuity() {}

    public static boolean keepSession() {
        if (!ProjectionClock.enabled()) return ProjectionNet.beginSession();
        carried = true;
        ProjectionView.clearScene();
        return true;
    }

    public static void leaveWorld() {
        carried = ProjectionClock.enabled();
        ProjectionView.clearScene();
    }

    public static synchronized ProjectionMotion select(ProjectionMotion incoming) {
        if (!incoming.enabled && ProjectionControl.consumeRecall()) {carried=false;mirror=null;return incoming;}
        if (incoming.enabled && !ProjectionResilience.valid(incoming)) return mirror == null ? new ProjectionMotion() : new ProjectionMotion().copyFrom(mirror);
        if (incoming.enabled) {
            carried = false;
            mirror = new ProjectionMotion().copyFrom(incoming);
            ProjectionControl.clear();
            return incoming;
        }
        if (carried && ProjectionNet.MOTION.enabled) return ProjectionNet.MOTION;
        if (carried && mirror != null) return new ProjectionMotion().copyFrom(mirror);
        mirror=null;
        return incoming;
    }

    public static boolean useWorldView(Object level) { return level != null && !carried; }
    public static boolean allowDimension(boolean matches) { return matches || carried; }
    public static Object viewMatrix(Object matrix) { return carried ? null : matrix; }

    public static boolean carried() {return carried;}
    public static synchronized ProjectionMotion snapshot() {return mirror == null ? null : new ProjectionMotion().copyFrom(mirror);}
}
