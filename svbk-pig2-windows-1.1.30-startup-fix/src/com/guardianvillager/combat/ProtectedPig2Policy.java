package com.guardianvillager.combat;

/** Forge-only conservative guard: exact known Pig2 never enters legacy raw removal.
 *  This policy only classifies. The ordinary auto queue owns all game interactions.
 */
public final class ProtectedPig2Policy {
    private static final String PIG2 = "kakiku.pig2mod.entity.Pig2";
    private ProtectedPig2Policy() { }

    public static boolean applies(Object entity) {
        return entity != null && PIG2.equals(entity.getClass().getName());
    }

    /** True means the protected target is handled by the bounded ordinary attack policy. */
    public static boolean contact(Object entity) {
        return applies(entity);
    }
}
