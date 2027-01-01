package com.guardianvillager.combat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** QA-only, bounded ordinary combat stages on one already selected entity.
 *  No global scan, raw field writes, native operations, or new storage mutation.
 */
public final class AutoSwordAttack {
    public enum Outcome { REMOVED, PENDING, RETRY, STALE }

    // Finite ordinary generic damage, not Float.MAX_VALUE, infinity, or raw health writes.
    private static final float DAMAGE = 1_000_000.0F;
    private static final AtomicInteger LOG_COUNT = new AtomicInteger();
    private static final AtomicLong LAST_LOG = new AtomicLong();
    private static final AtomicLong LAST_PROTECTED_LOG = new AtomicLong();
    private AutoSwordAttack() { }

    private record Target(ServerLevel level, MinecraftServer server, LivingEntity entity,
                          int id, UUID uuid) { }

    @FunctionalInterface
    private interface Stage { String apply() throws Throwable; }

    /**
     * A null gate result is the only permission to mutate. All other states stop this attempt.
     * Indexed dead/removed entities are PENDING, not falsely counted as successfully removed.
     */
    private static Outcome gate(Target t, boolean initial) {
        if (t.level().m_7654_() != t.server() || !QaSwordScope.isQaServer(t.server())
                || t.entity().m_9236_() != t.level()
                || t.entity().m_19879_() != t.id() || !t.uuid().equals(t.entity().m_20148_())) {
            return Outcome.STALE;
        }
        Entity byId = t.level().m_6815_(t.id());
        Entity byUuid = t.level().m_8791_(t.uuid());
        boolean removed = t.entity().m_213877_();
        if (byId == null && byUuid == null)
            return initial || !removed ? Outcome.STALE : Outcome.REMOVED;
        if (byId != t.entity() || byUuid != t.entity()) return Outcome.STALE;

        boolean eligible = QaSwordScope.eligible(t.entity());
        if (removed || !t.entity().m_6084_()) return initial ? Outcome.STALE : Outcome.PENDING;
        if (!eligible) return Outcome.STALE;
        return null;
    }

    private static void fatal(Throwable error) {
        if (error instanceof VirtualMachineError vm) throw vm;
        if (error instanceof ThreadDeath death) throw death;
    }

    private static void trace(StringBuilder log, String stage, String result) {
        if (log.length() != 0) log.append(',');
        log.append(stage).append(':').append(result);
    }

    /** Every stage gets both a fresh preflight and a postflight; no stale-object fallback. */
    private static Outcome step(Target target, StringBuilder log, String stage, Stage call) {
        Outcome before = gate(target, false);
        if (before != null) return before;
        try {
            trace(log, stage, call.apply());
        } catch (Throwable error) {
            fatal(error);
            trace(log, stage, "error-" + error.getClass().getSimpleName());
        }
        return gate(target, false);
    }

