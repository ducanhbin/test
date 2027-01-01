package com.guardianvillager.combat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Removes a refused mod target from vanilla server indexes without calling mod code. */
final class VanillaStorageEvictor {
    private VanillaStorageEvictor() {}
    @FunctionalInterface private interface Removal { void run() throws Throwable; }

    static boolean evict(Object entity, Object callback, Object level, int id, UUID uuid) throws Throwable {
        Object manager = field(callback, "f_157608_");
        Object section = field(callback, "f_157611_");
        if (manager == null || section == null || field(callback, "f_157609_") != entity ||
            field(level, "f_143244_") != manager) return false;

        Object lookup = field(manager, "f_157494_");
        Map<?, ?> byId = (Map<?, ?>) field(lookup, "f_156807_");
        Map<?, ?> byUuid = (Map<?, ?>) field(lookup, "f_156808_");
        if (byId.get(id) != entity || byUuid.get(uuid) != entity) return false;

        Object multiMap = field(section, "f_156827_");
        List<?> all = (List<?>) field(multiMap, "f_13529_");
        if (!all.contains(entity)) return false;
        Map<?, ?> typed = (Map<?, ?>) field(multiMap, "f_13527_");
        Set<Object> lists = Collections.newSetFromMap(new IdentityHashMap<>());
        lists.add(all);
        for (Object value : typed.values()) if (value instanceof List<?> list && list.contains(entity)) lists.add(list);

        Object tickList = field(level, "f_143243_");
        Object[] ticking = {field(tickList, "f_156903_"), field(tickList, "f_156904_"), field(tickList, "f_156905_")};
        Set<?> knownUuids = (Set<?>) field(manager, "f_157491_");

        List<Removal> removals = new ArrayList<>();
        for (Object list : lists) removals.add(prepareRemoval(list, entity));
        removals.add(prepareRemoval(byId, id));
        removals.add(prepareRemoval(byUuid, uuid));
        if (knownUuids.contains(uuid)) removals.add(prepareRemoval(knownUuids, uuid));
        for (Object index : ticking) if (index instanceof Map<?, ?> map && map.get(id) == entity)
            removals.add(prepareRemoval(index, id));
        for (Removal removal : removals) removal.run();

        boolean gone = byId.get(id) != entity && byUuid.get(uuid) != entity && !all.contains(entity) &&
            !knownUuids.contains(uuid);
        for (Object index : ticking) if (index instanceof Map<?, ?> map && map.get(id) == entity) gone = false;
        if (gone) {
            Object sentinel = field(Class.forName("net.minecraft.world.level.entity.EntityInLevelCallback"), "f_156799_");
            field(entity, "f_146801_", sentinel);
        }
        TargetDiagnostics.note("vanilla storage eviction " + entity.getClass().getName() + " complete=" + gone);
        return gone;
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Class<?> type = owner instanceof Class<?> c ? c : owner.getClass();
        for (Class<?> cursor = type; cursor != null; cursor = cursor.getSuperclass()) {
            try {
                Field field = cursor.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner instanceof Class<?> ? null : owner);
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private static void field(Object owner, String name, Object value) throws ReflectiveOperationException {
        Class<?> type = owner.getClass();
        for (Class<?> cursor = type; cursor != null; cursor = cursor.getSuperclass()) {
            try {
                Field field = cursor.getDeclaredField(name);
                field.setAccessible(true);
                field.set(owner, value);
                return;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private static Removal prepareRemoval(Object collection, Object key) throws Throwable {
        return prepareRemoval(collection, key, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static Removal prepareRemoval(Object collection, Object key, Set<Object> visited) throws Throwable {
        if (!visited.add(collection))
            throw new IllegalStateException("Collection wrapper cycle: " + collection.getClass().getName());
        if (collection instanceof Set<?> set && !(collection instanceof java.util.HashSet<?>)) {
            if (!set.contains(key)) return () -> {};
            // Pig2 2.8.3's MySet.contains delegates to its private mySet field, but
            // remove() rejects calls from other mods. Read that exact backing field
            // with a Java lookup; never call Pig2's guarded remove/iterator.remove.
            if ("kakiku.pig2mod.map.MySet".equals(collection.getClass().getName())) {
                Class<?> type = collection.getClass();
                MethodHandle getter = MethodHandles.privateLookupIn(type, MethodHandles.lookup())
                    .findGetter(type, "mySet", Set.class);
                Object backing = getter.invoke(collection);
                if (backing instanceof Set<?> delegate && backing != collection && delegate.contains(key))
                    return prepareRemoval(delegate, key, visited);
                throw new IllegalStateException("Pig2 MySet backing disagrees with contains: " +
                    (backing == null ? "null" : backing.getClass().getName()));
            }
            for (Field candidate : collection.getClass().getDeclaredFields()) {
                if (!Set.class.isAssignableFrom(candidate.getType())) continue;
                candidate.setAccessible(true);
                Object backing = candidate.get(collection);
                if (backing != collection && backing instanceof Set<?> delegate && delegate.contains(key)) {
                    return prepareRemoval(backing, key, visited);
                }
            }
            throw new NoSuchMethodException("No backing set for " + collection.getClass().getName());
        }
        Class<?> type = collection.getClass();
        Class<?> parent = type.getSuperclass();
        if (parent != null && !type.getName().startsWith("java.") &&
            !type.getName().startsWith("it.unimi.dsi.fastutil.")) {
            Class<?> argument = key instanceof Integer && collection instanceof Map<?, ?> ? int.class : Object.class;
            Method method;
            try { method = parent.getMethod("remove", argument); }
            catch (NoSuchMethodException absent) {
                try { method = parent.getMethod("remove", Object.class); argument = Object.class; }
                catch (NoSuchMethodException missing) {
                    throw new NoSuchMethodException("No unguarded remove for " + type.getName() +
                        " via " + parent.getName());
                }
            }
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
            MethodHandle unguarded = lookup.findSpecial(parent, "remove",
                MethodType.methodType(method.getReturnType(), argument), type).bindTo(collection);
            return () -> unguarded.invokeWithArguments(key);
        }
        if (collection instanceof Map<?, ?> map) return () -> {map.remove(key);};
        if (collection instanceof List<?> list) return () -> {list.remove(key);};
        if (collection instanceof Set<?> set) return () -> {set.remove(key);};
        throw new IllegalArgumentException("Unsupported vanilla index " + type.getName());
    }
}
