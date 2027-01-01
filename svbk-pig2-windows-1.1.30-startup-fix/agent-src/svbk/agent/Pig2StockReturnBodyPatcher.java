package svbk.agent;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Exact-build outer game transformer compatibility seam.
 * Stock private transform runs first and unchanged. Only its non-null result for
 * the initial definition of the known Pig2 entity, or the exact current outer
 * transformer's own redefinition, is passed to the controller for verification.
 * No private transformer, JDK class, global state, or original JAR is changed.
 */
public final class Pig2StockReturnBodyPatcher implements Opcodes {
    private static final String OWNER = "kakiku/pig2mod/xform/MyXformer2";
    private static final String PIG = "kakiku/pig2mod/entity/Pig2";
    private static final String OUTER = "(Ljava/lang/Module;Ljava/lang/ClassLoader;Ljava/lang/String;"
            + "Ljava/lang/Class;Ljava/security/ProtectionDomain;[B)[B";
    private static final String INNER = "(Ljava/lang/String;[B)[B";
    private static final String ORIGINAL_SHA =
            "666d5df19925aeb5081a423cf3e34eb9aea612b276273313c0da492cf6c927ea";
    private static final String AGENT = "svbk.agent.SvbkLateAgent";
    private static final String BRIDGE = "patchPig2InitialStockReturn";
    private static final String THROWABLE = "java/lang/Throwable";
    private static final String CLASS = "java/lang/Class";
    private static final String LOADER = "java/lang/ClassLoader";
    private static final String ITE = "java/lang/reflect/InvocationTargetException";

    private static final Object[] STOCK_LOCALS = {
            OWNER, "java/lang/Module", LOADER, "java/lang/String", CLASS,
            "java/security/ProtectionDomain", "[B", "[B"
    };
    private static final Object[] ERROR_LOCALS = {
            OWNER, "java/lang/Module", LOADER, "java/lang/String", CLASS,
            "java/security/ProtectionDomain", "[B", "[B", THROWABLE
    };
    private static final String[] ARG_DESCS = {
            "Ljava/lang/Module;", "Ljava/lang/ClassLoader;", "Ljava/lang/String;",
            "Ljava/lang/Class;", "Ljava/security/ProtectionDomain;", "[B"
    };

    private Pig2StockReturnBodyPatcher() { }

    /** Reject absent, modified, re-patched, or unsupported bytes. */
    public static byte[] patch(byte[] original) {
        if (original == null || original.length != 100666) return null;
        try {
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
            if (!ORIGINAL_SHA.equals(digest)) return null;
            ClassNode before = read(original);
            MethodNode outer = outer(before);
            if (!OWNER.equals(before.name) || !"java/lang/Object".equals(before.superName)
                    || outer == null || outer.access != ACC_PUBLIC || !exactStock(outer)) return null;

            ClassReader reader = new ClassReader(original);
            // Raw-copy untouched methods/metadata via original ClassReader symbol table.
            // Original outer has no branch or handler; emit explicit expanded new frames.
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            int[] methods = {0}, returns = {0};
            ClassVisitor visitor = new ClassVisitor(ASM9, writer) {
                @Override public MethodVisitor visitMethod(int access, String name, String desc,
                                                           String signature, String[] exceptions) {
                    MethodVisitor out = super.visitMethod(access, name, desc, signature, exceptions);
                    if (!"transform".equals(name) || !OUTER.equals(desc)) return out;
                    methods[0]++;
                    return new MethodVisitor(ASM9, out) {
                        @Override public void visitInsn(int opcode) {
                            if (opcode != ARETURN) {
                                super.visitInsn(opcode);
                                return;
                            }
                            returns[0]++;
                            emitStockReturn(mv);
                        }
                    };
                }
            };
            reader.accept(visitor, ClassReader.EXPAND_FRAMES);
            if (methods[0] != 1 || returns[0] != 1) return null;
            byte[] result = writer.toByteArray();
            ClassNode after = read(result);
            MethodNode changed = outer(after);
            if (!sameSchema(before, after) || changed == null || !exactPatchedPrefix(changed))
                return null;
            return result;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable mismatch) {
            return null;
        }
    }

    private static ClassNode read(byte[] bytes) {
        ClassNode node = new ClassNode(ASM9);
        new ClassReader(bytes).accept(node, ClassReader.EXPAND_FRAMES);
        return node;
    }

    private static MethodNode outer(ClassNode c) {
        MethodNode result = null;
        for (MethodNode m : c.methods) {
            if (!"transform".equals(m.name) || !OUTER.equals(m.desc)) continue;
            if (result != null) return null;
            result = m;
        }
        return result;
    }

