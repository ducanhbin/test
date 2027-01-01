package svbk.agent;

import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.ref.WeakReference;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Premain-only, one exact game class, one retransformation per verified local
 * dcmm singleplayer save generation. The body hook must enforce the same scope.
 * Nothing here attaches to another process, enumerates loaded classes, changes
 * the original JAR, disables other transformers or changes system security.
 */
public final class SvbkLateAgent {
    private static final String TARGET = "kakiku.pig2mod.entity.Pig2";
    private static final String INTERNAL = "kakiku/pig2mod/entity/Pig2";
    private static final String HOOK = "com.guardianvillager.combat.LatePig2Hook";
    private static final String HOOK_PACKAGE = "com.guardianvillager.combat";
    private static final String PIG_JAR = "pig2mod-1.20.1-2.8.3.jar";
    private static final String MOD_JAR = "sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar";
    private static final String PIG_SHA = "40AF7684524B479426CED039A28594DDB7EFB4E872937BD9DB051F771D9B5DCC";
    private static final String CLASS_SHA = "259F2B229CB2D4E021CC0D380A07E2F2A8740983A73FB042ECCF9C9C15D6BFC3";
    private static final int MAX_CLASS_BYTES = 4 * 1024 * 1024;
    private static final long MAX_MOD_BYTES = 64L * 1024 * 1024;

    private static Instrumentation instrumentation;
    private static String expectedModSha;
    private static Path verifiedCombinedJar;
    private static boolean premainSeen;
    private static Attempt active;
    private static WeakReference<Object> lastServer = new WeakReference<>(null);
    private static String lastStatus = "INACTIVE";

    private SvbkLateAgent() {}

    /** Premain arms only verified predecessor propagation or exact child stock-return compatibility. */
    public static synchronized void premain(String options, Instrumentation inst) {
        if (premainSeen) return;
        premainSeen = true;
        if (inst == null || !validSha(options)) {
            log("premain refused: missing instrumentation or invalid exact mod SHA256");
            return;
        }
        String suppliedSha = options.toUpperCase(java.util.Locale.ROOT);
        try {
            // Premain is the JVM system-loader copy, not Forge's named mod
            // module copy. The external JVM option verifies the final archive;
            // never embed a self-referential full-archive hash in that archive.
            Path combined = exactCombinedJar();
            demand(agentMemberMatches(SvbkLateAgent.class, combined), "AGENT_CODE_SOURCE");
            demand(agentMemberMatches(AgentCompanion.class, combined), "COMPANION_CODE_SOURCE");
            demand(suppliedSha.equals(hashFile(combined, MAX_MOD_BYTES)), "COMBINED_JAR_SHA");
            verifiedCombinedJar = combined;
            expectedModSha = suppliedSha;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable refused) {
            log("premain refused combined origin/hash: " + problem(refused));
            return;
        }
        instrumentation = inst; // genuine premain handle, even if late retransformation is unsupported
        log("PREMAIN_INSTRUMENTATION identity=" + System.identityHashCode(inst)
            + " type=" + inst.getClass().getName());
        // Child-only arm of the exact stock-return controller. Do not alter
        // Pig2's reset/guard choices or instrument other classes.
        try {
            if ("true".equalsIgnoreCase(System.getProperty("Pig2.hukkatsu"))) {
                if (agentMemberMatches(Pig2InitialLoad.class, verifiedCombinedJar)
                        && agentMemberMatches(Pig2StockReturnBodyPatcher.class, verifiedCombinedJar))
                    Pig2InitialLoad.arm(inst, verifiedCombinedJar, expectedModSha);
                else log("initial stock-return bootstrap refused component source mismatch");
            }
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            log("initial stock-return bootstrap unavailable " + problem(failure));
        }
        // One-shot exact launch-service class only, before Pig2 creates the
        // relaunch child. No gameplay retransform and no process launch here.
        try {
            if (agentMemberMatches(Pig2RelaunchPropagation.class, verifiedCombinedJar)
                    && agentMemberMatches(Pig2RelaunchBodyPatcher.class, verifiedCombinedJar))
                Pig2RelaunchPropagation.arm(inst, verifiedCombinedJar, expectedModSha);
            else log("relaunch propagation refused: agent component source mismatch");
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            log("relaunch propagation unavailable: " + problem(failure));
        }
        // Companion verification is separate and only affects overlay fallback.
        try {
            boolean started = AgentCompanion.startVerified(options);
            log("verified companion start result=" + started);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failed) {
            log("companion unavailable: " + problem(failed));
        }
        try {
            log("PREMAIN_RETRANSFORM_CAPABILITY=" + inst.isRetransformClassesSupported());
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            log("PREMAIN_RETRANSFORM_CAPABILITY_UNAVAILABLE_" + problem(failure));
        }
        log("premain ready; waiting for exact dcmm integrated singleplayer lifecycle");
    }

