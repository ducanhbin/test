package com.guardianvillager.combat;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * Bounded, in-memory recovery evidence for the exact LOCAL dcmm generation.
 * A same UUID/type reappearance is a correlation, not proof of respawn
 * causation; a cached banned type is only a candidate. Admission decisions
 * are not kills. No world writes, new scans, storage IO or strong entity refs.
 */
public final class RecoveryLedger {
    public enum Priority { NONE, SAME_UUID, BANNED_TYPE }

    public static final String IMMEDIATE = "immediate";
    public static final String DELAYED = "delayed";
    public static final String SCOPED = "scoped";
    private static final int UUID_CAP = 512, TYPE_CAP = 256, OBSERVED_CAP = 512;
    private static final int MAX_TYPE_LENGTH = 256;
    // There is exactly one approved local session at a time. Use a weak
    // identity key instead of WeakHashMap's potentially non-identity equals.
    private static State active;

    private RecoveryLedger() {}

    private static final class Proof {
        final String type;
        final WeakReference<Entity> entity;
        boolean indexedSinceRemoval;
        Proof(String type, Entity entity) {
            this.type = type;
            this.entity = new WeakReference<>(entity);
        }
    }

    /** Entity equality is not reliable identity (it can compare numeric IDs).
     * Hold no entity strongly and do not dereference a dead key as equal. */
    private static final class IdentityKey extends WeakReference<Entity> {
        private final int hash;
        IdentityKey(Entity entity) {
            super(entity);
            hash = System.identityHashCode(entity);
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            if (other == this) return true;
            if (!(other instanceof IdentityKey key) || hash != key.hash) return false;
            Entity entity = get();
            return entity != null && entity == key.get();
        }
    }

    private static final class State {
        final WeakReference<MinecraftServer> server;
        final LinkedHashMap<UUID,Proof> uuids = new LinkedHashMap<>();
        final LinkedHashMap<String,Boolean> verifiedTypes = new LinkedHashMap<>();
        final LinkedHashMap<IdentityKey,Priority> observed = new LinkedHashMap<>();
        // Arrays are fixed, not keyed by arbitrary type/route or entity ID.
        // 0..3 forge fresh deferred/blocked,disk deferred/blocked;
        // 4..7 mixin fresh deferred/blocked,disk deferred/blocked.
        final long[] admissionSame = new long[8], admissionBanned = new long[8];
        long immediate, delayed, scoped, sameIndexed, bannedIndexed,
            bannedIndexedAfterTypeProof, uuidEvicted, typeEvicted, observedEvicted;
        boolean changed;
        State(MinecraftServer server) { this.server = new WeakReference<>(server); }

        void resetWindow() {
            immediate = delayed = scoped = sameIndexed = bannedIndexed =
                bannedIndexedAfterTypeProof = uuidEvicted = typeEvicted = observedEvicted = 0;
            java.util.Arrays.fill(admissionSame, 0);
            java.util.Arrays.fill(admissionBanned, 0);
            changed = false;
        }
    }

    private static State exact(MinecraftServer server) {
        State s = active;
        return s != null && server != null && s.server.get() == server ? s : null;
    }

    // Called only after independent local-scope/entity validation. Never adopt
    // a different or rejected generation merely because it calls a log API.
    private static State ensure(MinecraftServer server) {
        State s = exact(server);
        if (s == null) active = s = new State(server);
        return s;
    }

    private static boolean context(MinecraftServer server, ServerLevel level, Entity entity) {
        return server != null && level != null && entity != null &&
            QaSwordScope.isQaServer(server) && level.m_7654_() == server &&
            entity.m_9236_() == level && QaSwordScope.eligible(entity);
    }

    private static String type(Entity entity) {
        String type = QaSwordScope.typeId(entity);
        return type != null && !type.isEmpty() && type.length() <= MAX_TYPE_LENGTH ? type : null;
    }

    private static <K,V> boolean bound(LinkedHashMap<K,V> map, int cap) {
        if (map.size() <= cap) return false;
        Iterator<Map.Entry<K,V>> iter = map.entrySet().iterator();
        iter.next(); iter.remove();
        return true;
    }