    private static List<AbstractInsnNode> real(MethodNode m) {
        List<AbstractInsnNode> list = new ArrayList<>();
        for (AbstractInsnNode n : m.instructions) if (n.getOpcode() >= 0) list.add(n);
        return list;
    }

    private static boolean referenceLoad(AbstractInsnNode n, int slot) {
        return n instanceof VarInsnNode v && n.getOpcode() == ALOAD && v.var == slot;
    }

    private static boolean prefix(List<AbstractInsnNode> ops) {
        return ops.size() >= 5 && referenceLoad(ops.get(0), 0) && referenceLoad(ops.get(1), 3)
                && referenceLoad(ops.get(2), 6)
                && ops.get(3) instanceof MethodInsnNode stock
                && stock.getOpcode() == INVOKEVIRTUAL && !stock.itf && OWNER.equals(stock.owner)
                && "transform".equals(stock.name) && INNER.equals(stock.desc);
    }

    private static boolean exactStock(MethodNode outer) {
        List<AbstractInsnNode> ops = real(outer);
        return ops.size() == 5 && prefix(ops) && ops.get(4).getOpcode() == ARETURN
                && outer.tryCatchBlocks.isEmpty();
    }

    private static boolean exactPatchedPrefix(MethodNode outer) {
        List<AbstractInsnNode> ops = real(outer);
        if (!prefix(ops) || !(ops.get(4) instanceof VarInsnNode save)
                || save.getOpcode() != ASTORE || save.var != 7
                || outer.tryCatchBlocks.size() != 1 || !THROWABLE.equals(outer.tryCatchBlocks.get(0).type))
            return false;
        int stockCalls = 0, returns = 0;
        for (AbstractInsnNode n : ops) {
            if (n.getOpcode() == ARETURN) returns++;
            if (n instanceof MethodInsnNode m && OWNER.equals(m.owner)
                    && "transform".equals(m.name) && INNER.equals(m.desc)) stockCalls++;
        }
        return stockCalls == 1 && returns == 2;
    }

    private static boolean sameSchema(ClassNode a, ClassNode b) {
        if (!Objects.equals(a.name, b.name) || !Objects.equals(a.superName, b.superName)
                || !Objects.equals(a.signature, b.signature)
                || a.version != b.version || a.access != b.access
                || !a.interfaces.equals(b.interfaces) || a.fields.size() != b.fields.size()
                || a.methods.size() != b.methods.size()) return false;
        for (int i = 0; i < a.fields.size(); i++) {
            FieldNode x = a.fields.get(i), y = b.fields.get(i);
            if (!x.name.equals(y.name) || !x.desc.equals(y.desc) || x.access != y.access
                    || !Objects.equals(x.signature, y.signature) || !Objects.equals(x.value, y.value)) return false;
        }
        for (int i = 0; i < a.methods.size(); i++) {
            MethodNode x = a.methods.get(i), y = b.methods.get(i);
            if (!x.name.equals(y.name) || !x.desc.equals(y.desc) || x.access != y.access
                    || !Objects.equals(x.signature, y.signature)
                    || !Objects.equals(x.exceptions, y.exceptions)) return false;
        }
        return true;
    }

    private static void frame(MethodVisitor v, Object[] locals, Object... stack) {
        v.visitFrame(F_NEW, locals.length, locals, stack.length, stack);
    }
    private static void load(MethodVisitor v, int slot) { v.visitVarInsn(ALOAD, slot); }
    private static void save(MethodVisitor v, int slot) { v.visitVarInsn(ASTORE, slot); }
    private static void smallInt(MethodVisitor v, int n) {
        if (n >= 0 && n <= 5) v.visitInsn(ICONST_0 + n);
        else v.visitIntInsn(BIPUSH, n);
    }
    private static void systemLoader(MethodVisitor v) {
        v.visitMethodInsn(INVOKESTATIC, LOADER, "getSystemClassLoader", "()Ljava/lang/ClassLoader;", false);
    }

