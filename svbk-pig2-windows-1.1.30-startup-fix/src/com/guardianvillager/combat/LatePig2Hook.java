package com.guardianvillager.combat;

import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Narrow callback entry points called only by the verified Pig2 method body. */
public final class LatePig2Hook {
    private static final String CLIENT_LEVEL = "net.minecraft.client.multiplayer.ClientLevel";
    private static final String TARGET = "kakiku.pig2mod.entity.Pig2";
    private static final int MAX_MEMBERS = 2048;
    private LatePig2Hook() {}

    private static boolean exactTarget(Object candidate) {
        return candidate instanceof Entity && TARGET.equals(candidate.getClass().getName())
            && candidate.getClass().getClassLoader() == LatePig2Hook.class.getClassLoader();
    }

    private static ServerLevel runningLevel(Object candidate) {
        if (!exactTarget(candidate)) return null;
        Entity entity = (Entity) candidate;
        if (!(entity.m_9236_() instanceof ServerLevel level)) return null;
        MinecraftServer server = level.m_7654_();
        return LatePig2Bridge.isActive(server) && QaSwordScope.isQaServer(server) ? level : null;
    }

    /**
     * Optional, read-only guard for the original pure myRevive()V body.
     * Only an already claimed/ready exact selected server ticket can skip it.
     * Outside the authorized local generation the original game body always runs.
     */
    public static boolean suppressRecovery(Object candidate) {
        try {
            return runningLevel(candidate) != null && ScopedPig2End.suppressRecovery(candidate);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable unavailable) {
            return false;
        }
    }

    /** In this exact Pig2 2.8.3 build the set is Collections.synchronizedSet(new HashSet()). */
    private static boolean knownSet(Set<?> alive) {
        return alive != null && "java.util.Collections$SynchronizedSet".equals(alive.getClass().getName());
    }

    /** Caller holds the corresponding set monitor. IDs and UUIDs must not alias other objects. */
    private static boolean exactMember(Set<?> alive, Entity entity) {
        int seen = 0;
        boolean found = false;
        int id = entity.m_19879_();
        UUID uuid = entity.m_20148_();
        if (id < 0 || uuid == null) return false;
        for (Object member : alive) {
            if (++seen > MAX_MEMBERS || !(member instanceof Entity other)) return false;
            if (other == entity) {
                if (found) return false;
                found = true;
            } else if (id == other.m_19879_() || uuid.equals(other.m_20148_())) return false;
        }
        return found;
    }

    private static boolean indexedExactly(ServerLevel level, Entity entity) {
        UUID uuid = entity.m_20148_();
        int id = entity.m_19879_();
        return uuid != null && id >= 0 && entity.m_9236_() == level && !entity.m_213877_()
            && level.m_6815_(id) == entity && level.m_8791_(uuid) == entity;
    }

    /**
     * On false there is no intended mutation. After all read-only preflight
     * checks, the only commit is iterator removal of the exact selected member.
     * The injected Pig2 body, not this helper, then writes its own ending flag.
     */
    @SuppressWarnings("unchecked")
    public static boolean claimAndPrepare(Object candidate, boolean ending, Set<?> alive, Object backup, boolean shutdown) {
        if (ending || shutdown || backup == null || !knownSet(alive)) return false;
        Entity entity;
        ServerLevel level;
        try {
            level = runningLevel(candidate);
            if (level == null) return false;
            entity = (Entity) candidate;
            if (!indexedExactly(level, entity) || !ScopedPig2End.claimLateServer(candidate)) return false;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            return false;
        }
        boolean uncertain = false;
        try {
            if (!ScopedPig2Callback.preflightLate(candidate, backup, alive))
                throw new IllegalStateException("exact stock callback preflight refused");
            synchronized (alive) {
                if (runningLevel(candidate) != level || !indexedExactly(level, entity) || !exactMember(alive, entity))
                    throw new IllegalStateException("selected membership/identity changed before commit");
                UUID uuid = entity.m_20148_();
                try {
                    // Only the exact selected member may change. Check the
                    // actual postcondition while holding the same set monitor.
                    if (!ScopedPig2Callback.removeExact(alive, candidate) ||
                        ScopedPig2Callback.containsExact(alive, candidate) ||
                        !ScopedPig2Callback.noAliveUuid(alive, uuid))
                        throw new IllegalStateException("exact membership removal unverified");
                    return true;
                } catch (VirtualMachineError | ThreadDeath fatal) {
                    throw fatal;
                } catch (Throwable failure) {
                    // No injected callback or direct ending field write has
                    // started. Restore under this same monitor, never an alias.
                    if (!ScopedPig2Callback.containsExact(alive, candidate)) {
                        try {
                            if (runningLevel(candidate) != level || !indexedExactly(level, entity) ||
                                !ScopedPig2Callback.restoreExact((Set<Object>)alive, candidate) ||
                                !exactMember(alive, entity))
                                throw new IllegalStateException("exact restoration unverified");
                        } catch (VirtualMachineError | ThreadDeath fatal) {
                            throw fatal;
                        } catch (Throwable failedRestore) {
                            uncertain = true;
                            TargetDiagnostics.note("late Pig2 pre-callback restoration unverified: " + failedRestore);
                        }
                    }
                    throw failure;
                }
            }
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            if (uncertain) {
                ScopedPig2End.inconclusive(candidate, "late pre-callback restoration unverified");
            } else {
                ScopedPig2End.abort(candidate, "late pre-callback aborted: " + failure.getClass().getSimpleName());
            }
            return false;
        }
    }