    /**
     * Called only with an already selected attack's verified immediate/scoped
     * outcome or exact delayed KILLED observation. Independently rejects
     * unload, changed dimension, index replacement and partially indexed
     * entities. A repeated notification for the same still-removed object
     * does not add another removal record.
     */
    public static synchronized boolean noteVerifiedRemoval(MinecraftServer server, ServerLevel level,
            Entity entity, int id, UUID uuid, String type, String evidence) {
        try {
            if (!(IMMEDIATE.equals(evidence) || DELAYED.equals(evidence) || SCOPED.equals(evidence)) ||
                    id < 0 || uuid == null || type == null || !context(server, level, entity) ||
                    entity.m_19879_() != id || !uuid.equals(entity.m_20148_()) ||
                    !type.equals(type(entity)) || server.m_129880_(level.m_46472_()) != level) return false;
            if (!entity.m_213877_()) return false;
            Entity.RemovalReason reason = entity.m_146911_();
            if (reason != Entity.RemovalReason.KILLED &&
                    (DELAYED.equals(evidence) || reason != Entity.RemovalReason.DISCARDED)) return false;
            if (level.m_6815_(id) != null || level.m_8791_(uuid) != null ||
                    !QaSwordScope.isQaServer(server) || level.m_7654_() != server ||
                    server.m_129880_(level.m_46472_()) != level || entity.m_9236_() != level || entity.m_19879_() != id ||
                    !uuid.equals(entity.m_20148_()) || !entity.m_213877_() ||
                    entity.m_146911_() != reason || !QaSwordScope.eligible(entity) || !type.equals(type(entity))) return false;

            State s = ensure(server);
            Proof previous = s.uuids.get(uuid);
            if (previous != null && previous.type.equals(type) &&
                    previous.entity.get() == entity && !previous.indexedSinceRemoval) return true;
            s.uuids.remove(uuid);
            s.uuids.put(uuid, new Proof(type, entity));
            if (bound(s.uuids, UUID_CAP)) s.uuidEvicted++;
            s.verifiedTypes.remove(type);
            s.verifiedTypes.put(type, Boolean.TRUE);
            if (bound(s.verifiedTypes, TYPE_CAP)) s.typeEvicted++;
            // A later exact live observation of this very object is a new
            // observation episode, not confused with pre-removal sightings.
            s.observed.remove(new IdentityKey(entity));
            if (IMMEDIATE.equals(evidence)) s.immediate++;
            else if (DELAYED.equals(evidence)) s.delayed++;
            else s.scoped++;
            s.changed = true;
            return true;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            return false;
        }
    }

    /**
     * Classify a discovered (already loaded) entity. Exact indexes are
     * independently checked before priority is returned. Deduplication only
     * affects telemetry, never whether an existing ticket can be prioritized.
     */
    public static synchronized Priority observeIndexed(MinecraftServer server, ServerLevel level, Entity entity) {
        try {
            if (!context(server, level, entity) || entity.m_213877_()) return Priority.NONE;
            String type = type(entity);
            UUID uuid = entity.m_20148_();
            int id = entity.m_19879_();
            if (type == null || uuid == null || id < 0) return Priority.NONE;
            State s = exact(server);
            Proof prior = s == null ? null : s.uuids.get(uuid);
            boolean same = prior != null && prior.type.equals(type);
            // Cache lookup does not initialize or read SavedData from disk.
            if (!same && !QaSwordTypeData.isBannedCached(server, type)) return Priority.NONE;
            if (server.m_129880_(level.m_46472_()) != level || level.m_6815_(id) != entity || level.m_8791_(uuid) != entity ||
                    !QaSwordScope.isQaServer(server) || level.m_7654_() != server ||
                    server.m_129880_(level.m_46472_()) != level || entity.m_9236_() != level || entity.m_19879_() != id ||
                    !uuid.equals(entity.m_20148_()) || entity.m_213877_() || !QaSwordScope.eligible(entity) ||
                    !type.equals(type(entity))) return Priority.NONE;

            if (s == null) s = ensure(server);
            Priority priority = same ? Priority.SAME_UUID : Priority.BANNED_TYPE;
            if (same && prior.entity.get() == entity) prior.indexedSinceRemoval = true;
            IdentityKey key = new IdentityKey(entity);
            Priority old = s.observed.get(key);
            if (old != priority) {
                s.observed.remove(key);
                s.observed.put(key, priority);
                if (bound(s.observed, OBSERVED_CAP)) s.observedEvicted++;
                if (same) s.sameIndexed++;
                else {
                    s.bannedIndexed++;
                    if (s.verifiedTypes.containsKey(type)) s.bannedIndexedAfterTypeProof++;
                }
                s.changed = true;
            }
            return priority;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            return Priority.NONE;
        }
    }