    /** Forward only the actual stock-return context to the verified child controller. */
    public static byte[] patchPig2InitialStockReturn(Module module, ClassLoader loader, String className,
            Class<?> redefined, ProtectionDomain domain, byte[] stock) {
        try {
            byte[] result = Pig2InitialLoad.patchStockReturn(module, loader, className, redefined, domain, stock);
            return result == null ? stock : result;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable denied) {
            return stock;
        }
    }

    /**
     * Called by the SVBK lifecycle only after the target and hook classes exist.
     * The returned status is evidence of the transformer call, not proof that
     * the patched gameplay body has executed.
     */
    public static synchronized String begin(Object server, Class<?> targetClass, Class<?> hookClass) {
        if (server == null) return "PREFLIGHT_REFUSED_NULL_SERVER";
        Pig2RelaunchPropagation.clearForLateLifecycle();
        Pig2InitialLoad.clearBootstrap();
        if (active != null)
            return active.server == server ? active.status : "PREFLIGHT_REFUSED_OTHER_ACTIVE_SERVER";
        if (lastServer.get() == server) return lastStatus;
        Instrumentation inst = instrumentation;
        if (inst == null || expectedModSha == null || verifiedCombinedJar == null) return remember(server, "PREFLIGHT_REFUSED_NO_PREMAIN");
        final Verified verified;
        try {
            verified = verify(server, targetClass, hookClass);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable denied) {
            return remember(server, "PREFLIGHT_REFUSED_" + problem(denied));
        }

        // Only these named game-module edges are permitted; these additions
        // cannot be undone by redefineModule, so add nothing unless necessary.
        // Initial mode is based only on the exact stock-return controller's
        // record and the actual loaded class/module. It does NOT imply gameplay
        // execution or permit a late retry of an unmodifiable initial class.
        try {
            if (Pig2InitialLoad.matchesInitial(targetClass, hookClass, verifiedCombinedJar)) {
                requireLocalSingleplayer(server);
                demand(verified.pigModule.canRead(verified.hookModule)
                    && verified.hookModule.isExported(HOOK_PACKAGE, verified.pigModule), "INITIAL_MODULE_EDGES_NOT_OBSERVED");
                Attempt initial = new Attempt(server, targetClass, inst, null, true);
                initial.status = "INITIAL_STOCK_RETURN_PATCHED_CONSUMER_UNVERIFIED";
                active = initial;
                return remember(server, initial.status);
            }
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable denied) {
            return remember(server, "PREFLIGHT_REFUSED_INITIAL_" + problem(denied));
        }

        // Otherwise the official late path remains unchanged except capability
        // and target modifiability are checked/reported separately and refused.
        try {
            boolean capable = inst.isRetransformClassesSupported();
            boolean modifiable = inst.isModifiableClass(targetClass);
            log("LATE_INSTRUMENTATION identity=" + System.identityHashCode(inst)
                + " type=" + inst.getClass().getName() + " retransform=" + capable
                + " targetModifiable=" + modifiable);
            if (!capable) return remember(server, "PREFLIGHT_REFUSED_RETRANSFORM_UNSUPPORTED");
            if (!modifiable) return remember(server, "PREFLIGHT_REFUSED_TARGET_NOT_MODIFIABLE");
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable denied) {
            return remember(server, "PREFLIGHT_REFUSED_CAPABILITY_" + problem(denied));
        }

        try {
            requireLocalSingleplayer(server);
            ensureModuleEdges(inst, verified.pigModule, verified.hookModule);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable denied) {
            return remember(server, "PREFLIGHT_REFUSED_MODULE_" + problem(denied));
        }
        ExactTransformer transformer = new ExactTransformer(targetClass, verified.loader,
            verified.pigModule, verified.original);
        Attempt attempt = new Attempt(server, targetClass, inst, transformer, false);
        active = attempt;
        boolean keep = false;
        try {
            requireLocalSingleplayer(server);
            inst.addTransformer(transformer, true);
            attempt.registered = true;
            requireLocalSingleplayer(server);
            transformer.arm();
            inst.retransformClasses(targetClass);
            if (transformer.returned) {
                attempt.installed = true;
                attempt.status = "TRANSFORM_RETURNED_RETRANSFORM_COMPLETE";
                keep = true;
            } else if (transformer.observed) {
                attempt.status = "PATCH_FAILED_" + transformer.result;
            } else {
                attempt.status = "NO_TRANSFORM_OBSERVED";
            }
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failure) {
            attempt.status = "RETRANSFORM_FAILED_" + problem(failure);
        } finally {
            transformer.disarm();
            if (!keep) {
                if (attempt.registered) removeOwn(attempt);
                active = null;
            }
        }
        return remember(server, attempt.status);
    }

