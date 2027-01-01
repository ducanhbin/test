package com.guardianvillager.combat;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;

/** Forge-only LOCAL dcmm lifecycle and spawn admission. The join callback performs no storage IO or level scans. */
public final class QaSwordGate {
    private static boolean registered;
    private static volatile boolean listenersReady;
    private static volatile Session active;
    private static final int LOG_KEYS = 64;
    private QaSwordGate() {}

    private static final class Session {
        final WeakReference<MinecraftServer> server;
        private final Map<String, Long> blocks = new LinkedHashMap<>();
        private long omitted;
        private final Map<String, Long> protectedDeferred = new LinkedHashMap<>();
        private long omittedDeferred;
        private long lastWarning;
        private boolean firstTick = true;
        private boolean firstAiTick = true;
        private final java.util.Set<String> routes = new java.util.LinkedHashSet<>();
        private final java.util.Set<String> pendingRoutes = new java.util.LinkedHashSet<>();

        Session(MinecraftServer value) { server = new WeakReference<>(value); }

        synchronized boolean firstTick() {
            boolean first = firstTick;
            firstTick = false;
            return first;
        }

        synchronized boolean firstAiTick() {
            boolean first = firstAiTick;
            firstAiTick = false;
            return first;
        }

        synchronized void reached(String route) {
            if (routes.add(route)) pendingRoutes.add(route);
        }

        synchronized void blocked(String type, String route, boolean loadedFromDisk) {
            String key = route + "/" + (loadedFromDisk ? "disk" : "fresh") + "/" + type;
            if (blocks.containsKey(key) || blocks.size() < LOG_KEYS) blocks.merge(key, 1L, Long::sum);
            else omitted++;
        }

        synchronized void protectedDeferred(String type, String route, boolean loadedFromDisk) {
            String key = route + "/" + (loadedFromDisk ? "disk" : "fresh") + "/" + type;
            if (protectedDeferred.containsKey(key) || protectedDeferred.size() < LOG_KEYS)
                protectedDeferred.merge(key, 1L, Long::sum);
            else omittedDeferred++;
        }

        synchronized String takeSummary() {
            if (blocks.isEmpty() && omitted == 0 && pendingRoutes.isEmpty() && protectedDeferred.isEmpty() && omittedDeferred == 0) return null;
            String summary = "LOCAL dcmm sword admission routes reached=" + pendingRoutes + " blocked=" + blocks + " omitted=" + omitted + " protectedDeferredToIndexedQueue=" + protectedDeferred + " deferredOmitted=" + omittedDeferred;
            pendingRoutes.clear();
            protectedDeferred.clear();
            omittedDeferred = 0;
            blocks.clear();
            omitted = 0;
            return summary;
        }

        synchronized boolean warningDue() {
            long now = System.nanoTime();
            if (lastWarning != 0 && now - lastWarning < 5_000_000_000L) return false;
            lastWarning = now;
            return true;
        }
    }

    /** Call once from the real mod constructor, after FML gives it the game directory. */
    public static synchronized void register(Path gameDir) {
        if (registered) return;
        registered = true;
        try {
            QaSwordScope.configure(gameDir);
            IEventBus bus = MinecraftForge.EVENT_BUS;
            bus.addListener(EventPriority.NORMAL, false, ServerStartingEvent.class, QaSwordGate::starting);
            bus.addListener(EventPriority.NORMAL, false, ServerStartedEvent.class, QaSwordGate::started);
            bus.addListener(EventPriority.LOWEST, false, TickEvent.ServerTickEvent.class, QaSwordGate::tick);
            bus.addListener(EventPriority.LOWEST, false, EntityJoinLevelEvent.class, QaSwordGate::onJoin);
            bus.addListener(EventPriority.HIGHEST, false, ServerStoppingEvent.class, QaSwordGate::stopping);
            bus.addListener(EventPriority.HIGHEST, false, ServerStoppedEvent.class, QaSwordGate::stopped);
            listenersReady = true;
            TargetDiagnostics.note("LOCAL dcmm sword Forge listeners registered (inactive until exact dcmm local singleplayer save starts)");
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            listenersReady = false; // Any partial registration remains inert.
            TargetDiagnostics.note("LOCAL dcmm sword listener setup failed: " + failure);
        }
    }