    /**
     * Count a genuine admission decision for an eligible entity only.
     * Admission may precede indexes; no load/index lookups here. Gate remains
     * responsible for its existing admission decision and no action originates
     * from this ledger. Repeated callbacks are attempts, not unique entities.
     */
    public static synchronized void noteAdmission(MinecraftServer server, ServerLevel level, Entity entity,
            String type, String route, boolean disk, boolean blocked) {
        try {
            int slot;
            if ("forge".equals(route)) slot = 0;
            else if ("mixin".equals(route)) slot = 4;
            else return;
            if (type == null || !context(server, level, entity) || !type.equals(type(entity))) return;
            UUID uuid = entity.m_20148_();
            if (uuid == null) return;
            State s = exact(server);
            Proof prior = s == null ? null : s.uuids.get(uuid);
            boolean same = prior != null && prior.type.equals(type);
            if (!same && !QaSwordTypeData.isBannedCached(server, type)) return;
            if (!QaSwordScope.isQaServer(server) || level.m_7654_() != server || entity.m_9236_() != level) return;
            if (s == null) s = ensure(server);
            slot += (disk ? 2 : 0) + (blocked ? 1 : 0);
            if (same) s.admissionSame[slot]++;
            else s.admissionBanned[slot]++;
            s.changed = true;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            // Diagnostic failure must not alter the gate's decision.
        }
    }

    private static String admissionCounts(long[] a) {
        return "forgeFresh=" + a[1] + "/" + a[0] +
            ",forgeDisk=" + a[3] + "/" + a[2] +
            ",mixinFresh=" + a[5] + "/" + a[4] +
            ",mixinDisk=" + a[7] + "/" + a[6];
    }

    /** Reset only window metrics, retaining bounded proofs within this exact
     * session. May report the same closing/revoked session before clear. */
    public static synchronized String takeSummary(MinecraftServer server) {
        State s = exact(server);
        if (s == null || !s.changed) return null;
        String result = "LOCAL dcmm recovery ledger verifiedRemoval(immediate/delayed/scoped)=" +
            s.immediate + "/" + s.delayed + "/" + s.scoped +
            " sameUuidTypeIndexed=" + s.sameIndexed + " bannedTypeIndexedCandidate=" + s.bannedIndexed +
            " bannedCandidateWithPriorTypeProof=" + s.bannedIndexedAfterTypeProof +
            " sameUuidAdmissionAttempts(blocked/deferred)=[" + admissionCounts(s.admissionSame) +
            "] bannedTypeAdmissionAttempts(blocked/deferred)=[" + admissionCounts(s.admissionBanned) +
            "] retained(uuid/type/weakIdentity)=" + s.uuids.size() + "/" + s.verifiedTypes.size() + "/" + s.observed.size() +
            " evicted(uuid/type/weakIdentity)=" + s.uuidEvicted + "/" + s.typeEvicted + "/" + s.observedEvicted +
            " (correlation/candidates; no respawn causation or admission kill claimed)";
        s.resetWindow();
        return result;
    }

    public static synchronized void clear(MinecraftServer server) {
        if (exact(server) != null) active = null;
    }
}

