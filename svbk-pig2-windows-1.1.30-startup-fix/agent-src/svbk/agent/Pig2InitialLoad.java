package svbk.agent;

import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.module.ResolvedModule;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Child-premain compatibility gate for this exact Pig2 release. The only CFT
 * installed here observes the initial definition of Pig2's own SERVICE-layer
 * MyXformer2. It returns a bounded, precomputed change to the outer overload's
 * stock result; it never transforms an unrelated class, resets a transformer,
 * redefines a module, retransforms a loaded class, or modifies an archive.
 */
final class Pig2InitialLoad {
    private static final String SERVICE = "kakiku/pig2mod/xform/MyXformer2";
    private static final String SERVICE_DOTTED = "kakiku.pig2mod.xform.MyXformer2";
    private static final String ENTITY = "kakiku/pig2mod/entity/Pig2";
    private static final String ENTITY_DOTTED = "kakiku.pig2mod.entity.Pig2";
    private static final String HOOK = "com.guardianvillager.combat.LatePig2Hook";
    private static final String HOOK_PACKAGE = "com.guardianvillager.combat";
    private static final String PIG_MODULE = "pig2mod";
    private static final String HOOK_MODULE = "guardianvillager";
    private static final String SERVICE_LOADER = "cpw.mods.cl.ModuleClassLoader";
    private static final String GAME_LOADER = "cpw.mods.modlauncher.TransformingClassLoader";
    private static final String PIG_JAR = "pig2mod-1.20.1-2.8.3.jar";
    private static final String PIG_SHA = "40AF7684524B479426CED039A28594DDB7EFB4E872937BD9DB051F771D9B5DCC";
    private static final long PIG_BYTES = 988028L;
    private static final String SERVICE_SHA = "666D5DF19925AEB5081A423CF3E34EB9AEA612B276273313C0DA492CF6C927EA";
    private static final int SERVICE_BYTES = 100666;
    private static final String ENTITY_SHA = "259F2B229CB2D4E021CC0D380A07E2F2A8740983A73FB042ECCF9C9C15D6BFC3";
    private static final int ENTITY_BYTES = 57458;
    private static final String STOCK_AGENT = "pig2_agent.jar";
    private static final String STOCK_AGENT_SHA = "A34C94AC26CD32E10C589F9A7406F88BF64277A2F3C71A07B7216B16746DFFD2";
    private static final long STOCK_AGENT_BYTES = 6597L;
    private static final long MAX_COMBINED_BYTES = 64L * 1024 * 1024;
    private static final int MAX_CLASS_BYTES = 4 * 1024 * 1024;
    private static final String OUTER_DESC =
        "(Ljava/lang/Module;Ljava/lang/ClassLoader;Ljava/lang/String;Ljava/lang/Class;Ljava/security/ProtectionDomain;[B)[B";
    private static final String AGENT_PREFIX = "-javaagent:";
    private static final int STOCK_OPEN = 0, STOCK_CLAIMED = 1, STOCK_CLOSED = 2;
    private static volatile State state;
    private static volatile InitialRecord initial;
    private static boolean attempted;

    private Pig2InitialLoad() {}

