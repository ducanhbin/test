package svbk.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.io.InputStream;

/**
 * One-hop preservation of the already authorized exact combined-agent option.
 * Pig2's original SERVICE-layer f02 rebuilds the child command and f16 keeps
 * only memory options. This transformer may preserve ONE verified option in
 * f16; it never creates a process, changes a property/environment, intercepts
 * ProcessBuilder or modifies any other class or Pig2's on-start checks.
 */
final class Pig2RelaunchPropagation {
    private static final String TARGET = "kakiku/pig2mod/xform/MyCheckB";
    private static final String PIG_JAR = "pig2mod-1.20.1-2.8.3.jar";
    private static final String PIG_SHA = "40AF7684524B479426CED039A28594DDB7EFB4E872937BD9DB051F771D9B5DCC";
    private static final String CHECK_SHA = "722A12F3F285687FF207B99EFA4580186F6A98D2E5C9E4615CBE180392235F20";
    private static final int CHECK_BYTES = 24891;
    private static final long PIG_BYTES = 988028L;
    private static final String AGENT_PREFIX = "-javaagent:";
    private static boolean attempted;
    private static volatile EarlyTransformer active;

    private Pig2RelaunchPropagation() {}

    /** Called once from verified combined-JAR Java premain, not from game mod code. */
    static synchronized void arm(Instrumentation inst, Path combined, String suppliedSha) throws Exception {
        if (attempted) return;
        attempted = true;
        if (inst == null || combined == null || !AgentCompanion.exactDcmmLaunch()) {
            log("PROPAGATION_REFUSED_PROFILE");
            return;
        }
        final String marker = System.getProperty("Pig2.hukkatsu");
        if ("true".equalsIgnoreCase(marker)) {
            log("PROPAGATION_CHILD_MARKER_SKIP");
            return;
        }
        if (marker != null && !"false".equalsIgnoreCase(marker)) {
            log("PROPAGATION_REFUSED_RELAUNCH_MARKER");
            return;
        }
        // Inspect JVM input arguments ONLY; never read/log game program args.
        List<String> inputs = ManagementFactory.getRuntimeMXBean().getInputArguments();
        if (hasPig2OwnAgent(inputs)) {
            log("PROPAGATION_PIG2_OWN_AGENT_SKIP");
            return;
        }
        String authorized = selectAuthorizedAgentArgument(inputs, combined, suppliedSha, marker);
        if (authorized == null) {
            log("PROPAGATION_REFUSED_EXACT_OPTION");
            return;
        }
        Path original = SvbkLateAgent.canonicalFile(combined.getParent().resolve(PIG_JAR));
        if (Files.size(original) != PIG_BYTES || !PIG_SHA.equals(SvbkLateAgent.hashFile(original, PIG_BYTES))) {
            log("PROPAGATION_REFUSED_ORIGINAL_JAR");
            return;
        }
        try (ZipFile zip = new ZipFile(original.toFile())) {
            ZipEntry entry = zip.getEntry(TARGET + ".class");
            if (entry == null || entry.isDirectory() || entry.getSize() != CHECK_BYTES) {
                log("PROPAGATION_REFUSED_ORIGINAL_CLASS");
                return;
            }
            byte[] data;
            try (InputStream input = zip.getInputStream(entry)) {
                data = input.readNBytes(CHECK_BYTES + 1);
            }
            if (data.length != CHECK_BYTES || !CHECK_SHA.equals(SvbkLateAgent.hashBytes(data))) {
                log("PROPAGATION_REFUSED_ORIGINAL_CLASS");
                return;
            }
        }
        EarlyTransformer transformer = new EarlyTransformer(inst, original, authorized);
        inst.addTransformer(transformer, false); // initial definition only; never retransform early class
        active = transformer;
        log("PROPAGATION_ARMED_EXACT_SERVICE_CLASS");
        // Bounded retirement when Pig2 has no reason to load the launch helper.
        // No external process or persistent state is created.
        try {
            Thread watchdog = new Thread(() -> {
                try { Thread.sleep(60_000L); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                finally { transformer.cancelIfUnclaimed("PROPAGATION_TIMEOUT"); }
            }, "SVBK-relaunch-transformer-retire");
            watchdog.setDaemon(true);
            watchdog.start();
        } catch (VirtualMachineError | ThreadDeath fatal) {
            transformer.cancelIfUnclaimed("PROPAGATION_WATCHDOG_REFUSED");
            throw fatal;
        } catch (Throwable failed) {
            transformer.cancelIfUnclaimed("PROPAGATION_WATCHDOG_REFUSED");
        }
    }

    /** No early transformer should remain armed after the late game lifecycle starts. */
    static void clearForLateLifecycle() {
        EarlyTransformer transformer = active;
        if (transformer != null) transformer.cancelIfUnclaimed("PROPAGATION_LATE_LIFECYCLE");
    }

    /** Pure option selection: one exact already-present argument or null. */
    static String selectAuthorizedAgentArgument(List<String> inputs, Path combined, String suppliedSha, String marker) {
        if (inputs == null || inputs.size() > 4096 || combined == null || !combined.isAbsolute()
            || combined.getFileName() == null || !validSha(suppliedSha)
            || marker != null && !"false".equalsIgnoreCase(marker) || hasPig2OwnAgent(inputs))
            return null;
        String selected = null;
        String exactName = combined.getFileName().toString();
        try {
            for (String arg : inputs) {
                if (arg == null || !arg.startsWith(AGENT_PREFIX)) continue;
                String rest = arg.substring(AGENT_PREFIX.length());
                int delimiter = rest.indexOf('=');
                String rawPath = delimiter >= 0 ? rest.substring(0, delimiter) : rest;
                Path path;
                try { path = Path.of(rawPath); }
                catch (RuntimeException invalid) {
                    if (rawPath.toLowerCase(Locale.ROOT).contains("sinhvienbachkhoa-")
                        || rawPath.toLowerCase(Locale.ROOT).contains("svbk-late-pig2-agent-")) return null;
                    continue;
                }
                Path base = path.getFileName();
                if (base == null) continue;
                String name = base.toString(), lower = name.toLowerCase(Locale.ROOT);
                boolean svbkFamily = lower.startsWith("sinhvienbachkhoa-") || lower.startsWith("svbk-late-pig2-agent-");
                if (!name.equalsIgnoreCase(exactName)) {
                    if (svbkFamily) return null;
                    continue; // unrelated agent, never copied or logged
                }
                if (!path.isAbsolute() || !path.equals(combined) || containsAlias(path)
                    || delimiter < 0 || !suppliedSha.equalsIgnoreCase(rest.substring(delimiter + 1))
                    || selected != null) return null;
                selected = arg; // return only the exact observed, verified option
            }
        } catch (RuntimeException failure) { return null; }
        return selected;
    }

    private static boolean containsAlias(Path path) {
        for (Path part : path) if (".".equals(part.toString()) || "..".equals(part.toString())) return true;
        return false;
    }
    private static boolean hasPig2OwnAgent(List<String> inputs) {
        if (inputs == null) return false;
        for (String arg : inputs)
            if (arg != null && arg.startsWith(AGENT_PREFIX)
                && arg.substring(AGENT_PREFIX.length()).toLowerCase(Locale.ROOT).contains("pig2_agent")) return true;
        return false;
    }
    private static boolean validSha(String candidate) {
        if (candidate == null || candidate.length() != 64) return false;
        for (int i = 0; i < candidate.length(); i++) {
            char c = candidate.charAt(i);
            if (!(c >= '0' && c <= '9') && !(c >= 'a' && c <= 'f') && !(c >= 'A' && c <= 'F')) return false;
        }
        return true;
    }

    /** Pure first-stage classifier; actual callback also verifies module/loader identity and JAR bytes. */
    static boolean isServiceDefinition(String className, boolean redefined, String moduleName,
                                       String loaderClassName, String loaderName) {
        return !redefined && TARGET.equals(className) && "pig2mod".equals(moduleName)
            && "cpw.mods.cl.ModuleClassLoader".equals(loaderClassName) && "LAYER SERVICE".equals(loaderName);
    }

    private static final class EarlyTransformer implements ClassFileTransformer {
        final Instrumentation inst;
        final Path original;
        final String authorized;
        final AtomicBoolean claimed = new AtomicBoolean(false);
        final AtomicBoolean retired = new AtomicBoolean(false);

        EarlyTransformer(Instrumentation inst, Path original, String authorized) {
            this.inst = inst; this.original = original; this.authorized = authorized;
        }

        @Override
        public byte[] transform(Module module, ClassLoader loader, String className,
                Class<?> classBeingRedefined, ProtectionDomain domain, byte[] incoming) {
            if (module == null || loader == null || !module.isNamed() || module.getClassLoader() != loader
                || module.getLayer() == null || !isServiceDefinition(className, classBeingRedefined != null,
                    module.getName(), loader.getClass().getName(), loader.getName())
                || !claimed.compareAndSet(false, true)) return null;
            try {
                // Refuse wrong source and transformed input, even with matching
                // names. Only the exact raw original class bytes are supported.
                if (!SvbkLateAgent.sourceMatches(domain, original)
                    || incoming == null || incoming.length != CHECK_BYTES
                    || !CHECK_SHA.equals(SvbkLateAgent.hashBytes(incoming))
                    || Files.size(original) != PIG_BYTES
                    || !PIG_SHA.equals(SvbkLateAgent.hashFile(original, PIG_BYTES))) {
                    log("PROPAGATION_REFUSED_SERVICE_SOURCE_BYTES");
                    return null;
                }
                byte[] patched = Pig2RelaunchBodyPatcher.patch(incoming.clone(), authorized);
                if (patched == null || patched.length < 1 || patched.length > 4 * 1024 * 1024
                    || Arrays.equals(incoming, patched)) {
                    log("PROPAGATION_PATCH_REFUSED");
                    return null;
                }
                log("PROPAGATION_PATCH_RETURNED_EXACT_F16");
                return patched; // return is not evidence of a child launch
            } catch (VirtualMachineError | ThreadDeath fatal) {
                throw fatal;
            } catch (Throwable failure) {
                log("PROPAGATION_PATCH_FAILED_" + failure.getClass().getSimpleName());
                return null;
            } finally {
                retire("PROPAGATION_ONE_SHOT");
            }
        }

        void cancelIfUnclaimed(String reason) {
            if (claimed.compareAndSet(false, true)) retire(reason);
        }
        void retire(String reason) {
            if (!retired.compareAndSet(false, true)) return;
            if (active == this) active = null;
            boolean removed = false;
            try { removed = inst.removeTransformer(this); }
            catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
            catch (Throwable ignored) { /* still inert; all later callbacks are refused */ }
            log(reason + (removed ? "_REMOVED" : "_REMOVE_UNCONFIRMED"));
        }
    }

    private static void log(String status) {
        String line = "1.1.30 pid=" + ProcessHandle.current().pid() + " " + status;
        System.err.println("[SVBK relaunch] " + line);
        // Peer helper writes only bounded status + PID in the existing log.
        try { AgentCompanion.noteAgentStatus(line); }
        catch (VirtualMachineError | ThreadDeath fatal) { throw fatal; }
        catch (Throwable ignored) { /* stderr already has status, no alternate IO */ }
    }
}