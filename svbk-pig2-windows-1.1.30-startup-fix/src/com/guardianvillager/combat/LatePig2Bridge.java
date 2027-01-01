package com.guardianvillager.combat;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.nio.file.Path;
import java.security.CodeSource;

/**
 * Only a Forge lifecycle-approved dcmm local singleplayer save can ask the already-started
 * game JVM agent for the exact Pig2 method body. No attach, native code or global
 * JVM settings; the absent-agent path leaves the ordinary combat loop available.
 */
public final class LatePig2Bridge {
    private static final String AGENT = "svbk.agent.SvbkLateAgent";
    private static final String TARGET = "kakiku.pig2mod.entity.Pig2";
    private static final String COMBINED = "sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar";
    private static final String TRANSFORM_RETURNED = "TRANSFORM_RETURNED_RETRANSFORM_COMPLETE";
    private static final String INITIAL_RETURNED = "INITIAL_STOCK_RETURN_PATCHED_CONSUMER_UNVERIFIED";
    private static final String INITIAL_DORMANT = "INITIAL_BODY_DORMANT_SESSION_CLOSED";
    private static volatile Session current;
    private static boolean restoreUnverified;
    private LatePig2Bridge() {}

    private static final class Session {
        final WeakReference<Object> server;
        final Method end;
        final Method status;
        volatile boolean active;
        boolean transformReported, initialReported;
        String last;
        long nextPoll;
        Session(Object server, Method end, Method status) {
            this.server = new WeakReference<>(server);
            this.end = end;
            this.status = status;
        }
    }

    public static synchronized void begin(Object server) {
        if (!QaSwordScope.isQaServer(server)) return;
        if (restoreUnverified) {
            TargetDiagnostics.note("late Pig2 inactive: prior restore not verified; game restart required before another late session");
            return;
        }
        Session previous = current;
        if (previous != null) {
            if (previous.server.get() == server) return;
            // Never authorize a new generation over an unresolved restoration.
            TargetDiagnostics.note("late Pig2 inactive: prior bridge generation not closed");
            return;
        }
        try {
            ClassLoader system = ClassLoader.getSystemClassLoader();
            ClassLoader game = LatePig2Hook.class.getClassLoader();
            if (game == null || game == system || server.getClass().getClassLoader() != game)
                throw new IllegalStateException("not the exact transformed game class loader");
            // The class may be absent, or present without premain. Only the agent
            // itself can verify that it actually owns the intended Instrumentation.
            TargetDiagnostics.note("embedded SVBK current game JVM " + runtimeEvidence());
            Class<?> agent = Class.forName(AGENT, false, system);
            if (agent.getClassLoader() != system || agent.getModule().isNamed())
                throw new IllegalStateException("agent not in the system class loader");
            // Role/source observation only. Agent.begin remains the authority
            // on the exact combined bytes, module and game target.
            Path expected = expectedCombined();
            Module hookModule = LatePig2Hook.class.getModule();
            TargetDiagnostics.note("embedded SVBK current game roles: systemUnnamedAgent=true"
                + " gameLoader=" + game.getClass().getName()
                + " namedGuardianHook=" + (hookModule.isNamed() && "guardianvillager".equals(hookModule.getName()))
                + " systemSourceMatchesCombined=" + sourceMatches(agent, expected)
                + " gameSourceMatchesCombined=" + sourceMatches(LatePig2Hook.class, expected)
                + " (actual child agent verification next)");
            Class<?> target = Class.forName(TARGET, false, game);
            if (target.getClassLoader() != game || target == LatePig2Hook.class)
                throw new IllegalStateException("unexpected target loader");
            Method start = agent.getMethod("begin", Object.class, Class.class, Class.class);
            Method stop = agent.getMethod("end", Object.class);
            Method status = agent.getMethod("status", Object.class);
            if (start.getReturnType() != String.class || stop.getReturnType() != void.class ||
                status.getReturnType() != String.class) throw new IllegalStateException("agent API mismatch");
            Session session = new Session(server, stop, status);
            current = session; // keep stop available even if begin partially fails
            observe(session, start.invoke(null, server, target, LatePig2Hook.class));
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            Throwable actual = unwrap(failure);
            rethrowFatal(actual);
            Session session = current;
            if (session != null && session.server.get() == server) session.active = false;
            TargetDiagnostics.note("embedded SVBK system agent NOT active in current game JVM; predecessor premain does not prove child success; normal Forge LOCAL dcmm combat and renderer fallback remain active; no automatic attach/launch flag used. Pig2 ordinary stages only: " + actual.getClass().getSimpleName());
        }
    }

    /** True only after the exact agent reported transformed bytes + successful retransform return. */
    public static boolean isActive(Object server) {
        Session session = current;
        return session != null && server != null && session.server.get() == server &&
            session.active && QaSwordScope.isQaServer(server);
    }

    /** A read-only status check of the existing generation; never starts or re-arms the agent. */
    public static synchronized void poll(Object server) {
        Session session = current;
        if (session == null || session.server.get() != server || !QaSwordScope.isQaServer(server)) return;
        long now = System.nanoTime();
        if (session.nextPoll != 0 && now - session.nextPoll < 0) return;
        session.nextPoll = now + 1_000_000_000L;
        try {
            observe(session, session.status.invoke(null, server));
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            Throwable actual = unwrap(failure);
            rethrowFatal(actual);
            if (session.active) TargetDiagnostics.note("late Pig2 status unavailable; consumer disabled: " + actual);
            session.active = false;
        }
    }