    /** At entry the exact private stock transform has returned a byte[] (or null) on the stack. */
    private static void emitStockReturn(MethodVisitor v) {
        Label stockReturn = new Label(), begin = new Label(), end = new Label();
        Label checkSelf = new Label(), permitted = new Label();
        Label recover = new Label(), fatalCheck = new Label(), fatal = new Label();
        v.visitTryCatchBlock(begin, end, recover, THROWABLE);

        save(v, 7); // Never modify the stock result or the input argument array.
        load(v, 7);
        v.visitJumpInsn(IFNULL, stockReturn);

        // A: only the exact entity's initial definition (never redefinition).
        v.visitLdcInsn(PIG);
        load(v, 3);
        v.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
        v.visitJumpInsn(IFEQ, checkSelf);
        load(v, 4);
        v.visitJumpInsn(IFNONNULL, stockReturn);
        v.visitJumpInsn(GOTO, permitted);

        // B: only the real outer caller's own class redefinition. This does
        // not permit any other class, even with a matching package or name.
        // The controller additionally validates module/loader/source/hash,
        // previous state and the single-use self-preservation authorization.
        v.visitLabel(checkSelf);
        frame(v, STOCK_LOCALS);
        v.visitLdcInsn(OWNER);
        load(v, 3);
        v.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
        v.visitJumpInsn(IFEQ, stockReturn);
        load(v, 4);
        load(v, 0);
        v.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        v.visitJumpInsn(IF_ACMPNE, stockReturn);

        v.visitLabel(permitted);
        frame(v, STOCK_LOCALS);
        v.visitLabel(begin);
        // No direct linkage to a foreign loader or named game module.
        v.visitLdcInsn(AGENT);
        v.visitInsn(ICONST_0);
        systemLoader(v);
        v.visitMethodInsn(INVOKESTATIC, CLASS, "forName", "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", false);
        save(v, 8);
        load(v, 8);
        v.visitMethodInsn(INVOKEVIRTUAL, CLASS, "getClassLoader", "()Ljava/lang/ClassLoader;", false);
        systemLoader(v);
        v.visitJumpInsn(IF_ACMPNE, stockReturn);

        load(v, 8);
        v.visitLdcInsn(BRIDGE);
        smallInt(v, ARG_DESCS.length);
        v.visitTypeInsn(ANEWARRAY, CLASS);
        for (int i = 0; i < ARG_DESCS.length; i++) {
            v.visitInsn(DUP);
            smallInt(v, i);
            v.visitLdcInsn(Type.getType(ARG_DESCS[i]));
            v.visitInsn(AASTORE);
        }
        v.visitMethodInsn(INVOKEVIRTUAL, CLASS, "getMethod",
                "(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;", false);

        v.visitInsn(ACONST_NULL);
        smallInt(v, ARG_DESCS.length);
        v.visitTypeInsn(ANEWARRAY, "java/lang/Object");
        for (int i = 0; i < ARG_DESCS.length; i++) {
            v.visitInsn(DUP);
            smallInt(v, i);
            load(v, i < 5 ? i + 1 : 7); // complete original callback context + STOCK result
            v.visitInsn(AASTORE);
        }
        v.visitMethodInsn(INVOKEVIRTUAL, "java/lang/reflect/Method", "invoke",
                "(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;", false);
        save(v, 8);
        load(v, 8);
        v.visitTypeInsn(INSTANCEOF, "[B");
        v.visitJumpInsn(IFEQ, stockReturn); // null/other value -> original byte[] identity
        load(v, 8);
        v.visitTypeInsn(CHECKCAST, "[B");
        v.visitLabel(end);
        v.visitInsn(ARETURN);

        v.visitLabel(recover);
        frame(v, STOCK_LOCALS, THROWABLE);
        save(v, 8);
        // Public reflection wraps target failures; never swallow fatal VM termination.
        load(v, 8);
        v.visitTypeInsn(INSTANCEOF, ITE);
        v.visitJumpInsn(IFEQ, fatalCheck);
        load(v, 8);
        v.visitTypeInsn(CHECKCAST, ITE);
        v.visitMethodInsn(INVOKEVIRTUAL, ITE, "getCause", "()Ljava/lang/Throwable;", false);
        save(v, 9);
        load(v, 9);
        v.visitJumpInsn(IFNULL, fatalCheck);
        load(v, 9);
        save(v, 8);

        v.visitLabel(fatalCheck);
        frame(v, ERROR_LOCALS);
        load(v, 8);
        v.visitTypeInsn(INSTANCEOF, "java/lang/VirtualMachineError");
        v.visitJumpInsn(IFNE, fatal);
        load(v, 8);
        v.visitTypeInsn(INSTANCEOF, "java/lang/ThreadDeath");
        v.visitJumpInsn(IFEQ, stockReturn);
        v.visitLabel(fatal);
        frame(v, ERROR_LOCALS);
        load(v, 8);
        v.visitInsn(ATHROW);

        v.visitLabel(stockReturn);
        frame(v, STOCK_LOCALS);
        load(v, 7);
        v.visitInsn(ARETURN);
    }
}
