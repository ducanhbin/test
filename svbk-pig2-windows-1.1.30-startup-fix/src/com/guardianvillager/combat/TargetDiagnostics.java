package com.guardianvillager.combat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/** Bounded diagnostics for the live SVBK server loop and non-vanilla targets. */
public final class TargetDiagnostics {
    private static final Set<String> seen = new HashSet<>();
    private TargetDiagnostics() {}
    private static boolean candidate(Object entity) {
        if(entity==null)return false;
        String name=entity.getClass().getName();
        return !name.startsWith("net.minecraft.") && !name.startsWith("com.guardianvillager.");
    }
    public static synchronized void note(String message) {
        String line=Instant.now()+" "+message;
        System.err.println("[SVBK target] "+line);
        try {
            String root=System.getenv("LOCALAPPDATA");
            if(root==null||root.isBlank())root=System.getProperty("user.home");
            Path dir=Path.of(root,"SVBK-Overlay");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("target.log"),line+System.lineSeparator(),StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }catch(Exception ignored){}
    }
    public static void heartbeat(Object level) {
        synchronized (TargetDiagnostics.class) { if(seen.add("server-loop"))note("SVBK server AI tick reached in "+level.getClass().getName()); }
        ScopedPig2End.verifyStep(level);
        QaSwordGate.onAiTick(level);
    }
    public static synchronized void allowed(Object entity, boolean result) {
        if(!candidate(entity))return;
        String name=entity.getClass().getName();
        if(seen.size()<48 && seen.add("allowed:"+name+":"+result))
            note(name+" allowed="+result);
    }
    public static synchronized void attack(Object entity) {
        if(!candidate(entity))return;
        String name=entity.getClass().getName();
        if(seen.size()<48 && seen.add("attack:"+name))
            note(name+" reached generic removal attack");
    }
    public static boolean afterDamage(boolean accepted, Object entity) {
        if (!accepted && candidate(entity)) {
            attack(entity);
            GenericRemovalFallback.remove(entity);
        }
        return accepted;
    }
}
