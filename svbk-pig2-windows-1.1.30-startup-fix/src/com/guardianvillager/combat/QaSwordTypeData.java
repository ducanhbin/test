package com.guardianvillager.combat;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Type bans for the deliberately wide QA sword action only. Persistent data is
 * attached to the exact QA server's overworld SavedData; the hot-path cache
 * is associated with that server object, never a process-global set of IDs.
 *
 * The caller must supply the registry ID of an actually selected eligible mob.
 * Ordinary combat, a non-QA world and the client cannot initialize this store.
 * Persistence uses the stock Minecraft save cycle, not direct world-file IO.
 */
public final class QaSwordTypeData extends SavedData {
    private static final String NAME = "svbk_qa_sword_types";
    private static final String TYPES_KEY = "types";
    private static final int MAX_TYPES = 2048, MAX_INPUT_TAGS = 4096, MAX_ID_LENGTH = 256;

    private record Session(MinecraftServer server, QaSwordTypeData data) {}
    private static volatile Session active;

    // Keep insertion/serialization order deterministic. The volatile immutable
    // snapshot serves readers without touching the save system or locking.
    private final Set<String> ids = new LinkedHashSet<>();
    private volatile Set<String> snapshot = Set.of();

    private QaSwordTypeData() {}

    /** Called by the standard SavedData loader in the QA overworld only. */
    private static QaSwordTypeData load(CompoundTag tag) {
        QaSwordTypeData data = new QaSwordTypeData();
        ListTag entries = tag.m_128437_(TYPES_KEY, 8); // TAG_String
        int count = Math.min(MAX_INPUT_TAGS, entries.size());
        for (int i = 0; i < count && data.ids.size() < MAX_TYPES; i++) {
            if (entries.get(i) instanceof StringTag value) {
                String id = value.m_7916_();
                if (validId(id)) data.ids.add(id);
            }
        }
        data.snapshot = Set.copyOf(data.ids);
        return data;
    }

    @Override
    public synchronized CompoundTag m_7176_(CompoundTag tag) {
        ListTag entries = new ListTag();
        for (String id : ids) entries.add(StringTag.m_129297_(id));
        tag.m_128365_(TYPES_KEY, entries);
        return tag;
    }

    /** Initialize once when the physical QA server is ready (server thread). */
    public static void init(MinecraftServer server) {
        if (server == null || !QaSwordScope.isQaServer(server)) return;
        Session before = active;
        if (before != null && before.server() == server) return;
        ServerLevel overworld = server.m_129783_();
        if (overworld == null) return;
        QaSwordTypeData data;
        try {
            data = overworld.m_8895_().m_164861_(QaSwordTypeData::load, QaSwordTypeData::new, NAME);
        } catch (RuntimeException error) {
            System.err.println("[SVBK QA sword] type data initialization failed: " + error);
            return; // fail closed; gate does not invent or fall back to a global ban
        }
        if (data == null || !QaSwordScope.isQaServer(server)) return;
        synchronized (QaSwordTypeData.class) {
            if (active != null && active.server() == server) return;
            active = new Session(server, data);
        }
    }

    /** Release references for this exact server only; let vanilla save dirty data. */
    public static synchronized void clear(MinecraftServer server) {
        if (active != null && active.server() == server) active = null;
    }

    /** No IO, no chunk access and no initialization from a spawn callback. */
    public static boolean isBannedCached(MinecraftServer server, String typeId) {
        Session session = matchingSession(server);
        return session != null && validId(typeId)
            && session.data().snapshot.contains(typeId) && active == session;
    }

    /** Server-thread call after the actual QA attack selector has admitted a mob. */
    public static boolean record(MinecraftServer server, String typeId) {
        Session session = matchingSession(server);
        if (session == null || !validId(typeId)) return false;
        synchronized (QaSwordTypeData.class) {
            if (active != session) return false;
            return session.data().addType(typeId);
        }
    }

    /** True only after the exact QA server has successfully loaded the store. */
    public static boolean isReady(MinecraftServer server) {
        return matchingSession(server) != null;
    }

    public static int size(MinecraftServer server) {
        Session session = matchingSession(server);
        return session == null || active != session ? 0 : session.data().snapshot.size();
    }

    private static Session matchingSession(MinecraftServer server) {
        Session session = active;
        if (server == null || session == null || server != session.server()) return null;
        return QaSwordScope.isQaServer(server) && active == session ? session : null;
    }

    private synchronized boolean addType(String id) {
        if (ids.contains(id)) return true;
        if (ids.size() >= MAX_TYPES) return false;
        ids.add(id);
        snapshot = Set.copyOf(ids);
        m_77762_(); // setDirty: standard world save owns the actual write
        return true;
    }

    // Explicit fully qualified registry key: no default namespace, uppercase,
    // spaces or unbounded lengths; never allow vanilla player/marker bans.
    private static boolean validId(String id) {
        if (id == null || id.length() > MAX_ID_LENGTH
            || id.equals("minecraft:player") || id.equals("minecraft:marker")) return false;
        int separator = id.indexOf(':');
        if (separator < 1 || separator == id.length() - 1) return false;
        for (int i = 0; i < id.length(); i++) {
            if (i == separator) continue;
            char c = id.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') continue;
            if (c == '/' && i > separator) continue;
            return false;
        }
        return true;
    }
}