    /** Cancel only our transform and attempt one exact-class stock retransform. */
    public static synchronized void end(Object server) {
        Attempt attempt = active;
        if (server == null || attempt == null || attempt.server != server) return;
        active = null;
        if (attempt.initial) {
            // The game bridge has already retired its exact server tickets.
            // An initial body stays dormant outside authorized sessions; never
            // attempt to restore a class that the JVM reports unmodifiable.
            remember(server, "INITIAL_BODY_DORMANT_SESSION_CLOSED");
            return;
        }
        attempt.transformer.disarm();
        boolean removeOk = removeOwn(attempt);
        String cleanup;
        if (!attempt.installed) {
            cleanup = "NO_RESTORE_NEEDED";
        } else {
            try {
                if (!attempt.inst.isModifiableClass(attempt.target)) {
                    cleanup = "RESTORE_REFUSED_CLASS_NOT_MODIFIABLE";
                } else {
                    // No other transformer is removed or disabled. This is a
                    // restore attempt, not a promise of byte-for-byte equality.
                    attempt.inst.retransformClasses(attempt.target);
                    cleanup = "RESTORE_RETRANSFORM_COMPLETE";
                }
            } catch (VirtualMachineError | ThreadDeath fatal) {
                throw fatal;
            } catch (Throwable failure) {
                cleanup = "RESTORE_RETRANSFORM_FAILED_" + problem(failure);
            }
        }
        remember(server, cleanup + (removeOk ? "_OWN_TRANSFORMER_REMOVED" : "_OWN_TRANSFORMER_REMOVE_UNCONFIRMED"));
    }

    public static synchronized String status(Object server) {
        if (server == null) return "INACTIVE";
        if (active != null && active.server == server) return active.status;
        return lastServer.get() == server ? lastStatus : "INACTIVE";
    }

    private static boolean removeOwn(Attempt attempt) {
        if (!attempt.registered) return true;
        try {
            boolean removed = attempt.inst.removeTransformer(attempt.transformer);
            attempt.registered = false;
            return removed;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable failed) {
            log("own transformer removal unconfirmed: " + problem(failed));
            return false;
        }
    }

    private static final class Attempt {
        final Object server;
        final Class<?> target;
        final Instrumentation inst;
        final ExactTransformer transformer;
        final boolean initial;
        boolean registered, installed;
        String status = "BEGINNING";
        Attempt(Object server, Class<?> target, Instrumentation inst, ExactTransformer transformer, boolean initial) {
            this.server = server; this.target = target; this.inst = inst; this.transformer = transformer;
            this.initial = initial;
        }
    }

    private record Verified(ClassLoader loader, Module pigModule, Module hookModule, byte[] original) {}

