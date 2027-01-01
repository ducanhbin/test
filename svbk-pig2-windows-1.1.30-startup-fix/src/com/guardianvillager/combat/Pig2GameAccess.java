package com.guardianvillager.combat;
import java.util.Set;
/** Compile signatures; Patch emits the concrete direct field bytecode against exact Pig2 2.8.3 AT fields. */
public final class Pig2GameAccess {
    private Pig2GameAccess(){}
    public static boolean ending(Object entity){throw new LinkageError("Pig2 direct accessor not generated");}
    public static void setEnding(Object entity,boolean value){throw new LinkageError("Pig2 direct accessor not generated");}
    public static Set<?> alive(Object entity){throw new LinkageError("Pig2 direct accessor not generated");}
    public static Object backup(Object entity){throw new LinkageError("Pig2 direct accessor not generated");}
    public static boolean shuttingDown(){throw new LinkageError("Pig2 direct accessor not generated");}
}