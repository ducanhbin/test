package svbk.agent;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Exact-build, body-only patch. Never loads or initializes the game class while emitting frames. */
public final class Pig2BodyPatcher implements Opcodes {
    private static final String PIG = "kakiku/pig2mod/entity/Pig2";
    private static final String SUPER = "net/minecraft/world/entity/animal/Pig";
    private static final String HOOK = "com/guardianvillager/combat/LatePig2Hook";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String SERVER_LEVEL = "net/minecraft/server/level/ServerLevel";
    private static final String CLIENT_LEVEL = "net/minecraft/client/multiplayer/ClientLevel";
    private static final String REASON = "net/minecraft/world/entity/Entity$RemovalReason";
    private static final String REASON_DESC = "L" + REASON + ";";
    private static final String CALLBACK_DESC = "Lnet/minecraft/world/level/entity/EntityInLevelCallback;";
    private static final String REMOVE_DESC = "(" + REASON_DESC + ")V";
    private static final String THROWABLE = "java/lang/Throwable";
    private static final String ORIGINAL_SHA256 =
            "259f2b229cb2d4e021cc0d380a07e2f2a8740983a73fb042eccf9c9c15d6bfc3";
    private static final Object[] TICK_LOCALS = { PIG };
    private static final Object[] TICK_ERROR_LOCALS = { PIG, THROWABLE };
    private static final Object[] REMOVE_LOCALS = { PIG, REASON };
    private static final Object[] REMOVE_ERROR_LOCALS = { PIG, REASON, THROWABLE };

    private Pig2BodyPatcher() { }

    /** Returns null on absent, unsupported, re-patched, or mismatching input. */
    public static byte[] patch(byte[] incoming, byte[] original, ClassLoader targetLoader) {
        if (incoming == null || original == null || incoming.length > 4_000_000
                || original.length != 57458 || incoming.length < 1) return null;
        try {
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
            if (!ORIGINAL_SHA256.equals(digest)) return null;
            ClassReader inputReader = new ClassReader(incoming);
            ClassNode baseline = read(new ClassReader(original));
            ClassNode input = read(inputReader);

            if (!expected(baseline) || !expected(input) || !sameSchema(baseline, input))
                return null;
            MethodNode baseTick = method(baseline, "m_8119_", "()V");
            MethodNode baseRemove = method(baseline, "m_142467_", REMOVE_DESC);
            MethodNode baseRevive = method(baseline, "myRevive", "()V");
            MethodNode tick = method(input, "m_8119_", "()V");
            MethodNode remove = method(input, "m_142467_", REMOVE_DESC);
            MethodNode revive = method(input, "myRevive", "()V");
            // Constant-pool order, debug metadata, labels and StackMap frames may differ at
            // retransformation. Real opcodes, operands, branch destinations and handlers may not.
            if (!fingerprint(baseTick).equals(fingerprint(tick))
                    || !fingerprint(baseRemove).equals(fingerprint(remove))
                    || !fingerprint(baseRevive).equals(fingerprint(revive))
                    || !fingerprint(method(baseline, "isOshimai", "()Z"))
                            .equals(fingerprint(method(input, "isOshimai", "()Z")))) return null;

            // Capture all other incoming methods, not only original JAR bodies:
            // unrelated code left by other transformers is preserved as received.
            Map<String, List<Object>> unchanged = new java.util.HashMap<>();
            for (MethodNode m : input.methods) {
                if (m != tick && m != remove && m != revive) unchanged.put(key(m), fingerprint(m));
            }
            patchTick(tick);
            patchRemove(remove);
            patchRevive(revive);

            // Expanded original frames are retained. New control-flow joins have explicit
            // expanded frames. COMPUTE_MAXS never asks the live loader for a superclass.
            ClassWriter writer = new ClassWriter(inputReader, ClassWriter.COMPUTE_MAXS);
            input.accept(writer);
            byte[] result = writer.toByteArray();
            ClassNode checked = read(new ClassReader(result));
            if (!sameSchema(input, checked) || !sameSchema(baseline, checked)) return null;
            for (MethodNode m : checked.methods) {
                List<Object> old = unchanged.get(key(m));
                if (old != null && !old.equals(fingerprint(m))) return null;
            }
            if (!hasCall(method(checked, "m_8119_", "()V"), HOOK, "claimAndPrepare")
                    || !hasCall(method(checked, "m_142467_", REMOVE_DESC), HOOK, "claimClient")
                    || !hasCall(method(checked, "m_142467_", REMOVE_DESC), HOOK, "verifyClient")
                    || !hasCall(method(checked, "myRevive", "()V"), HOOK, "suppressRecovery")) return null;
            return result;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable mismatch) {
            return null;
        }
    }