    private static Verified verify(Object server, Class<?> target, Class<?> hook) throws Exception {
        demand(target != null && TARGET.equals(target.getName()), "TARGET_CLASS");
        demand(hook != null && HOOK.equals(hook.getName()) && Modifier.isPublic(hook.getModifiers()), "HOOK_CLASS");
        ClassLoader loader = target.getClassLoader();
        demand(loader != null && hook.getClassLoader() == loader
            && loader != ClassLoader.getSystemClassLoader()
            && loader != SvbkLateAgent.class.getClassLoader(), "GAME_LOADER");
        Module pig = target.getModule(), helper = hook.getModule();
        demand(pig.isNamed() && "pig2mod".equals(pig.getName()), "PIG_MODULE");
        demand(helper.isNamed() && "guardianvillager".equals(helper.getName())
            && HOOK_PACKAGE.equals(hook.getPackageName()), "HOOK_MODULE");
        // Receiving an actual Class object from the existing game loader is
        // sufficient to establish it is loaded; never scan getAllLoadedClasses.
        demand("net.minecraft.client.server.IntegratedServer".equals(server.getClass().getName())
            && server.getClass().getClassLoader() == loader, "NOT_EXACT_INTEGRATED_SERVER");
        requireLocalSingleplayer(server);

        String appdata = System.getenv("APPDATA");
        demand(appdata != null && !appdata.isBlank(), "APPDATA_UNAVAILABLE");
        Path profile = canonicalDirectory(Path.of(appdata)
            .resolve(".minecraft").resolve("versions").resolve("dcmm"));
        Path saves = canonicalDirectory(profile.resolve("saves"));

        Class<?> resource = Class.forName("net.minecraft.world.level.storage.LevelResource", false, loader);
        Object rootResource = resource.getField("f_78182_").get(null);
        Object path = server.getClass().getMethod("m_129843_", resource).invoke(server, rootResource);
        demand(path instanceof Path, "SAVE_PATH_UNAVAILABLE");
        Path currentSave = canonicalDirectory((Path) path, true);
        demand(currentSave.getParent() != null && currentSave.getParent().equals(saves),
            "WRONG_LOCAL_SAVE_PATH");
        // Folder identity is canonical and direct-child; cosmetic display names
        // do not determine authorization. This generation is bound to the
        // specific IntegratedServer object until end(), never to another save.

        Path mods = canonicalDirectory(profile.resolve("mods"));
        Path originalJar = canonicalFile(mods.resolve(PIG_JAR));
        Path hookJar = canonicalFile(mods.resolve(MOD_JAR));
        demand(hookJar.equals(verifiedCombinedJar), "DIFFERENT_PREMAIN_JAR");
        demand(agentMemberMatches(SvbkLateAgent.class, hookJar), "AGENT_CODE_SOURCE");
        demand(agentMemberMatches(Pig2BodyPatcher.class, hookJar), "BODY_PATCHER_CODE_SOURCE");
        demand(sourceMatches(target, originalJar), "PIG_CODE_SOURCE");
        demand(sourceMatches(hook, hookJar), "HOOK_CODE_SOURCE");
        demand(Files.size(originalJar) == 988028L, "PIG_JAR_LENGTH");
        demand(PIG_SHA.equals(hashFile(originalJar, 988028L)), "PIG_JAR_SHA");
        demand(expectedModSha.equals(hashFile(hookJar, MAX_MOD_BYTES)), "HOOK_JAR_SHA");
        byte[] originalBody;
        try (ZipFile zip = new ZipFile(originalJar.toFile())) {
            ZipEntry entry = zip.getEntry(INTERNAL + ".class");
            demand(entry != null && !entry.isDirectory() && entry.getSize() > 0
                && entry.getSize() <= MAX_CLASS_BYTES, "PIG_CLASS_ENTRY");
            try (InputStream stream = zip.getInputStream(entry)) {
                originalBody = stream.readNBytes(MAX_CLASS_BYTES + 1);
            }
            demand(originalBody.length == entry.getSize() && CLASS_SHA.equals(hashBytes(originalBody)), "PIG_CLASS_SHA");
        }
        return new Verified(loader, pig, helper, originalBody);
    }

    /** isPublished() is the vanilla SRG integrated-server Open to LAN guard. */
    private static void requireLocalSingleplayer(Object server) throws Exception {
        Object published = server.getClass().getMethod("m_6992_").invoke(server);
        demand(Boolean.FALSE.equals(published), "INTEGRATED_SERVER_PUBLISHED_TO_LAN");
    }