    private static void starting(ServerStartingEvent event) {
        if (!listenersReady) return;
        QaSwordScope.begin(event.getServer());
    }

    private static void started(ServerStartedEvent event) {
        if (!listenersReady) return;
        MinecraftServer server = event.getServer();
        // Retire unfinished prior generations before accepting a fresh integrated server.
        Session old = active;
        if (old != null && old.server.get() != server) {
            MinecraftServer previous = old.server.get();
            if (previous != null) end(previous);
            else active = null;
        }
        if (!QaSwordScope.isQaServer(server) && !QaSwordScope.begin(server)) return;
        if (current(server) != null) return;
        try {
            QaSwordTypeData.init(server); // World storage is ready here; never call init from join callbacks.
            if (!QaSwordTypeData.isReady(server)) {
                TargetDiagnostics.note("LOCAL dcmm sword type cache not ready; automatic queue and spawn gate remain inactive");
                end(server);
                return;
            }
            active = new Session(server);
            TargetDiagnostics.note("LOCAL dcmm sword lifecycle ready; type cache ready, queue enabled only for exact LOCAL generation");
            LatePig2Bridge.begin(server);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            TargetDiagnostics.note("LOCAL dcmm sword type initialization failed; gate inactive: " + failure);
            end(server);
        }
    }

    private static Session current(MinecraftServer server) {
        Session session = active;
        return listenersReady && session != null && server != null &&
            session.server.get() == server && QaSwordScope.isQaServer(server) ? session : null;
    }

    /** On the main server lifecycle path only, close the active session if LAN
     * was opened or the independent local scope otherwise became invalid. Join
     * callbacks simply fail open; they never restore an agent or scan the world. */
    private static Session tickSession(MinecraftServer server) {
        Session session = active;
        if (session != null && session.server.get() == server && !QaSwordScope.isQaServer(server)) {
            TargetDiagnostics.note("LOCAL dcmm sword scope revoked; closing queue, type cache and late bridge");
            end(server);
            return null;
        }
        return current(server);
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        Session session = tickSession(server);
        if (session == null) return;
        if (session.firstTick()) TargetDiagnostics.note("LOCAL dcmm sword first active Forge ServerTick END");
        LatePig2Bridge.poll(server);
        try {
            AutoSwordQueue.tick(server);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            if (session.warningDue()) TargetDiagnostics.note("LOCAL dcmm sword queue tick incomplete: " + failure);
        }
        if (server.m_129921_() % 20 == 0) report(session);
    }

    /** Backup from the already-existing server AI heartbeat only. Does not arm scope or load data. */
    public static void onAiTick(Object candidate) {
        if (!(candidate instanceof ServerLevel level)) return;
        MinecraftServer server = level.m_7654_();
        Session session = tickSession(server);
        if (session == null) return;
        if (session.firstAiTick()) TargetDiagnostics.note("LOCAL dcmm sword first active SVBK server AI heartbeat");
        LatePig2Bridge.poll(server);
        try {
            AutoSwordQueue.tick(server); // queue already deduplicates the real server tick
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            if (session.warningDue()) TargetDiagnostics.note("LOCAL dcmm sword AI heartbeat incomplete: " + failure);
        }
        if (server.m_129921_() % 20 == 0) report(session);
    }

    private static void report(Session session) {
        String summary = session.takeSummary();
        if (summary != null) TargetDiagnostics.note(summary);
    }

    private static void stopping(ServerStoppingEvent event) { end(event.getServer()); }
    private static void stopped(ServerStoppedEvent event) { end(event.getServer()); }