    private static void observe(Session session, Object response) {
        String state = response instanceof String text ? text : "INVALID_AGENT_STATUS";
        boolean late = state.startsWith(TRANSFORM_RETURNED);
        boolean initial = INITIAL_RETURNED.equals(state);
        session.active = late || initial;
        session.transformReported |= late;
        session.initialReported |= initial;
        if (!state.equals(session.last)) {
            session.last = state;
            TargetDiagnostics.note("late Pig2 state=" + state +
                (session.active ? " (actual injected consumer not yet proven)" : " (ordinary combat remains active)"));
        }
    }

    /** Called only for the exact lifecycle server, with admission already closed. */
    public static synchronized void end(Object server) {
        Session session = current;
        if (session == null || server == null || session.server.get() != server) return;
        session.active = false; // the injected consumer must stop before restoration or dormant-session closure
        try {
            session.end.invoke(null, server);
            Object after = session.status.invoke(null, server);
            if ((session.transformReported && !"RESTORE_RETRANSFORM_COMPLETE_OWN_TRANSFORMER_REMOVED".equals(after)) ||
                (session.initialReported && !INITIAL_DORMANT.equals(after)))
                restoreUnverified = true;
            TargetDiagnostics.note("late Pig2 end status=" + String.valueOf(after));
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            Throwable actual = unwrap(failure);
            rethrowFatal(actual);
            restoreUnverified = true;
            TargetDiagnostics.note("late Pig2 restore unverified; consumer inactive: " + actual);
        } finally {
            current = null;
        }
    }

    // JVM argument evidence is intentionally limited to counts and path-shape
    // checks. Never inspect or log sun.java.command/application/auth arguments.
    private static String runtimeEvidence() {
        long pid = -1;
        boolean childMarker = false;
        int allAgents = -1, combinedAgents = -1;
        try { pid = ProcessHandle.current().pid(); }
        catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable ignored) {}
        try { childMarker = Boolean.getBoolean("Pig2.hukkatsu"); }
        catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable ignored) {}
        try {
            Path expected = expectedCombined();
            allAgents = 0;
            combinedAgents = 0;
            for (String arg : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
                if (arg == null || !arg.startsWith("-javaagent:")) continue;
                allAgents++;
                int eq = arg.lastIndexOf('=');
                if (expected == null || eq <= "-javaagent:".length() ||
                    !arg.substring(eq+1).matches("[0-9a-fA-F]{64}")) continue;
                try {
                    Path actual = Path.of(arg.substring("-javaagent:".length(), eq));
                    if (actual.isAbsolute() && actual.normalize().equals(expected)) combinedAgents++;
                } catch (RuntimeException ignored) {}
            }
        } catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable ignored) { allAgents = -1; combinedAgents = -1; }
        return "pid=" + pid + " pig2RelaunchMarker=" + childMarker
            + " javaagentFlagCount=" + allAgents + " exactCombinedAgentPathFlags=" + combinedAgents
            + " (predecessor premain is not evidence for this JVM)";
    }

    private static Path expectedCombined() {
        try {
            String appdata = System.getenv("APPDATA");
            if (appdata == null || appdata.isBlank()) return null;
            Path p = Path.of(appdata, ".minecraft", "versions", "dcmm", "mods", COMBINED);
            return p.isAbsolute() ? p.normalize() : null;
        } catch (RuntimeException ignored) { return null; }
    }

    /** The system copy usually has file: and SecureJar game copy union: code source. */
    private static boolean sourceMatches(Class<?> type, Path expected) {
        if (type == null || expected == null) return false;
        try {
            CodeSource source = type.getProtectionDomain().getCodeSource();
            if (source == null || source.getLocation() == null) return false;
            URI uri = source.getLocation().toURI();
            if (uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getRawAuthority() != null) return false;
            Path path;
            if ("file".equalsIgnoreCase(uri.getScheme())) {
                path = Path.of(uri);
            } else if ("union".equalsIgnoreCase(uri.getScheme())) {
                String pathPart = uri.getPath();
                int split = pathPart == null ? -1 : pathPart.lastIndexOf('#');
                if (split <= 0 || !pathPart.substring(split+1).matches("[0-9]+!/")) return false;
                String physical = pathPart.substring(0, split);
                if (physical.matches("^/[a-zA-Z]:/.*")) physical = physical.substring(1);
                path = Path.of(physical);
            } else return false;
            return path.isAbsolute() && path.normalize().equals(expected)
                && path.toRealPath().equals(expected) && expected.toRealPath().equals(expected);
        } catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable ignored) { return false; }
    }

    private static Throwable unwrap(Throwable t) {
        return t instanceof InvocationTargetException wrapped && wrapped.getCause() != null ? wrapped.getCause() : t;
    }
    private static void rethrowFatal(Throwable t) {
        if (t instanceof VirtualMachineError fatal) throw fatal;
        if (t instanceof ThreadDeath fatal) throw fatal;
    }
}