    private static Path canonicalDirectory(Path expected) throws Exception {
        return canonicalDirectory(expected, false);
    }
    private static Path canonicalDirectory(Path expected, boolean allowFinalDot) throws Exception {
        demand(expected.isAbsolute(), "RELATIVE_DIRECTORY_PATH");
        for (int i = 0; i < expected.getNameCount(); i++) {
            String part = expected.getName(i).toString();
            demand(!"..".equals(part) && (!".".equals(part)
                || allowFinalDot && i == expected.getNameCount() - 1), "LEXICAL_DIRECTORY_ALIAS");
        }
        Path normal = expected.normalize();
        Path real = expected.toRealPath(); // resolve actual path; permit only ROOT's final dot
        demand(real.equals(normal) && Files.isDirectory(real), "REDIRECTED_OR_MISSING_DIRECTORY");
        return real;
    }
    static Path canonicalFile(Path expected) throws Exception {
        Path normal = expected.toAbsolutePath().normalize();
        Path real = normal.toRealPath();
        demand(real.equals(normal) && Files.isRegularFile(real), "REDIRECTED_OR_MISSING_JAR");
        return real;
    }

    /** Same single executable/mod archive; JDK-only and safe before Forge loads. */
    private static Path exactCombinedJar() throws Exception {
        String appdata = System.getenv("APPDATA");
        demand(appdata != null && !appdata.isBlank(), "APPDATA_UNAVAILABLE");
        Path profile = canonicalDirectory(Path.of(appdata).resolve(".minecraft").resolve("versions").resolve("dcmm"));
        Path mods = canonicalDirectory(profile.resolve("mods"));
        return canonicalFile(mods.resolve(MOD_JAR));
    }

    /** Agent helpers must come from the system loader's copy of the exact JAR. */
    static boolean agentMemberMatches(Class<?> type, Path expected) throws Exception {
        ClassLoader system = ClassLoader.getSystemClassLoader();
        if (system == null || SvbkLateAgent.class.getClassLoader() != system
            || SvbkLateAgent.class.getModule().isNamed()
            || type.getClassLoader() != system || type.getModule() != SvbkLateAgent.class.getModule())
            return false;
        ProtectionDomain domain = type.getProtectionDomain();
        return domain != null && domain.getCodeSource() != null && domain.getCodeSource().getLocation() != null
            && "file".equalsIgnoreCase(domain.getCodeSource().getLocation().getProtocol())
            && sourceMatches(type, expected);
    }