    private static ClassNode read(ClassReader reader) {
        ClassNode node = new ClassNode(ASM9);
        reader.accept(node, ClassReader.EXPAND_FRAMES);
        return node;
    }

    private static String key(MethodNode m) { return m.name + m.desc; }

    private static MethodNode method(ClassNode c, String name, String desc) {
        for (MethodNode m : c.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) return m;
        }
        throw new IllegalArgumentException("missing method: " + name + desc);
    }

    private static boolean field(ClassNode c, String name, String desc, int flags) {
        for (FieldNode f : c.fields) if (name.equals(f.name))
            return desc.equals(f.desc) && f.access == flags;
        return false;
    }

    private static boolean expected(ClassNode c) {
        if (!PIG.equals(c.name) || !SUPER.equals(c.superName)) return false;
        if (!field(c, "mIsJisatsu", "Z", ACC_PRIVATE)
                || !field(c, "mLevelCallbackBackup", CALLBACK_DESC, ACC_PRIVATE)
                || !field(c, "gAliveServerPigs", "Ljava/util/Set;", ACC_PRIVATE | ACC_STATIC | ACC_FINAL))
            return false;
        MethodNode t = method(c, "m_8119_", "()V"), r = method(c, "m_142467_", REMOVE_DESC);
        MethodNode o = method(c, "isOshimai", "()Z");
        MethodNode revive = method(c, "myRevive", "()V");
        return t.access == ACC_PUBLIC && r.access == ACC_PUBLIC
                && o.access == (ACC_PUBLIC | ACC_STATIC) && revive.access == ACC_PRIVATE;
    }

    private static boolean sameSchema(ClassNode a, ClassNode b) {
        if (!Objects.equals(a.name, b.name) || !Objects.equals(a.superName, b.superName)
                || a.version != b.version || a.access != b.access
                || !a.interfaces.equals(b.interfaces)
                || a.fields.size() != b.fields.size() || a.methods.size() != b.methods.size()) return false;
        TreeSet<String> af = new TreeSet<>(), bf = new TreeSet<>(), am = new TreeSet<>(), bm = new TreeSet<>();
        for (FieldNode f : a.fields) af.add(f.name + "\u0000" + f.desc + "\u0000" + f.access);
        for (FieldNode f : b.fields) bf.add(f.name + "\u0000" + f.desc + "\u0000" + f.access);
        for (MethodNode m : a.methods) am.add(key(m) + "\u0000" + m.access);
        for (MethodNode m : b.methods) bm.add(key(m) + "\u0000" + m.access);
        return af.size() == a.fields.size() && bf.size() == b.fields.size()
                && am.size() == a.methods.size() && bm.size() == b.methods.size()
                && af.equals(bf) && am.equals(bm);
    }

    /** Compare semantic code shapes independent of label identities, frames and constant-pool indexes. */
    private static List<Object> fingerprint(MethodNode m) {
        IdentityHashMap<LabelNode, Integer> positions = new IdentityHashMap<>();
        int pos = 0;
        for (AbstractInsnNode i : m.instructions) {
            if (i instanceof LabelNode l) positions.put(l, pos);
            if (i.getOpcode() >= 0) pos++;
        }
        List<Object> result = new ArrayList<>();
        for (AbstractInsnNode i : m.instructions) {
            if (i.getOpcode() < 0) continue;
            List<Object> parts = new ArrayList<>();
            parts.add(i.getOpcode());
            parts.add(i.getType());
            if (i instanceof IntInsnNode x) parts.add(x.operand);
            else if (i instanceof VarInsnNode x) parts.add(x.var);
            else if (i instanceof TypeInsnNode x) parts.add(x.desc);
            else if (i instanceof FieldInsnNode x) parts.addAll(List.of(x.owner, x.name, x.desc));
            else if (i instanceof MethodInsnNode x) parts.addAll(List.of(x.owner, x.name, x.desc, x.itf));
            else if (i instanceof InvokeDynamicInsnNode x) {
                parts.addAll(List.of(x.name, x.desc, x.bsm));
                parts.add(Arrays.asList(x.bsmArgs));
            }
            else if (i instanceof JumpInsnNode x) parts.add(position(positions, x.label));
            else if (i instanceof LdcInsnNode x) parts.add(x.cst);
            else if (i instanceof IincInsnNode x) parts.addAll(List.of(x.var, x.incr));
            else if (i instanceof TableSwitchInsnNode x) {
                parts.addAll(List.of(x.min, x.max, position(positions, x.dflt)));
                for (LabelNode l : x.labels) parts.add(position(positions, l));
            }
            else if (i instanceof LookupSwitchInsnNode x) {
                parts.add(position(positions, x.dflt));
                parts.add(new ArrayList<>(x.keys));
                for (LabelNode l : x.labels) parts.add(position(positions, l));
            }
            else if (i instanceof MultiANewArrayInsnNode x) parts.addAll(List.of(x.desc, x.dims));
            else if (!(i instanceof InsnNode)) throw new IllegalArgumentException("unknown opcode node");
            result.add(parts);
        }
        List<Object> handlers = new ArrayList<>();
        for (TryCatchBlockNode t : m.tryCatchBlocks)
            handlers.add(Arrays.asList(position(positions, t.start), position(positions, t.end),
                    position(positions, t.handler), t.type));
        result.add(handlers);
        return result;
    }

    private static int position(IdentityHashMap<LabelNode, Integer> positions, LabelNode l) {
        Integer p = positions.get(l);
        if (p == null) throw new IllegalArgumentException("foreign label");
        return p;
    }

    private static boolean hasCall(MethodNode m, String owner, String name) {
        for (AbstractInsnNode i : m.instructions)
            if (i instanceof MethodInsnNode n && owner.equals(n.owner) && name.equals(n.name)) return true;
        return false;
    }

    private static InsnNode insn(int op) { return new InsnNode(op); }
    private static VarInsnNode load(int n) { return new VarInsnNode(ALOAD, n); }
    private static VarInsnNode store(int n) { return new VarInsnNode(ASTORE, n); }
    private static void call(InsnList list, String name, String desc) {
        list.add(new MethodInsnNode(INVOKESTATIC, HOOK, name, desc, false));
    }
    private static void ownCall(InsnList list, int opcode, String name, String desc) {
        list.add(new MethodInsnNode(opcode, PIG, name, desc, false));
    }
    private static void ownField(InsnList list, int opcode, String name, String desc) {
        list.add(new FieldInsnNode(opcode, PIG, name, desc));
    }
    private static void frame(InsnList list, Object[] locals, Object... stack) {
        list.add(new FrameNode(F_NEW, locals.length, locals, stack.length, stack));
    }
    private static void branch(InsnList list, int opcode, LabelNode dest) {
        list.add(new JumpInsnNode(opcode, dest));
    }
    private static void handler(MethodNode m, LabelNode start, LabelNode end, LabelNode catchAt) {
        m.tryCatchBlocks.add(new TryCatchBlockNode(start, end, catchAt, THROWABLE));
    }
    /** Throw fatal conditions unchanged. Caller emits the nonfatal continuation frame. */
    private static void fatalBranch(InsnList list, int errorLocal, Object[] locals, LabelNode nonfatal) {
        LabelNode fatal = new LabelNode();
        list.add(load(errorLocal));
        list.add(new TypeInsnNode(INSTANCEOF, "java/lang/VirtualMachineError"));
        branch(list, IFNE, fatal);
        list.add(load(errorLocal));
        list.add(new TypeInsnNode(INSTANCEOF, "java/lang/ThreadDeath"));
        branch(list, IFEQ, nonfatal);
        list.add(fatal);
        frame(list, locals);
        list.add(load(errorLocal));
        list.add(insn(ATHROW));
    }
    /** The original bytecode entry now has one explicit initial frame at the new join. */
    private static void removeRedundantEntryFrame(MethodNode m) {
        AbstractInsnNode i = m.instructions.getFirst();
        while (i != null && i.getOpcode() < 0) {
            AbstractInsnNode next = i.getNext();
            if (i instanceof FrameNode) m.instructions.remove(i);
            i = next;
        }
    }

    private static void patchTick(MethodNode m) {
        removeRedundantEntryFrame(m);
        InsnList p = new InsnList();
        LabelNode entry = new LabelNode(), pre = new LabelNode(), preEnd = new LabelNode();
        LabelNode preCatch = new LabelNode(), preDenied = new LabelNode();
        LabelNode staged = new LabelNode(), stagedEnd = new LabelNode(), stagedCatch = new LabelNode();
        LabelNode finish = new LabelNode(), finishEnd = new LabelNode(), finishCatch = new LabelNode();
        LabelNode finishDenied = new LabelNode();

        p.add(pre);
        // Client/foreign side follows exact stock tick. Scope/ticket checks live in the hook.
        p.add(load(0));
        ownCall(p, INVOKEVIRTUAL, "m_9236_", "()L" + LEVEL + ";");
        p.add(new TypeInsnNode(INSTANCEOF, SERVER_LEVEL));
        branch(p, IFEQ, entry);
        p.add(load(0));
        p.add(load(0)); ownField(p, GETFIELD, "mIsJisatsu", "Z");
        ownField(p, GETSTATIC, "gAliveServerPigs", "Ljava/util/Set;");
        p.add(load(0)); ownField(p, GETFIELD, "mLevelCallbackBackup", CALLBACK_DESC);
        ownCall(p, INVOKESTATIC, "isOshimai", "()Z");
        call(p, "claimAndPrepare", "(Ljava/lang/Object;ZLjava/util/Set;Ljava/lang/Object;Z)Z");
        branch(p, IFEQ, entry);
        p.add(preEnd);

        // Claim committed. Never fall through to stock tick if its matching removal failed.
        p.add(staged);
        p.add(load(0)); p.add(insn(ICONST_1)); ownField(p, PUTFIELD, "mIsJisatsu", "Z");
        p.add(load(0)); call(p, "ready", "(Ljava/lang/Object;)V");
        p.add(load(0));
        p.add(new FieldInsnNode(GETSTATIC, REASON, "DISCARDED", REASON_DESC));
        ownCall(p, INVOKEVIRTUAL, "m_142467_", REMOVE_DESC);
        p.add(stagedEnd);
        p.add(insn(ACONST_NULL)); p.add(store(1));
        branch(p, GOTO, finish);

        p.add(stagedCatch); frame(p, TICK_LOCALS, THROWABLE);
        p.add(store(1));
        fatalBranch(p, 1, TICK_ERROR_LOCALS, finish);
        p.add(finish); frame(p, TICK_ERROR_LOCALS);
        p.add(load(0)); p.add(load(1));
        call(p, "finish", "(Ljava/lang/Object;Ljava/lang/Throwable;)V");
        p.add(finishEnd); p.add(insn(RETURN));

        p.add(finishCatch); frame(p, TICK_ERROR_LOCALS, THROWABLE);
        p.add(store(1));
        fatalBranch(p, 1, TICK_ERROR_LOCALS, finishDenied);
        p.add(finishDenied); frame(p, TICK_ERROR_LOCALS); p.add(insn(RETURN));

        // Linkage/nonfatal preflight errors before a successful claim leave stock tick intact.
        // The hook's transactional false/throw contract guarantees no lingering membership change.
        p.add(preCatch); frame(p, TICK_LOCALS, THROWABLE);
        p.add(store(1));
        fatalBranch(p, 1, TICK_ERROR_LOCALS, preDenied);
        p.add(preDenied); frame(p, TICK_ERROR_LOCALS); branch(p, GOTO, entry);

        p.add(entry); frame(p, TICK_LOCALS);
        m.instructions.insert(p);
        m.maxLocals = Math.max(m.maxLocals, 2);
        handler(m, pre, preEnd, preCatch);
        handler(m, staged, stagedEnd, stagedCatch);
        handler(m, finish, finishEnd, finishCatch);
    }

    /**
     * Exact private pure recovery: original setHealth(10), revive(), reset
     * deathTime, return. Only a live matching scoped recovery ticket may
     * short-circuit this void method; every refusal/linkage error follows its
     * untouched original body. No mutation of callers, global flags, schema.
     */
    private static void patchRevive(MethodNode m) {
        removeRedundantEntryFrame(m);
        InsnList p = new InsnList();
        LabelNode entry = new LabelNode(), pre = new LabelNode(), preEnd = new LabelNode();
        LabelNode preCatch = new LabelNode(), preDenied = new LabelNode();
        p.add(pre);
        p.add(load(0));
        call(p, "suppressRecovery", "(Ljava/lang/Object;)Z");
        branch(p, IFEQ, entry);
        p.add(preEnd);
        p.add(insn(RETURN));

        p.add(preCatch); frame(p, TICK_LOCALS, THROWABLE);
        p.add(store(1));
        fatalBranch(p, 1, TICK_ERROR_LOCALS, preDenied);
        p.add(preDenied); frame(p, TICK_ERROR_LOCALS); branch(p, GOTO, entry);
        p.add(entry); frame(p, TICK_LOCALS);
        m.instructions.insert(p);
        m.maxLocals = Math.max(m.maxLocals, 2);
        handler(m, pre, preEnd, preCatch);
    }

    private static void patchRemove(MethodNode m) {
        removeRedundantEntryFrame(m);
        // Existing normal returns (including early denial) all verify through a single epilogue.
        LabelNode verify = new LabelNode();
        List<AbstractInsnNode> returns = new ArrayList<>();
        for (AbstractInsnNode i : m.instructions) if (i.getOpcode() == RETURN) returns.add(i);
        if (returns.isEmpty()) throw new IllegalArgumentException("no stock return");
        for (AbstractInsnNode r : returns) m.instructions.set(r, new JumpInsnNode(GOTO, verify));

        InsnList p = new InsnList();
        LabelNode entry = new LabelNode(), pre = new LabelNode(), preEnd = new LabelNode();
        LabelNode preCatch = new LabelNode(), preDenied = new LabelNode();
        p.add(pre);
        p.add(load(0));
        ownCall(p, INVOKEVIRTUAL, "m_9236_", "()L" + LEVEL + ";");
        p.add(new TypeInsnNode(INSTANCEOF, CLIENT_LEVEL));
        branch(p, IFEQ, entry);
        p.add(load(0)); p.add(load(1));
        call(p, "claimClient", "(Ljava/lang/Object;Ljava/lang/Object;)Z");
        branch(p, IFEQ, entry);
        p.add(load(0)); p.add(insn(ICONST_1)); ownField(p, PUTFIELD, "mIsJisatsu", "Z");
        p.add(preEnd); branch(p, GOTO, entry);
        p.add(preCatch); frame(p, REMOVE_LOCALS, THROWABLE);
        p.add(store(2));
        fatalBranch(p, 2, REMOVE_ERROR_LOCALS, preDenied);
        p.add(preDenied); frame(p, REMOVE_ERROR_LOCALS); branch(p, GOTO, entry);
        p.add(entry); frame(p, REMOVE_LOCALS);
        m.instructions.insert(p);

        InsnList tail = new InsnList();
        LabelNode verifyEnd = new LabelNode(), verifyCatch = new LabelNode(), verifyDenied = new LabelNode();
        tail.add(verify); frame(tail, REMOVE_LOCALS);
        tail.add(load(0)); call(tail, "verifyClient", "(Ljava/lang/Object;)V");
        tail.add(verifyEnd); tail.add(insn(RETURN));
        tail.add(verifyCatch); frame(tail, REMOVE_LOCALS, THROWABLE);
        tail.add(store(2));
        fatalBranch(tail, 2, REMOVE_ERROR_LOCALS, verifyDenied);
        tail.add(verifyDenied); frame(tail, REMOVE_ERROR_LOCALS); tail.add(insn(RETURN));
        m.instructions.add(tail);
        m.maxLocals = Math.max(m.maxLocals, 3);
        handler(m, pre, preEnd, preCatch);
        handler(m, verify, verifyEnd, verifyCatch);
    }
}