    /** Verified child premain only. No gameplay class is defined or resolved. */
    static synchronized void arm(Instrumentation inst, Path combined, String sha) throws Exception {
        if (attempted) return;
        attempted = true;
        if (inst == null || combined == null || !validSha(sha)
                || !"true".equals(System.getProperty("Pig2.hukkatsu"))
                || !AgentCompanion.exactDcmmLaunch()) {
            log("INITIAL_REFUSED_CHILD_PROFILE"); return;
        }
        String digest = sha.toUpperCase(Locale.ROOT);
        Path exactCombined = SvbkLateAgent.canonicalFile(combined);
        if (!exactCombined.equals(combined)
                || !SvbkLateAgent.agentMemberMatches(Pig2InitialLoad.class, combined)
                || !SvbkLateAgent.agentMemberMatches(Pig2StockReturnBodyPatcher.class, combined)
                || !SvbkLateAgent.agentMemberMatches(Pig2BodyPatcher.class, combined)
                || !digest.equals(SvbkLateAgent.hashFile(combined, MAX_COMBINED_BYTES))
                || !hasExactChildOptions(ManagementFactory.getRuntimeMXBean().getInputArguments(), combined, digest)) {
            log("INITIAL_REFUSED_CHILD_OPTION_OR_ORIGIN"); return;
        }

        Path pig = SvbkLateAgent.canonicalFile(combined.getParent().resolve(PIG_JAR));
        if (!pinnedPig(pig)) { log("INITIAL_REFUSED_PIG_ARCHIVE"); return; }
        byte[] originalService, originalEntity;
        try (ZipFile zip = new ZipFile(pig.toFile())) {
            originalService = exactEntry(zip, SERVICE + ".class", SERVICE_BYTES, SERVICE_SHA);
            originalEntity = exactEntry(zip, ENTITY + ".class", ENTITY_BYTES, ENTITY_SHA);
        }
        if (originalService == null || originalEntity == null) {
            log("INITIAL_REFUSED_PIG_ENTRIES"); return;
        }
        byte[] patchedService = Pig2StockReturnBodyPatcher.patch(originalService.clone());
        byte[] patchedEntity = Pig2BodyPatcher.patch(originalEntity.clone(), originalEntity.clone(), null);
        if (!changed(patchedService, originalService) || !changed(patchedEntity, originalEntity)) {
            log("INITIAL_REFUSED_PRECOMPUTED_BODY"); return;
        }
        StackWalker walker = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
        State next = new State(inst, pig, combined, digest, patchedService, patchedEntity, walker);
        state = next;
        try {
            next.registered.set(true);
            inst.addTransformer(next.bootstrap, false);
            log("INITIAL_ARMED_EXACT_SERVICE_OUTER");
        } catch (VirtualMachineError | ThreadDeath fatal) {
            next.closeStock(); next.bootstrap.retire("INITIAL_REGISTER_FATAL"); throw fatal;
        } catch (Throwable denied) {
            next.closeStock(); next.bootstrap.retire("INITIAL_REGISTER_REFUSED"); return;
        }
        try {
            Thread watchdog = new Thread(() -> {
                try { Thread.sleep(60_000L); }
                catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                finally { next.bootstrap.cancelIfUnclaimed("INITIAL_BOOTSTRAP_TIMEOUT"); }
            }, "SVBK-initial-bootstrap-retire");
            watchdog.setDaemon(true);
            watchdog.start();
        } catch (VirtualMachineError | ThreadDeath fatal) {
            next.bootstrap.cancelIfUnclaimed("INITIAL_WATCHDOG_FATAL"); throw fatal;
        } catch (Throwable denied) {
            next.bootstrap.cancelIfUnclaimed("INITIAL_WATCHDOG_REFUSED");
        }
    }

    /** Retire our registration only; successful record is needed on later local saves. */
    static void clearBootstrap() {
        State s = state;
        if (s == null) return;
        s.closeStock();
        s.closeSelf();
        s.bootstrap.cancelIfUnclaimed("INITIAL_BOOTSTRAP_LATE_LIFECYCLE");
        if (s.service != null && !s.stockObserved.get() && initial == null
                && s.missingStockLogged.compareAndSet(false, true))
            log("INITIAL_STOCK_NOT_OBSERVED_BEFORE_WORLD");
    }