    /** SecureJarHandler 2.1.10 roots: union:/absolute/file.jar%23index!/ */
    private static boolean sourceMatches(Class<?> type, Path expected) throws Exception {
        return sourceMatches(type.getProtectionDomain(), expected);
    }
    static boolean sourceMatches(ProtectionDomain domain, Path expected) throws Exception {
        if (domain == null || domain.getCodeSource() == null || domain.getCodeSource().getLocation() == null) return false;
        URI uri = domain.getCodeSource().getLocation().toURI();
        if (uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getRawAuthority() != null) return false;
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            Path path = Path.of(uri);
            return path.isAbsolute() && path.equals(expected) && path.toRealPath().equals(expected);
        }
        if (!"union".equalsIgnoreCase(uri.getScheme())) return false;
        String jarPath = expected.toUri().getPath(), value = uri.getPath();
        if (jarPath == null || jarPath.indexOf('!') >= 0 || value == null) return false;
        String prefix = jarPath + "#";
        boolean windows = java.io.File.separatorChar == '\\';
        if (value.length() <= prefix.length() || !value.regionMatches(windows, 0, prefix, 0, prefix.length())) return false;
        String suffix = value.substring(prefix.length());
        if (!suffix.endsWith("!/")) return false;
        String digits = suffix.substring(0, suffix.length() - 2);
        if (digits.isEmpty() || digits.length() > 10) return false;
        for (int i = 0; i < digits.length(); i++) if (digits.charAt(i) < '0' || digits.charAt(i) > '9') return false;
        return true;
    }

    private static void ensureModuleEdges(Instrumentation inst, Module pig, Module helper) throws Exception {
        boolean read = !pig.canRead(helper), export = !helper.isExported(HOOK_PACKAGE, pig);
        demand(!read || inst.isModifiableModule(pig), "PIG_MODULE_NOT_MODIFIABLE");
        demand(!export || inst.isModifiableModule(helper), "HOOK_MODULE_NOT_MODIFIABLE");
        demand(helper.getPackages().contains(HOOK_PACKAGE), "HOOK_PACKAGE_MISSING");
        if (read) inst.redefineModule(pig, Set.of(helper), Map.of(), Map.of(), Set.of(), Map.of());
        if (export) inst.redefineModule(helper, Set.of(), Map.of(HOOK_PACKAGE, Set.of(pig)), Map.of(), Set.of(), Map.of());
        demand(pig.canRead(helper) && helper.isExported(HOOK_PACKAGE, pig), "EXACT_MODULE_EDGE_NOT_OBSERVED");
        if (read || export) log("exact game module edge added: read=" + read + " export=" + export);
    }

    private static final class ExactTransformer implements ClassFileTransformer {
        final Class<?> target;
        final ClassLoader loader;
        final Module module;
        final byte[] original;
        final AtomicBoolean armed = new AtomicBoolean(false);
        volatile Thread caller;
        volatile boolean observed, returned;
        volatile String result = "NOT_OBSERVED";

        ExactTransformer(Class<?> target, ClassLoader loader, Module module, byte[] original) {
            this.target = target; this.loader = loader; this.module = module; this.original = original.clone();
        }
        void arm() { caller = Thread.currentThread(); armed.set(true); }
        void disarm() { armed.set(false); caller = null; }

        @Override
        public byte[] transform(Module incomingModule, ClassLoader incomingLoader, String className,
                Class<?> redefined, ProtectionDomain domain, byte[] incoming) {
            if (redefined != target || incomingLoader != loader || incomingModule != module
                || !INTERNAL.equals(className) || Thread.currentThread() != caller
                || !armed.compareAndSet(true, false)) return null;
            observed = true;
            try {
                demand(incoming != null && incoming.length > 0 && incoming.length <= MAX_CLASS_BYTES, "INCOMING_BYTES");
                byte[] changed = Pig2BodyPatcher.patch(incoming.clone(), original.clone(), loader);
                demand(changed != null && changed.length > 0 && changed.length <= MAX_CLASS_BYTES
                    && !Arrays.equals(changed, incoming), "NO_CHANGED_BODY");
                result = "CHANGED_BODY_RETURNED";
                returned = true;
                return changed;
            } catch (VirtualMachineError | ThreadDeath fatal) {
                throw fatal;
            } catch (Throwable failed) {
                result = problem(failed);
                return null;
            }
        }
    }

    private static boolean validSha(String candidate) {
        if (candidate == null || candidate.length() != 64) return false;
        for (int i = 0; i < candidate.length(); i++) {
            char c = candidate.charAt(i);
            if (!(c >= '0' && c <= '9') && !(c >= 'a' && c <= 'f') && !(c >= 'A' && c <= 'F')) return false;
        }
        return true;
    }
    static String hashBytes(byte[] data) throws Exception {
        return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
    static String hashFile(Path file, long limit) throws Exception {
        long size = Files.size(file);
        demand(size > 0 && size <= limit, "JAR_LENGTH_RANGE");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long read = 0; byte[] buffer = new byte[32 * 1024];
        try (InputStream stream = Files.newInputStream(file)) {
            for (int n; (n = stream.read(buffer)) != -1;) {
                read += n;
                demand(read <= limit, "JAR_LENGTH_CHANGED");
                digest.update(buffer, 0, n);
            }
        }
        demand(read == size && Files.size(file) == size, "JAR_LENGTH_CHANGED");
        return HexFormat.of().withUpperCase().formatHex(digest.digest());
    }
    private static final class Refusal extends Exception {
        Refusal(String reason) { super(reason); }
    }
    private static void demand(boolean ok, String reason) throws Refusal {
        if (!ok) throw new Refusal(reason);
    }
    private static String problem(Throwable error) {
        if (error instanceof Refusal) return error.getMessage();
        return error.getClass().getSimpleName();
    }
    private static String remember(Object server, String status) {
        lastServer = new WeakReference<>(server); lastStatus = status;
        log(status); return status;
    }
    private static void log(String message) {
        System.err.println("[SVBK late agent 1.1.30 pid=" + ProcessHandle.current().pid() + "] " + message);
        // Never invoke an unverified companion helper during failed premain
        // origin checks. Its bounded diagnostic accepts status text only.
        if (verifiedCombinedJar != null) {
            try {
                AgentCompanion.noteAgentStatus(message.replaceAll("[^A-Za-z0-9_.:= ()+\\-]", "_"));
            } catch (VirtualMachineError | ThreadDeath fatal) {
                throw fatal;
            } catch (Throwable ignored) { }
        }
    }
}