package com.guardianvillager.combat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Last resort for a living target that rejects the normal generic damage/removal calls. */
public final class GenericRemovalFallback {
    private static boolean warned;
    private static final Set<String> reported = new HashSet<>();
    private GenericRemovalFallback() {}

    public static void remove(Object entity) {
        if (entity == null) return;
        // Protected Pig2 never enters generic private callback/storage mutation. A ticket
        // can be armed only when the verified officially initialized bridge is active.
        if (ScopedPig2End.applies(entity)) { ScopedPig2End.arm(entity); return; }
        Field resetReason = null;
        try {
            Class<?> base = entity.getClass();
            while (base != null && !"net.minecraft.world.entity.Entity".equals(base.getName()))
                base = base.getSuperclass();
            if (base == null) return;
            Field reasonField = base.getDeclaredField("f_146795_");
            resetReason = reasonField;
            Field callbackField = base.getDeclaredField("f_146801_");
            reasonField.setAccessible(true);
            callbackField.setAccessible(true);
            if (reasonField.get(entity) != null) return;
            Class<?> reasonType = reasonField.getType();
            Object killed = null;
            for (Object value : reasonType.getEnumConstants())
                if ("KILLED".equals(((Enum<?>) value).name())) { killed = value; break; }
            if (killed == null) return;
            Class<?> callbackType = callbackField.getType();
            Field sentinelField = callbackType.getDeclaredField("f_156799_");
            sentinelField.setAccessible(true);
            Object sentinel = sentinelField.get(null);
            Object callback = callbackField.get(entity);
            if (callback == null || callback == sentinel) {
                Object backup = null;
                for (Class<?> type = entity.getClass(); type != base; type = type.getSuperclass()) {
                    for (Field field : type.getDeclaredFields()) {
                        if (field.getType() != callbackType) continue;
                        field.setAccessible(true);
                        Object candidate = field.get(entity);
                        if (candidate == null || candidate == sentinel) continue;
                        if (backup != null && backup != candidate) return;
                        backup = candidate;
                    }
                }
                if (backup == null) return;
                callback = backup;
                callbackField.set(entity, callback);
            }
            reasonField.set(entity, killed);
            Method onRemove = callbackType.getMethod("m_142472_", reasonType);
            onRemove.invoke(callback, killed);
            String name = entity.getClass().getName();
            Object level = base.getMethod("m_9236_").invoke(entity);
            int id = (Integer) base.getMethod("m_19879_").invoke(entity);
            UUID uuid = (UUID) base.getMethod("m_20148_").invoke(entity);
            boolean byId = level.getClass().getMethod("m_6815_", int.class).invoke(level, id) == entity;
            boolean byUuid = level.getClass().getMethod("m_8791_", UUID.class).invoke(level, uuid) == entity;
            if (byId && byUuid && VanillaStorageEvictor.evict(entity, callback, level, id, uuid)) {
                byId = level.getClass().getMethod("m_6815_", int.class).invoke(level, id) == entity;
                byUuid = level.getClass().getMethod("m_8791_", UUID.class).invoke(level, uuid) == entity;
            }
            if (byId || byUuid) reasonField.set(entity, null);
            if (reported.size() < 16 && reported.add(name+":"+byId+":"+byUuid))
                TargetDiagnostics.note("generic removal callback " + name + " stillById=" + byId + " stillByUuid=" + byUuid);
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            if (resetReason != null) try { resetReason.set(entity, null); }
            catch (ReflectiveOperationException | RuntimeException ignored) { }
            if (!warned) {
                warned = true;
                System.err.println("[SVBK combat] generic removal fallback failed: " + error);
                TargetDiagnostics.note("generic removal fallback failed: " + error);
            }
        }
    }
}