    /**
     * Invoked by SvbkLateAgent's public forwarder after the stock outer
     * transform has run. Denied and exceptional nonfatal paths return the
     * identical stock object, including null. No target redefinition.
     */
    static byte[] patchStockReturn(Module module, ClassLoader loader, String name,
            Class<?> redefined, ProtectionDomain domain, byte[] stock) {
        State s = state;
        if (s != null && SERVICE.equals(name) && redefined != null) {
            // One lifetime-bounded carry-forward when the exact recorded SERVICE
            // class itself returns its original body during its own normal reset.
            // The caller executes the existing redefinition; we never initiate one.
            if (s.selfPhase.get() != STOCK_OPEN) return stock;
            try {
                ServiceRecord boot = s.service;
                if (boot == null || stock == null || stock.length != SERVICE_BYTES
                        || module != boot.module || loader != boot.loader
                        || module == null || loader == null || !module.isNamed()
                        || !PIG_MODULE.equals(module.getName()) || module.getClassLoader() != loader
                        || !SERVICE_LOADER.equals(loader.getClass().getName())
                        || !"LAYER SERVICE".equals(loader.getName())
                        || !SERVICE_DOTTED.equals(redefined.getName())
                        || redefined.getModule() != module || redefined.getClassLoader() != loader
                        || !officialServiceCaller(s, boot, redefined)
                        || !SvbkLateAgent.sourceMatches(domain, s.pig)
                        || !SvbkLateAgent.sourceMatches(redefined.getProtectionDomain(), s.pig)
                        || !moduleSourceMatches(module, s.pig)
                        || !SERVICE_SHA.equals(SvbkLateAgent.hashBytes(stock))) {
                    if (s.selfDeniedLogged.compareAndSet(false, true))
                        log("RECOVERY_SELF_REFUSED_EXACT_IDENTITY_OR_STOCK");
                    return stock;
                }
                if (!pinnedPig(s.pig)
                        || !SvbkLateAgent.agentMemberMatches(SvbkLateAgent.class, s.combined)
                        || !SvbkLateAgent.agentMemberMatches(Pig2InitialLoad.class, s.combined)
                        || !SvbkLateAgent.agentMemberMatches(Pig2StockReturnBodyPatcher.class, s.combined)
                        || !s.sha.equals(SvbkLateAgent.hashFile(s.combined, MAX_COMBINED_BYTES))) {
                    if (s.selfDeniedLogged.compareAndSet(false, true))
                        log("RECOVERY_SELF_REFUSED_ARCHIVE_CHANGED");
                    return stock;
                }
                byte[] replacement = s.patchedService.clone();
                if (!s.selfPhase.compareAndSet(STOCK_OPEN, STOCK_CLAIMED)) return stock;
                log("RECOVERY_SELF_RESET_OBSERVED");
                log("RECOVERY_SELF_CALLBACK_PRESERVED_ONCE");
                return replacement;
            } catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
            catch (Throwable failed) {
                if (s.selfDeniedLogged.compareAndSet(false, true))
                    log("RECOVERY_SELF_REFUSED_" + failed.getClass().getSimpleName());
                return stock;
            }
        }
        if (s == null || s.stockPhase.get() != STOCK_OPEN
                || redefined != null || !ENTITY.equals(name)
                || stock == null || stock.length != ENTITY_BYTES
                || module == null || loader == null
                || !module.isNamed() || !PIG_MODULE.equals(module.getName())
                || module.getClassLoader() != loader || module.getLayer() == null
                || !GAME_LOADER.equals(loader.getClass().getName())
                || !"TRANSFORMER".equals(loader.getName())) return stock;
        s.stockObserved.set(true);
        try {
            ServiceRecord boot = s.service;
            if (boot == null || !officialServiceCaller(s, boot, null)
                    || boot.module == module || boot.loader == loader
                    || !SvbkLateAgent.sourceMatches(domain, s.pig)
                    || !moduleSourceMatches(module, s.pig)
                    || !ENTITY_SHA.equals(SvbkLateAgent.hashBytes(stock))) {
                log("INITIAL_STOCK_REFUSED_SOURCE_OR_CALLER"); return stock;
            }
            ModuleLayer layer = module.getLayer();
            Module helper = layer.findModule(HOOK_MODULE).orElse(null);
            if (helper == null || helper.getLayer() != layer || !helper.isNamed()
                    || !HOOK_MODULE.equals(helper.getName())
                    || helper.getClassLoader() != loader || !helper.getPackages().contains(HOOK_PACKAGE)
                    || !moduleSourceMatches(helper, s.combined)
                    || !module.canRead(helper) || !helper.isExported(HOOK_PACKAGE, module)) {
                log("INITIAL_STOCK_REFUSED_EXACT_MODULE_LINK"); return stock;
            }
            if (!pinnedPig(s.pig)
                    || !s.sha.equals(SvbkLateAgent.hashFile(s.combined, MAX_COMBINED_BYTES))) {
                log("INITIAL_STOCK_REFUSED_ARCHIVE_CHANGED"); return stock;
            }
            byte[] replacement = s.patchedEntity.clone();
            // A single valid callback claims the exact definition forever. The
            // published record is only evidence this method supplied bytes;
            // actual hook execution remains a separate runtime condition.
            if (!s.stockPhase.compareAndSet(STOCK_OPEN, STOCK_CLAIMED)) return stock;
            initial = new InitialRecord(module, helper, loader, s.pig, s.combined);
            log("INITIAL_STOCK_RETURNED_EXACT_PIG2_BODY");
            return replacement;
        } catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable failure) {
            log("INITIAL_STOCK_REFUSED_" + failure.getClass().getSimpleName()); return stock;
        }
    }

    /**
     * Read-only identity handshake at a verified local game lifecycle.
     * It never certifies downstream transformed bytes or opens a save gate.
     */
    static boolean matchesInitial(Class<?> target, Class<?> hook, Path combined) {
        InitialRecord r = initial;
        if (r == null || target == null || hook == null || combined == null
                || !ENTITY_DOTTED.equals(target.getName()) || !HOOK.equals(hook.getName())
                || target.getClassLoader() != r.loader || hook.getClassLoader() != r.loader
                || target.getModule() != r.pigModule || hook.getModule() != r.hookModule
                || !combined.equals(r.combined)) return false;
        try {
            return r.pigModule.canRead(r.hookModule)
                && r.hookModule.isExported(HOOK_PACKAGE, r.pigModule)
                && moduleSourceMatches(r.pigModule, r.pig)
                && moduleSourceMatches(r.hookModule, r.combined)
                && SvbkLateAgent.sourceMatches(target.getProtectionDomain(), r.pig)
                && SvbkLateAgent.sourceMatches(hook.getProtectionDomain(), r.combined);
        } catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable denied) { return false; }
    }

    /** Explicitly identify the immediate logical caller, skipping JVM reflection frames only. */
    private static boolean officialServiceCaller(State s, ServiceRecord boot, Class<?> requiredCaller) throws Exception {
        List<StackWalker.StackFrame> frames = s.walker.walk(stream -> stream.limit(5).toList());
        if (frames.size() < 4) return false;
        StackWalker.StackFrame f0 = frames.get(0), f1 = frames.get(1),
                f2 = frames.get(2), f3 = frames.get(3);
        if (f0.getDeclaringClass() != Pig2InitialLoad.class || !"officialServiceCaller".equals(f0.getMethodName())
                || f1.getDeclaringClass() != Pig2InitialLoad.class || !"patchStockReturn".equals(f1.getMethodName())
                || f2.getDeclaringClass() != SvbkLateAgent.class || !"patchPig2InitialStockReturn".equals(f2.getMethodName())
                || !SERVICE_DOTTED.equals(f3.getClassName()) || !"transform".equals(f3.getMethodName())
                || !OUTER_DESC.equals(f3.getDescriptor())) return false;
        Class<?> caller = f3.getDeclaringClass();
        return (requiredCaller == null || caller == requiredCaller)
            && caller.getModule() == boot.module && caller.getClassLoader() == boot.loader
            && SvbkLateAgent.sourceMatches(caller.getProtectionDomain(), s.pig);
    }

    /** The system Agent is already verified, but the actual child options must agree. */
    private static boolean hasExactChildOptions(List<String> args, Path combined, String digest) throws Exception {
        if (args == null || args.size() > 4096) return false;
        String tmp = System.getProperty("java.io.tmpdir");
        if (tmp == null || tmp.isBlank()) return false;
        Path stockPath = SvbkLateAgent.canonicalFile(Path.of(tmp).resolve(STOCK_AGENT));
        // The stock agent must be the byte-exact archive already supplied by Pig2.
        if (Files.size(stockPath) != STOCK_AGENT_BYTES
                || !STOCK_AGENT_SHA.equals(SvbkLateAgent.hashFile(stockPath, STOCK_AGENT_BYTES))) return false;
        int ours = 0, stock = 0;
        for (String arg : args) {
            if (arg == null || !arg.startsWith(AGENT_PREFIX)) continue;
            String rest = arg.substring(AGENT_PREFIX.length());
            int split = rest.indexOf('=');
            String rawPath = split < 0 ? rest : rest.substring(0, split);
            Path path;
            try { path = Path.of(rawPath); }
            catch (RuntimeException invalid) { return false; }
            if (path.getFileName() == null) continue;
            String leaf = path.getFileName().toString().toLowerCase(Locale.ROOT);
            if (leaf.startsWith("sinhvienbachkhoa-") || leaf.startsWith("svbk-late-pig2-agent-")) {
                if (!path.isAbsolute() || alias(path) || !path.equals(combined)
                        || split < 0 || !digest.equalsIgnoreCase(rest.substring(split + 1))) return false;
                if (++ours != 1) return false;
            } else if (leaf.startsWith("pig2_agent")) {
                if (!path.isAbsolute() || alias(path) || !path.equals(stockPath) || split >= 0) return false;
                if (++stock != 1) return false;
            }
        }
        return ours == 1 && stock == 1;
    }

    private static boolean alias(Path p) {
        for (Path part : p) if (".".equals(part.toString()) || "..".equals(part.toString())) return true;
        return false;
    }

    private static boolean pinnedPig(Path pig) throws Exception {
        return Files.size(pig) == PIG_BYTES && PIG_SHA.equals(SvbkLateAgent.hashFile(pig, PIG_BYTES));
    }

    private static byte[] exactEntry(ZipFile zip, String name, int size, String digest) throws Exception {
        ZipEntry e = zip.getEntry(name);
        if (e == null || e.isDirectory() || e.getSize() != size) return null;
        byte[] bytes;
        try (InputStream stream = zip.getInputStream(e)) { bytes = stream.readNBytes(size + 1); }
        return bytes.length == size && digest.equals(SvbkLateAgent.hashBytes(bytes)) ? bytes : null;
    }

    private static boolean changed(byte[] out, byte[] original) {
        return out != null && out.length > 0 && out.length <= MAX_CLASS_BYTES && !Arrays.equals(out, original);
    }

    /** Verify named module reference without resolving/defining any class from it. */
    private static boolean moduleSourceMatches(Module module, Path expected) throws Exception {
        ModuleLayer layer = module.getLayer();
        if (layer == null || !module.isNamed()
                || layer.findModule(module.getName()).orElse(null) != module) return false;
        ResolvedModule resolved = layer.configuration().findModule(module.getName()).orElse(null);
        if (resolved == null || resolved.configuration() != layer.configuration()) return false;
        URI uri = resolved.reference().location().orElse(null);
        if (uri == null || uri.getRawAuthority() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) return false;
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            Path path = Path.of(uri);
            return path.isAbsolute() && path.equals(expected) && path.toRealPath().equals(expected);
        }
        if (!"union".equalsIgnoreCase(uri.getScheme())) return false;
        String jarPath = expected.toUri().getPath(), value = uri.getPath();
        if (jarPath == null || value == null || jarPath.indexOf('!') >= 0) return false;
        String prefix = jarPath + "#";
        boolean windows = java.io.File.separatorChar == '\\';
        if (value.length() <= prefix.length()
                || !value.regionMatches(windows, 0, prefix, 0, prefix.length())) return false;
        String suffix = value.substring(prefix.length());
        if (!suffix.endsWith("!/")) return false;
        String index = suffix.substring(0, suffix.length() - 2);
        if (index.isEmpty() || index.length() > 10) return false;
        for (int n = 0; n < index.length(); n++) if (index.charAt(n) < '0' || index.charAt(n) > '9') return false;
        return true;
    }

    private static boolean validSha(String s) {
        if (s == null || s.length() != 64) return false;
        for (int n = 0; n < s.length(); n++) {
            char c = s.charAt(n);
            if (!(c >= '0' && c <= '9' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F')) return false;
        }
        return true;
    }

    private record ServiceRecord(Module module, ClassLoader loader) {}
    private record InitialRecord(Module pigModule, Module hookModule, ClassLoader loader, Path pig, Path combined) {}

    private static final class State {
        final Instrumentation inst;
        final Path pig, combined;
        final String sha;
        final byte[] patchedService, patchedEntity;
        final StackWalker walker;
        final AtomicInteger stockPhase = new AtomicInteger(STOCK_OPEN);
        final AtomicInteger selfPhase = new AtomicInteger(STOCK_OPEN);
        final AtomicBoolean selfDeniedLogged = new AtomicBoolean(false);
        final AtomicBoolean stockObserved = new AtomicBoolean(false);
        final AtomicBoolean missingStockLogged = new AtomicBoolean(false);
        final AtomicBoolean registered = new AtomicBoolean(false);
        final Bootstrap bootstrap;
        volatile ServiceRecord service;
        State(Instrumentation inst, Path pig, Path combined, String sha,
                byte[] patchedService, byte[] patchedEntity, StackWalker walker) {
            this.inst = inst; this.pig = pig; this.combined = combined; this.sha = sha;
            this.patchedService = patchedService.clone(); this.patchedEntity = patchedEntity.clone();
            this.walker = walker; this.bootstrap = new Bootstrap(this);
        }
        void closeStock() { stockPhase.compareAndSet(STOCK_OPEN, STOCK_CLOSED); }
        void closeSelf() { selfPhase.compareAndSet(STOCK_OPEN, STOCK_CLOSED); }
    }

    private static final class Bootstrap implements ClassFileTransformer {
        final State s;
        final AtomicBoolean claimed = new AtomicBoolean(false);
        final AtomicBoolean retired = new AtomicBoolean(false);
        Bootstrap(State s) { this.s = s; }

        @Override public byte[] transform(Module module, ClassLoader loader, String name,
                Class<?> redefined, ProtectionDomain domain, byte[] incoming) {
            if (redefined != null || !SERVICE.equals(name) || module == null || loader == null
                    || !module.isNamed() || !PIG_MODULE.equals(module.getName())
                    || module.getClassLoader() != loader || module.getLayer() == null
                    || !SERVICE_LOADER.equals(loader.getClass().getName())
                    || !"LAYER SERVICE".equals(loader.getName())
                    || !claimed.compareAndSet(false, true)) return null;
            try {
                if (!SvbkLateAgent.sourceMatches(domain, s.pig)
                        || !moduleSourceMatches(module, s.pig)
                        || incoming == null || incoming.length != SERVICE_BYTES
                        || !SERVICE_SHA.equals(SvbkLateAgent.hashBytes(incoming))
                        || !pinnedPig(s.pig)) {
                    s.closeStock(); log("INITIAL_SERVICE_REFUSED_EXACT_ORIGIN"); return null;
                }
                byte[] replacement = s.patchedService.clone();
                s.service = new ServiceRecord(module, loader);
                log("INITIAL_SERVICE_RETURNED_EXACT_OUTER");
                return replacement;
            } catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
            catch (Throwable failure) {
                s.closeStock();
                log("INITIAL_SERVICE_REFUSED_" + failure.getClass().getSimpleName()); return null;
            } finally { retire("INITIAL_BOOTSTRAP_ONE_SHOT"); }
        }
        void cancelIfUnclaimed(String reason) {
            if (claimed.compareAndSet(false, true)) {
                s.closeStock(); retire(reason);
            }
        }
        void retire(String reason) {
            if (!retired.compareAndSet(false, true)) return;
            boolean removed = false;
            try {
                if (s.registered.getAndSet(false)) removed = s.inst.removeTransformer(this);
            } catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
            catch (Throwable ignored) { /* inert after claim */ }
            log(reason + (removed ? "_REMOVED" : "_REMOVE_UNCONFIRMED"));
        }
    }

    private static void log(String status) {
        System.err.println("[SVBK initial load 1.1.30 pid=" + ProcessHandle.current().pid() + "] " + status);
        try { AgentCompanion.noteAgentStatus(status); }
        catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable ignored) { /* stderr already contains bounded status */ }
    }
}