    public static Outcome attack(ServerLevel level, Entity entity) {
        if (level == null || !(entity instanceof LivingEntity living)) return Outcome.STALE;
        Target t = null;
        StringBuilder log = new StringBuilder(100);
        try {
            MinecraftServer server = level.m_7654_();
            if (server == null || !QaSwordScope.isQaServer(server)) return Outcome.STALE;
            UUID uuid = entity.m_20148_();
            int id = entity.m_19879_();
            if (uuid == null || id < 0) return Outcome.STALE;
            t = new Target(level, server, living, id, uuid);
            Outcome result = gate(t, true);
            if (result != null) return finish(t, log, result);

            // 1.20.1 SRG m_269264_ = DamageSources.generic (DamageTypes "generic").
            DamageSource source = null;
            try {
                source = living.m_269291_().m_269264_();
            } catch (Throwable error) {
                fatal(error);
                trace(log, "source", "error-" + error.getClass().getSimpleName());
            }
            final boolean protectedPig2 = ScopedPig2End.applies(entity);
            if (protectedPig2 && LatePig2Bridge.isActive(server)
                    && ScopedPig2End.waitingOrBlocked(entity)) {
                trace(log, "late-agent", "existing-ticket");
                return finish(t, log, Outcome.PENDING);
            }
            final DamageSource generic = source;
            if (generic != null) {
                result = step(t, log, "hurt", () -> Boolean.toString(living.m_6469_(generic, DAMAGE)));
                if (result != null) return finish(t, log, result);
            }

            if (protectedPig2) {
                // Forge-only always uses ordinary game APIs; never the generic raw fallback.
                result = step(t, log, "discard", () -> { entity.m_146870_(); return "called"; });
                if (result != null) return finish(t, log, result);
                if (LatePig2Bridge.isActive(server)) {
                    // Optional supported premain may already be active. Nothing in the
                    // ordinary Forge path attempts to obtain instrumentation or attach.
                    result = step(t, log, "scoped-arm", () -> {
                        if (!LatePig2Bridge.isActive(server)) return "inactive";
                        ScopedPig2End.arm(entity);
                        return "requested";
                    });
                    if (result != null) return finish(t, log, result);
                    if (LatePig2Bridge.isActive(server)) {
                        trace(log, "late-agent", "ticket-pending");
                        return finish(t, log, Outcome.PENDING);
                    }
                }
                // The same still-indexed protected target refused both ordinary operations;
                // retry is neither a successful removal nor a pending agent ticket.
                trace(log, "protected", "forge-only-ordinary-refused");
                return finish(t, log, Outcome.RETRY);
            }

            // Normal game APIs only. A dead target still in the death-animation path stops here.
            result = step(t, log, "kill", () -> { living.m_6074_(); return "called"; });
            if (result != null) return finish(t, log, result);
            result = step(t, log, "health-zero", () -> { living.m_21153_(0.0F); return "called"; });
            if (result != null) return finish(t, log, result);
            if (generic != null) {
                result = step(t, log, "die", () -> { living.m_6667_(generic); return "called"; });
                if (result != null) return finish(t, log, result);
            }
            result = step(t, log, "remove", () -> { entity.m_142687_(Entity.RemovalReason.KILLED); return "called"; });
            if (result != null) return finish(t, log, result);
            result = step(t, log, "discard", () -> { entity.m_146870_(); return "called"; });
            if (result != null) return finish(t, log, result);
            // Last resort already present in SVBK, only for the exact still-indexed target.
            result = step(t, log, "existing-fallback", () -> { GenericRemovalFallback.remove(entity); return "called"; });
            return finish(t, log, result == null ? Outcome.RETRY : result);
        } catch (Throwable error) {
            fatal(error);
            trace(log, "preflight", "error-" + error.getClass().getSimpleName());
            return t == null ? Outcome.RETRY : finish(t, log, Outcome.RETRY);
        }
    }

    private static Outcome finish(Target t, StringBuilder trace, Outcome outcome) {
        if (trace.length() == 0) return outcome;
        // First twenty stage traces, then at most one every two seconds. No strong entity references.
        long now = System.nanoTime();
        // Protected ordinary refusal gets its own first-observation/rate gate; busy
        // ordinary mobs cannot hide the explicit unsupported outcome.
        boolean protectedRefusal = trace.indexOf("protected:forge-only-ordinary-refused") >= 0;
        boolean shouldLog;
        if (protectedRefusal) {
            long old = LAST_PROTECTED_LOG.get();
            shouldLog = (old == 0L || now - old >= 2_000_000_000L)
                    && LAST_PROTECTED_LOG.compareAndSet(old, now);
        } else {
            long old = LAST_LOG.get();
            shouldLog = LOG_COUNT.getAndIncrement() < 20 || ((now - old >= 2_000_000_000L)
                    && LAST_LOG.compareAndSet(old, now));
            if (shouldLog) LAST_LOG.set(now);
        }
        if (shouldLog) {
            TargetDiagnostics.note("QA auto sword id=" + t.id() + " uuid=" + t.uuid()
                    + " stages=" + trace + " outcome=" + outcome
                    + " (runtime client/replacement check separate)");
        }
        return outcome;
    }
}