    private static void end(MinecraftServer server) {
        Session session = active;
        boolean same = session != null && session.server.get() == server;
        if (!same && !QaSwordScope.isQaServer(server)) {
            QaSwordScope.reset(server);
            return;
        }
        if (same) active = null; // Close admission first, before cleanup or storage/cache calls.
        LatePig2Bridge.end(server);
        try {
            RecoveryLedger.clear(server); // exact session; telemetry only, including LAN revocation
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            TargetDiagnostics.note("LOCAL dcmm recovery ledger clear incomplete: " + failure.getClass().getSimpleName());
        }
        QaSwordScope.reset(server);
        try {
            ScopedPig2End.clearForServer(server);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            TargetDiagnostics.note("LOCAL dcmm sword compatibility ticket clear failed: " + failure);
        }
        try {
            AutoSwordQueue.clear(server);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            TargetDiagnostics.note("LOCAL dcmm sword queue clear failed: " + failure);
        }
        try {
            QaSwordTypeData.clear(server);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            TargetDiagnostics.note("LOCAL dcmm sword type cache clear failed: " + failure);
        }
        if (same) report(session);
        TargetDiagnostics.note("LOCAL dcmm sword lifecycle closed; gate inactive");
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        try {
            Entity entity = event.getEntity();
            if (!(event.getLevel() instanceof ServerLevel level) || entity == null ||
                entity.m_9236_() != level) return;
            if (block(entity, level, "forge", event.loadedFromDisk())) event.setCanceled(true);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable ignored) { /* fail open for an incompatible entity getter */ }
    }

    /** Unpatched public addNewEntityWithoutEvent routes through the patched private method, if its optional Mixin applies. */
    public static boolean shouldBlock(Object candidate) { return shouldBlock(candidate, false); }
    public static boolean shouldBlock(Object candidate, boolean loadedFromDisk) {
        try {
            if (!(candidate instanceof Entity entity) || !(entity.m_9236_() instanceof ServerLevel level)) return false;
            return block(entity, level, "mixin", loadedFromDisk);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Telemetry must never change the already-made bounded admission decision. */
    private static void noteRecoveryAdmission(ServerLevel level, Entity entity, String type,
            String route, boolean disk, boolean blocked) {
        try {
            RecoveryLedger.noteAdmission(level.m_7654_(), level, entity, type, route, disk, blocked);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable ignored) { /* admission decision is unchanged */ }
    }

    private static boolean block(Entity entity, ServerLevel level, String route, boolean disk) {
        Session session = current(level.m_7654_());
        if (session == null) return false;
        try {
            session.reached(route); // one generation-local record; proves hook reached, not that it killed anything
            if (!QaSwordScope.eligible(entity)) return false;
            String type = QaSwordScope.typeId(entity);
            if (type == null || !QaSwordTypeData.isBannedCached(level.m_7654_(), type)) return false;
            // Recheck the generation after the cached lookup in case server stop raced the event.
            if (current(level.m_7654_()) != session) return false;
            // Forge bulk/disk admission paths can discard the false result and
            // still call Pig2.onAddedToWorld, creating an unindexed live-set member.
            // loadedFromDisk=false cannot distinguish the unsafe bulk-fresh
            // path. Let this one protected type become an exact indexed target;
            // the local auto queue consumes it using stock callback verification.
            if (ScopedPig2End.applies(entity)) {
                session.protectedDeferred(type, route, disk);
                noteRecoveryAdmission(level, entity, type, route, disk, false);
                return false;
            }
            session.blocked(type, route, disk);
            noteRecoveryAdmission(level, entity, type, route, disk, true);
            return true;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            // Fail open for ordinary entity admission; no file IO or chunk operations here.
            if (session.warningDue()) System.err.println("[SVBK LOCAL] sword gate incomplete: " + failure);
            return false;
        }
    }
}
