package svbk.agent;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Exact-build ordinary Java launch-argument propagation for the already-authorized
 * dcmm predecessor. No process/JDK hooks, game/launcher property changes, or attach.
 * The caller verifies the original JAR and the currently running agent's file/hash.
 */
public final class Pig2RelaunchBodyPatcher implements Opcodes {
    private static final String TARGET = "kakiku/pig2mod/xform/MyCheckB";
    private static final String METHOD = "f16";
    private static final String DESC = "()[Ljava/lang/String;";
    private static final String ORIGINAL_SHA =
            "722a12f3f285687ff207b99efa4580186f6a98d2e5c9e4615cbe180392235f20";
    private static final String JAR = "sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar";
    private static final String PREFIX = "-javaagent:";
    private static final String STRING_ARRAY = "[Ljava/lang/String;";

    private Pig2RelaunchBodyPatcher() { }

    /** Exact original class + validated argument syntax; null means leave stock bytes alone. */
    public static byte[] patch(byte[] incoming, String exactAgentArg) {
        if (incoming == null || incoming.length != 24891 || !validArg(exactAgentArg)) return null;
        try {
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(incoming));
            if (!ORIGINAL_SHA.equals(digest)) return null;
            ClassReader reader = new ClassReader(incoming);
            ClassNode before = read(incoming);
            if (!TARGET.equals(before.name) || !"java/lang/Object".equals(before.superName)) return null;
            MethodNode target = method(before);
            if (target == null || target.access != ACC_PRIVATE || !exactReturns(target)) return null;

            // Using the input ClassReader's symbol table lets ClassWriter copy untouched
            // method bodies directly; no ClassNode re-emission of unrelated methods.
            // This is a straight-line insertion: original StackMap frames are retained.
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            final int[] patchedMethods = {0}, returns = {0}, injections = {0};
            ClassVisitor visitor = new ClassVisitor(ASM9, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String desc,
                                                           String signature, String[] exceptions) {
                    MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);
                    if (!METHOD.equals(name) || !DESC.equals(desc)) return mv;
                    patchedMethods[0]++;
                    return new MethodVisitor(ASM9, mv) {
                        @Override public void visitInsn(int opcode) {
                            if (opcode == ARETURN && ++returns[0] == 2) {
                                // f16 stock success array contains ONLY -Xmx/-Xms. Therefore
                                // the exact -javaagent token cannot already be in it.
                                // Append once, preserving every original element and order.
                                super.visitInsn(DUP);
                                super.visitInsn(ARRAYLENGTH);
                                super.visitInsn(ICONST_1);
                                super.visitInsn(IADD);
                                super.visitMethodInsn(INVOKESTATIC, "java/util/Arrays", "copyOf",
                                        "([Ljava/lang/Object;I)[Ljava/lang/Object;", false);
                                super.visitTypeInsn(CHECKCAST, STRING_ARRAY);
                                super.visitInsn(DUP);
                                super.visitInsn(DUP);
                                super.visitInsn(ARRAYLENGTH);
                                super.visitInsn(ICONST_1);
                                super.visitInsn(ISUB);
                                super.visitLdcInsn(exactAgentArg);
                                super.visitInsn(AASTORE);
                                injections[0]++;
                            }
                            super.visitInsn(opcode);
                        }
                    };
                }
            };
            reader.accept(visitor, 0);
            if (patchedMethods[0] != 1 || returns[0] != 2 || injections[0] != 1) return null;
            byte[] result = writer.toByteArray();
            ClassNode after = read(result);
            MethodNode changed = method(after);
            if (!sameSchema(before, after) || changed == null || !exactPatchedReturns(changed, exactAgentArg))
                return null;
            return result;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable mismatch) {
            return null;
        }
    }

    /** The manager owns real path/source/full SHA verification. Never read argv or filesystem here. */
    private static boolean validArg(String candidate) {
        if (candidate == null || candidate.length() > 4096 || !candidate.startsWith(PREFIX)) return false;
        int eq = candidate.indexOf('=', PREFIX.length());
        if (eq <= PREFIX.length() || eq != candidate.lastIndexOf('=') || candidate.length() - eq != 65)
            return false;
        String pathText = candidate.substring(PREFIX.length(), eq);
        String sha = candidate.substring(eq + 1);
        if (!sha.matches("(?i)[0-9a-f]{64}") || !pathText.matches("^[A-Za-z]:\\\\.*")) return false;
        for (int i = 0; i < pathText.length(); i++) {
            char c = pathText.charAt(i);
            if (Character.isISOControl(c) || c == '"') return false;
        }
        try {
            Path path = Path.of(pathText);
            if (!path.isAbsolute() || !path.normalize().equals(path) || !path.toString().equals(pathText)
                    || !leaf(path, JAR)) return false;
            Path p = path.getParent();
            if (!leaf(p, "mods")) return false;
            p = p.getParent();
            if (!leaf(p, "dcmm")) return false;
            p = p.getParent();
            if (!leaf(p, "versions")) return false;
            return leaf(p.getParent(), ".minecraft");
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    private static boolean leaf(Path path, String exact) {
        return path != null && path.getFileName() != null && exact.equals(path.getFileName().toString());
    }

    private static ClassNode read(byte[] bytes) {
        ClassNode node = new ClassNode(ASM9);
        new ClassReader(bytes).accept(node, ClassReader.EXPAND_FRAMES);
        return node;
    }

    private static MethodNode method(ClassNode klass) {
        MethodNode found = null;
        for (MethodNode m : klass.methods) {
            if (!METHOD.equals(m.name) || !DESC.equals(m.desc)) continue;
            if (found != null) return null;
            found = m;
        }
        return found;
    }

    private static AbstractInsnNode prev(AbstractInsnNode n) {
        n = n.getPrevious();
        while (n != null && n.getOpcode() < 0) n = n.getPrevious();
        return n;
    }

    private static List<AbstractInsnNode> returnOps(MethodNode m) {
        List<AbstractInsnNode> returns = new ArrayList<>();
        for (AbstractInsnNode n : m.instructions) if (n.getOpcode() == ARETURN) returns.add(n);
        return returns;
    }

    private static boolean emptyExceptionReturn(AbstractInsnNode r) {
        AbstractInsnNode array = prev(r);
        return array instanceof TypeInsnNode t && array.getOpcode() == ANEWARRAY
                && "java/lang/String".equals(t.desc)
                && prev(array) != null && prev(array).getOpcode() == ICONST_0;
    }

    private static boolean exactReturns(MethodNode m) {
        List<AbstractInsnNode> returns = returnOps(m);
        if (returns.size() != 2 || m.tryCatchBlocks.size() != 1
                || !"java/lang/Exception".equals(m.tryCatchBlocks.get(0).type)
                || !emptyExceptionReturn(returns.get(0))) return false;
        AbstractInsnNode cast = prev(returns.get(1));
        if (!(cast instanceof TypeInsnNode t) || cast.getOpcode() != CHECKCAST || !STRING_ARRAY.equals(t.desc))
            return false;
        AbstractInsnNode invoke = prev(cast);
        return invoke instanceof MethodInsnNode call && invoke.getOpcode() == INVOKEINTERFACE
                && call.itf && "java/util/List".equals(call.owner) && "toArray".equals(call.name)
                && "([Ljava/lang/Object;)[Ljava/lang/Object;".equals(call.desc);
    }

    private static boolean exactPatchedReturns(MethodNode m, String arg) {
        List<AbstractInsnNode> returns = returnOps(m);
        if (returns.size() != 2 || !emptyExceptionReturn(returns.get(0))) return false;
        AbstractInsnNode store = prev(returns.get(1));
        if (store == null || store.getOpcode() != AASTORE) return false;
        AbstractInsnNode literal = prev(store);
        if (!(literal instanceof LdcInsnNode l) || !arg.equals(l.cst)) return false;
        int count = 0;
        for (AbstractInsnNode n : m.instructions) if (n instanceof LdcInsnNode value && arg.equals(value.cst)) count++;
        return count == 1;
    }

    private static boolean sameSchema(ClassNode a, ClassNode b) {
        if (!Objects.equals(a.name, b.name) || !Objects.equals(a.superName, b.superName)
                || !Objects.equals(a.signature, b.signature)
                || a.version != b.version || a.access != b.access
                || !a.interfaces.equals(b.interfaces)
                || a.fields.size() != b.fields.size() || a.methods.size() != b.methods.size()) return false;
        for (int i = 0; i < a.fields.size(); i++) {
            FieldNode f = a.fields.get(i), g = b.fields.get(i);
            if (!f.name.equals(g.name) || !f.desc.equals(g.desc) || f.access != g.access
                    || !Objects.equals(f.signature, g.signature) || !Objects.equals(f.value, g.value)) return false;
        }
        for (int i = 0; i < a.methods.size(); i++) {
            MethodNode x = a.methods.get(i), y = b.methods.get(i);
            if (!x.name.equals(y.name) || !x.desc.equals(y.desc) || x.access != y.access
                    || !Objects.equals(x.signature, y.signature)
                    || !Objects.equals(x.exceptions, y.exceptions)) return false;
        }
        return true;
    }
}