    public static void ready(Object candidate) {
        try {
            ServerLevel level = runningLevel(candidate);
            if (level == null) {
                ScopedPig2End.inconclusive(candidate, "late consumer no longer in exact QA session");
                return;
            }
            Entity entity = (Entity)candidate;
            ScopedPig2End.ready(candidate);
            TargetDiagnostics.note("late Pig2 injected server consumer reached id=" + entity.m_19879_() +
                " uuid=" + entity.m_20148_() + " (stock callback next)");
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            ScopedPig2End.inconclusive(candidate, "late ready not verified: " + failure.getClass().getSimpleName());
        }
    }

    /** Called after the stock method (or its failure); never rolls membership/indexes back here. */
    public static void finish(Object candidate, Throwable callbackFailure) {
        if (callbackFailure instanceof VirtualMachineError fatal) throw fatal;
        if (callbackFailure instanceof ThreadDeath fatal) throw fatal;
        if (!exactTarget(candidate)) return;
        Entity entity = (Entity)candidate;
        try {
            ServerLevel level = runningLevel(candidate);
            if (level == null) {
                ScopedPig2End.inconclusive(candidate, "late callback level/session unavailable");
                return;
            }
            int id = entity.m_19879_();
            UUID uuid = entity.m_20148_();
            boolean absentId = id >= 0 && level.m_6815_(id) == null;
            boolean absentUuid = uuid != null && level.m_8791_(uuid) == null;
            boolean removed = entity.m_213877_();
            TargetDiagnostics.note("late Pig2 stock callback id=" + id + " uuid=" + uuid +
                " absentId=" + absentId + " absentUuid=" + absentUuid + " removed=" + removed +
                " failure=" + (callbackFailure == null ? "none" : callbackFailure.getClass().getSimpleName()) +
                " (client/replacement checks separate)");
            if (callbackFailure == null && absentId && absentUuid && removed) {
                if (ScopedPig2End.completeServer(candidate))
                    ScopedPig2End.inconclusive(candidate, "late completion changed after callback; no retry or rollback");
            } else {
                if (callbackFailure != null) ScopedPig2End.discardFailure(candidate, callbackFailure);
                ScopedPig2End.inconclusive(candidate, "late callback partial or failed; no post-callback rollback");
            }
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            ScopedPig2End.inconclusive(candidate, "late callback observation unavailable: " + failure.getClass().getSimpleName());
        }
    }

    private static Object clientServer(Object candidate) throws ReflectiveOperationException {
        Class<?> mc = Class.forName("net.minecraft.client.Minecraft", false, candidate.getClass().getClassLoader());
        Object client = mc.getMethod("m_91087_").invoke(null);
        return client == null ? null : client.getClass().getMethod("m_91092_").invoke(client);
    }

    private static boolean matchingQaClient(Object candidate) throws ReflectiveOperationException {
        if (!exactTarget(candidate)) return false;
        Object level = ((Entity)candidate).m_9236_();
        if (level == null || !CLIENT_LEVEL.equals(level.getClass().getName())) return false;
        return LatePig2Bridge.isActive(clientServer(candidate));
    }

    public static boolean claimClient(Object candidate, Object reason) {
        try { return matchingQaClient(candidate) && ScopedPig2End.claimClient(candidate, reason); }
        catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable failure) { return false; }
    }

    /** Read-only result check of the exact already-matched client ticket, not a render hide. */
    public static void verifyClient(Object candidate) {
        try {
            if (!matchingQaClient(candidate)) return;
            Entity entity = (Entity)candidate;
            ScopedPig2End.verifyClient(entity.m_9236_(), entity.m_19879_());
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable ignored) { /* no client result claim without evidence */ }
    }
}
