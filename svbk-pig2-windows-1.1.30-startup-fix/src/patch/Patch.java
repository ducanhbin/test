package patch;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Exact-input, reproducible patch. Never reconstructs the original rendering code. */
public final class Patch implements Opcodes {
    static final String VIEW = "com/guardianvillager/client/ProjectionView";
    static final String DRAW = "com/guardianvillager/client/ProjectionDraw";
    static final String CONTROL = "com/guardianvillager/ProjectionControl";
    static final String CONTINUITY = "com/guardianvillager/client/ProjectionContinuity";
    static final String RESILIENCE = "com/guardianvillager/client/ProjectionResilience";
    static final String COMMAND_MIXIN = "com/guardianvillager/mixin/PlayerCommandGateMixin";
    static final String BRIDGE = "com/guardianvillager/client/ExternalBridge";
    static final String HOSTILE = "com/guardianvillager/combat/HostileTargets";
    static final String PURGE = "com/guardianvillager/combat/ContactPurge";
    static final String FALLBACK = "com/guardianvillager/combat/GenericRemovalFallback";
    static final String EVICTOR = "com/guardianvillager/combat/VanillaStorageEvictor";
    static final String DIAG = "com/guardianvillager/combat/TargetDiagnostics";
    static final String AI = "com/guardianvillager/ProjectionAI";
    static final String GATE = "com/guardianvillager/client/SwapFrameGate";
    static final String CLOCK = "com/guardianvillager/ProjectionClock";
    static final String MIXIN = "com/guardianvillager/mixin/ProjectionSwapMixin";
    static final String SYSTEM = "com/mojang/blaze3d/systems/RenderSystem";
    static final String GLFW = "org/lwjgl/glfw/GLFW";
    static final String CI = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    static final String INPUT_SHA256 = "0ba5fe19f2629bf4baf0fe8eb91337ed210238875b5a4b9c4cbf3a937df1b485";

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Patch <original.jar> <compiled classes> <output.jar>");
        byte[] original = Files.readAllBytes(Path.of(args[0]));
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
        if (!hash.equals(INPUT_SHA256)) throw new IllegalArgumentException("Wrong input SHA-256: " + hash);
        Map<String,byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(original))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                entries.put(e.getName(), zip.readAllBytes());
            }
        }
        entries.put(VIEW + ".class", patchView(entries.get(VIEW + ".class")));
        entries.put(HOSTILE + ".class", patchHostile(entries.get(HOSTILE + ".class")));
        entries.put(PURGE + ".class", patchPurge(entries.get(PURGE + ".class")));
        entries.put("com/guardianvillager/combat/InstanceGuard.class", patchLegacyGuard(entries.get("com/guardianvillager/combat/InstanceGuard.class")));
        entries.put(FALLBACK + ".class", Files.readAllBytes(Path.of(args[1], FALLBACK + ".class")));
        for(String name:List.of("com/guardianvillager/combat/ScopedPig2End","com/guardianvillager/combat/ScopedPig2End$Ticket","com/guardianvillager/combat/ScopedPig2End$PostCheck"))entries.put(name+".class",Files.readAllBytes(Path.of(args[1],name+".class")));
        // Package only the new game-scoped automatic sword classes, including their own nested classes.
        for(String prefix:List.of("com/guardianvillager/combat/QaSwordScope","com/guardianvillager/combat/QaSwordGate","com/guardianvillager/combat/QaSwordTypeData","com/guardianvillager/combat/AutoSwordAttack","com/guardianvillager/combat/AutoSwordQueue","com/guardianvillager/combat/RecoveryLedger","com/guardianvillager/combat/ScopedPig2Callback","com/guardianvillager/combat/LatePig2Bridge","com/guardianvillager/combat/LatePig2Hook","com/guardianvillager/mixin/QaSwordSpawnMixin","com/guardianvillager/mixin/ScopedPig2ClientRemovalMixin")){
            int separator=prefix.lastIndexOf('/');String packagePath=prefix.substring(0,separator), baseName=prefix.substring(separator+1);
            boolean foundMain=false;
            try(java.nio.file.DirectoryStream<Path> stream=Files.newDirectoryStream(Path.of(args[1],packagePath),baseName+"*.class")){
                for(Path path:stream){String name=path.getFileName().toString();if(!name.equals(baseName+".class")&&!name.startsWith(baseName+"$"))continue;
                    entries.put(packagePath+"/"+name,Files.readAllBytes(path));if(name.equals(baseName+".class"))foundMain=true;
                }
            }
            require(foundMain,"Missing automatic sword class "+prefix);
        }
        entries.put(EVICTOR + ".class", Files.readAllBytes(Path.of(args[1], EVICTOR + ".class")));
        entries.put(EVICTOR + "$Removal.class", Files.readAllBytes(Path.of(args[1], EVICTOR + "$Removal.class")));
        entries.put(DIAG + ".class", Files.readAllBytes(Path.of(args[1], DIAG + ".class")));
        entries.put(AI + ".class", patchAI(entries.get(AI + ".class")));
        String headTexture="assets/guardianvillager/textures/entity/head.png";
        require(entries.containsKey(headTexture),"Missing original head texture");
        entries.put(headTexture,Files.readAllBytes(Path.of("native/assets/head-redhood.png")));
        entries.put(BRIDGE + ".class", Files.readAllBytes(Path.of(args[1], BRIDGE + ".class")));
        entries.put(BRIDGE + "$Anchor.class", Files.readAllBytes(Path.of(args[1], BRIDGE + "$Anchor.class")));
        String bootstrap="com/guardianvillager/bootstrap/StandaloneBootstrap";
        entries.put(bootstrap+".class",Files.readAllBytes(Path.of(args[1],bootstrap+".class")));
        String constructorBootstrap="com/guardianvillager/bootstrap/ConstructorBootstrap";
        entries.put(constructorBootstrap+".class",Files.readAllBytes(Path.of(args[1],constructorBootstrap+".class")));
        String hybrion="com/guardianvillager/hybrion/HybrionBundle";
        entries.put(hybrion+".class",Files.readAllBytes(Path.of(args[1],hybrion+".class")));
        entries.put("native/overlay/svbk.hybrion",Files.readAllBytes(Path.of("native/assets/svbk.hybrion")));
        for(String asset:List.of("SVBK-Overlay-Windows-x64.exe","svbk-assets.bin","attack_dance.wav")) {
            Path source=Path.of("native",asset.equals("SVBK-Overlay-Windows-x64.exe") ? "prebuilt/"+asset : "assets/"+asset);
            require(Files.isRegularFile(source),"Missing embedded overlay resource "+source);
            entries.put("native/overlay/"+asset,Files.readAllBytes(source));
        }
        String window = "com/guardianvillager/mixin/ProjectionWindowMixin.class";
        ClassNode w = read(entries.get(window));
        int changed = 0;
        for (MethodNode m : w.methods) for (AbstractInsnNode i : m.instructions) {
            if (i instanceof MethodInsnNode call && call.owner.equals(VIEW) && call.name.equals("present") && call.desc.equals("()Z")) {
                call.name = "directFrame"; changed++;
            }
        }
        require(changed == 1, "Expected exactly one Window HEAD present call");
        entries.put(window, write(w));
        String lifecycle = "com/guardianvillager/client/ProjectionClientLifecycle.class";
        ClassNode life = read(entries.get(lifecycle));
        MethodNode leave = new MethodNode(ACC_PUBLIC | ACC_STATIC, "svbkLeaving", "(Lnet/minecraftforge/client/event/ClientPlayerNetworkEvent$LoggingOut;)V", null, null);
        leave.visitAnnotation("Lnet/minecraftforge/eventbus/api/SubscribeEvent;", true).visitEnd();
        leave.visitCode();
        leave.visitMethodInsn(INVOKESTATIC, CONTINUITY, "leaveWorld", "()V", false);
        leave.visitInsn(RETURN); leave.visitMaxs(1,1); leave.visitEnd();
        life.methods.add(leave);
        for (MethodNode method : life.methods) for (AbstractInsnNode n : method.instructions) {
            if (n instanceof MethodInsnNode call && call.owner.equals("com/guardianvillager/ProjectionNet") && call.name.equals("beginSession")) {call.owner=CONTINUITY;call.name="keepSession";}
        }
        entries.put(lifecycle, write(life));
        String modEntry="com/guardianvillager/GuardianVillagerMod.class";
        ClassNode mod=read(entries.get(modEntry));int constructorHooks=0;
        for(MethodNode method:mod.methods) if(method.name.equals("<init>")&&method.desc.equals("()V")){
            for(AbstractInsnNode n:method.instructions.toArray()) if(n.getOpcode()==RETURN){
                InsnList hook=new InsnList();
                hook.add(new FieldInsnNode(GETSTATIC,"java/lang/System","err","Ljava/io/PrintStream;"));hook.add(new LdcInsnNode("[SVBK DIAG] Forge constructor reached companion hook"));hook.add(new MethodInsnNode(INVOKEVIRTUAL,"java/io/PrintStream","println","(Ljava/lang/String;)V",false));hook.add(new FieldInsnNode(GETSTATIC,"net/minecraftforge/fml/loading/FMLPaths","GAMEDIR","Lnet/minecraftforge/fml/loading/FMLPaths;"));hook.add(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraftforge/fml/loading/FMLPaths","get","()Ljava/nio/file/Path;",false));hook.add(new MethodInsnNode(INVOKESTATIC,"com/guardianvillager/combat/QaSwordGate","register","(Ljava/nio/file/Path;)V",false));
                hook.add(new TypeInsnNode(NEW,constructorBootstrap));hook.add(new InsnNode(DUP));
                hook.add(new FieldInsnNode(GETSTATIC,"net/minecraftforge/fml/loading/FMLPaths","GAMEDIR","Lnet/minecraftforge/fml/loading/FMLPaths;"));
                hook.add(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraftforge/fml/loading/FMLPaths","get","()Ljava/nio/file/Path;",false));
                hook.add(new MethodInsnNode(INVOKESPECIAL,constructorBootstrap,"<init>","(Ljava/nio/file/Path;)V",false));
                method.instructions.insertBefore(n,hook);constructorHooks++;
            }
        }
        require(constructorHooks==1,"Expected one mod constructor return");
        int startupGuardCalls=0;
        for(MethodNode method:mod.methods) if(method.name.equals("started")
                && method.desc.equals("(Lnet/minecraftforge/event/server/ServerStartedEvent;)Z")) {
            List<AbstractInsnNode> opcodes=Arrays.stream(method.instructions.toArray())
                .filter(n -> n.getOpcode()>=0).toList();
            require(opcodes.size()==3
                && opcodes.get(0) instanceof MethodInsnNode call
                && call.getOpcode()==INVOKESTATIC
                && call.owner.equals("com/guardianvillager/combat/InstanceGuard")
                && call.name.equals("start") && call.desc.equals("()V")
                && opcodes.get(1).getOpcode()==ICONST_1
                && opcodes.get(2).getOpcode()==IRETURN,
                "Unexpected legacy startup guard call");
            method.instructions.remove(opcodes.get(0));
            startupGuardCalls++;
        }
        require(startupGuardCalls==1,"Expected one legacy startup guard call");
        entries.put(modEntry,write(mod));
        String worldMixin = "com/guardianvillager/mixin/ProjectionFrameMixin.class";
        ClassNode frameMixin = read(entries.get(worldMixin));
        int redirects=0;
        for(MethodNode method:frameMixin.methods) for(AbstractInsnNode n:method.instructions) {
            if(n instanceof MethodInsnNode call && call.owner.equals("com/guardianvillager/ProjectionNet") && call.name.equals("beginSession")) {call.owner=CONTINUITY;call.name="keepSession";redirects++;}
        }
        require(redirects==1,"Expected one world transition reset");
        entries.put(worldMixin,write(frameMixin));
        String network="com/guardianvillager/ProjectionNet.class";
        ClassNode net=read(entries.get(network)); int networkChanges=0;
        for(MethodNode method:net.methods) if(method.name.equals("apply"))for(AbstractInsnNode n:method.instructions) {
            if(n instanceof MethodInsnNode call && call.owner.equals("com/guardianvillager/MotionData") && call.name.equals("read")) {
                method.instructions.insert(n,new MethodInsnNode(INVOKESTATIC,CONTINUITY,"select","(Lcom/guardianvillager/ProjectionMotion;)Lcom/guardianvillager/ProjectionMotion;",false));networkChanges++;
            }
        }
        require(networkChanges==1,"Expected one packet motion decode"); entries.put(network,write(net));
        entries.put(MIXIN + ".class", makeMixin());
        entries.put(COMMAND_MIXIN + ".class", makeCommandMixin());
        entries.put(GATE + ".class", Files.readAllBytes(Path.of(args[1], GATE + ".class")));
        entries.put(RESILIENCE + ".class", Files.readAllBytes(Path.of(args[1], RESILIENCE + ".class")));
        entries.put(CONTINUITY + ".class", Files.readAllBytes(Path.of(args[1], CONTINUITY + ".class")));
        entries.put(DRAW + ".class", Files.readAllBytes(Path.of(args[1], DRAW + ".class")));
        entries.put(CONTROL + ".class", Files.readAllBytes(Path.of(args[1], CONTROL + ".class")));
        String glName="com/guardianvillager/client/ProjectionGL.class";
        ClassNode gl=read(entries.get(glName));int drawChanges=0;
        for(MethodNode method:gl.methods)for(AbstractInsnNode n:method.instructions)if(n instanceof MethodInsnNode call && call.name.equals("glDrawArrays") && call.desc.equals("(III)V")) {call.owner=DRAW;call.name="draw";drawChanges++;}
        require(drawChanges==1,"Expected one mesh draw call");entries.put(glName,write(gl));
        String recallItem="com/guardianvillager/GuardianVillagerMod$2.class";
        ClassNode recall=read(entries.get(recallItem));int recallChanges=0;
        for(MethodNode method:recall.methods)if(method.name.equals("m_7203_")) {method.instructions.insert(new MethodInsnNode(INVOKESTATIC,CONTROL,"requestRecall","()V",false));recallChanges++;}
        require(recallChanges==1,"Expected one recall item use method");entries.put(recallItem,write(recall));
        String config = new String(entries.get("guardianvillager.mixins.json"), StandardCharsets.UTF_8);
        require(config.contains("\"ProjectionWindowMixin\""), "Missing expected client mixin list");
        config = config.replace("\"ProjectionWindowMixin\"", "\"ProjectionWindowMixin\", \"ProjectionSwapMixin\", \"ScopedPig2ClientRemovalMixin\"");
        require(config.contains("\"ProjectionServerMixin\""),"Missing common mixin list");
        config=config.replace("\"ProjectionServerMixin\"","\"ProjectionServerMixin\", \"PlayerCommandGateMixin\", \"QaSwordSpawnMixin\"");
        entries.put("guardianvillager.mixins.json", config.getBytes(StandardCharsets.UTF_8));
        String toml = new String(entries.get("META-INF/mods.toml"), StandardCharsets.UTF_8);
        require(toml.contains("version=\"1.0.4\""), "Wrong mods.toml version");
        entries.put("META-INF/mods.toml", toml.replace("version=\"1.0.4\"", "version=\"1.1.30-pig2-qa-windows\"").getBytes(StandardCharsets.UTF_8));
        String manifest = new String(entries.get("META-INF/MANIFEST.MF"), StandardCharsets.UTF_8);
        require(!manifest.contains("Main-Class:"),"Unexpected original Main-Class");
        entries.put("META-INF/MANIFEST.MF", manifest.replace("Implementation-Version: 1.0.4", "Implementation-Version: 1.1.30-pig2-qa-windows")
            .replace("Manifest-Version: 1.0", "Manifest-Version: 1.0\r\nMain-Class: com.guardianvillager.bootstrap.StandaloneBootstrap")
            .getBytes(StandardCharsets.UTF_8));
        for(String name:List.of("com/guardianvillager/PackRules"))entries.put(name+".class",Files.readAllBytes(Path.of(args[1],name+".class")));
        entries.put("com/guardianvillager/RestrictionEvents.class",makeRulesSubscriber(false));
        entries.put("com/guardianvillager/RestrictionCreativeEvents.class",makeRulesSubscriber(true));
        int methods = verify(entries);
        Path out = Path.of(args[2]);
        Files.createDirectories(out.toAbsolutePath().getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
            for (Map.Entry<String,byte[]> e : entries.entrySet()) {
                ZipEntry item = new ZipEntry(e.getKey()); item.setTime(0L);
                zip.putNextEntry(item); zip.write(e.getValue()); zip.closeEntry();
            }
        }
        System.out.println("PASS: exact input hash, " + entries.size() + " entries, " + methods + " methods checked by ASM BasicVerifier");
        System.out.println("WROTE " + out);
    }

    static byte[] patchView(byte[] bytes) {
        ClassNode original = read(bytes);
        require(original.version == V17, "Original ProjectionView is not Java 17 bytecode");
        for (String name : List.of("present", "directFrame", "beginFrame", "clearScene", "rebuildModel")) {
            require(original.methods.stream().anyMatch(m -> m.name.equals(name)), "Missing method " + name);
        }
        MethodNode begin = original.methods.stream().filter(mm -> mm.name.equals("beginFrame") && mm.desc.equals("()J")).findFirst().orElseThrow();
        InsnList startWorld=new InsnList();
        startWorld.add(new MethodInsnNode(INVOKESTATIC,BRIDGE,"pulse","()V",false));
        startWorld.add(new MethodInsnNode(INVOKESTATIC,"net/minecraft/client/Minecraft","m_91087_","()Lnet/minecraft/client/Minecraft;",false));
        startWorld.add(new FieldInsnNode(GETFIELD,"net/minecraft/client/Minecraft","f_91073_","Lnet/minecraft/client/multiplayer/ClientLevel;"));
        startWorld.add(new TypeInsnNode(INSTANCEOF,"net/minecraft/client/multiplayer/ClientLevel"));
        startWorld.add(new MethodInsnNode(INVOKESTATIC,BRIDGE,"worldEntered","(Z)V",false));
        begin.instructions.insert(startWorld);
        MethodNode draw = original.methods.stream().filter(mm -> mm.name.equals("draw") && mm.desc.equals("(Z)Z")).findFirst().orElseThrow();
        int dimensions=0, worldBranches=0, screenCoords=0, viewChecks=0;
        boolean fallback=false;
        for(AbstractInsnNode n:draw.instructions.toArray()) {
            if(n instanceof MethodInsnNode call && call.owner.equals("java/lang/String") && call.name.equals("equals")) {
                draw.instructions.insert(n,new MethodInsnNode(INVOKESTATIC,CONTINUITY,"allowDimension","(Z)Z",false));dimensions++;
            }
            if(n instanceof FieldInsnNode field && field.getOpcode()==GETFIELD && field.owner.equals("net/minecraft/client/Minecraft") && field.name.equals("f_91073_")) {
                AbstractInsnNode next=n.getNext();
                if(next instanceof JumpInsnNode jump && jump.getOpcode()==IFNULL && dimensions>0 && worldBranches==0) {
                    draw.instructions.insert(n,new MethodInsnNode(INVOKESTATIC,CONTINUITY,"useWorldView","(Ljava/lang/Object;)Z",false));
                    jump.setOpcode(IFEQ);worldBranches++;
                }
            }
            if(n instanceof FieldInsnNode field && field.getOpcode()==GETSTATIC && field.owner.equals(VIEW) && field.name.equals("worldView") && worldBranches>0 && viewChecks==0) {
                draw.instructions.insert(n,new TypeInsnNode(CHECKCAST,"org/joml/Matrix4f"));
                draw.instructions.insert(n,new MethodInsnNode(INVOKESTATIC,CONTINUITY,"viewMatrix","(Ljava/lang/Object;)Ljava/lang/Object;",false));viewChecks++;
            }
            if(n instanceof MethodInsnNode call && call.owner.equals("org/joml/Matrix4f") && call.name.equals("lookAt"))fallback=true;
            if(fallback && n instanceof MethodInsnNode call && call.owner.equals("com/guardianvillager/ProjectionMotion$Frame") && List.of("x","y","z").contains(call.name)) {
                InsnList zero=new InsnList();zero.add(new InsnNode(POP));zero.add(new InsnNode(DCONST_0));
                draw.instructions.insertBefore(n,zero);draw.instructions.remove(n);screenCoords++;
            }
        }
        require(dimensions==1 && worldBranches==1 && viewChecks==1 && screenCoords==3,"Unexpected draw shape for menu/world fallback");
        int anchorCalls=0;
        for(AbstractInsnNode n:draw.instructions.toArray()) if(n instanceof MethodInsnNode call && call.owner.equals("com/guardianvillager/client/ProjectionGL") && call.name.equals("title")) {
            InsnList hook=new InsnList();hook.add(new VarInsnNode(ALOAD,6));hook.add(new VarInsnNode(ALOAD,7));
            hook.add(new VarInsnNode(ILOAD,2));hook.add(new VarInsnNode(ILOAD,3));
            hook.add(new MethodInsnNode(INVOKESTATIC,BRIDGE,"capture","(Ljava/lang/Object;Ljava/lang/Object;II)V",false));
            AbstractInsnNode start=n.getPrevious().getPrevious().getPrevious();
            require(start instanceof FieldInsnNode f && f.owner.equals(VIEW) && f.name.equals("GPU"),"Title operand shape changed");
            draw.instructions.insertBefore(start,hook);anchorCalls++;
            call.setOpcode(INVOKESTATIC);call.owner=VIEW;call.name="titleUnlessExternal";
            call.desc="(Lcom/guardianvillager/client/ProjectionGL;Lorg/joml/Matrix4f;Lorg/joml/Vector3f;)V";
        }
        require(anchorCalls==1,"Expected one world anchor capture");

        // Compute stack maps only for additions: keep every original method's stack maps.
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(V17, ACC_PUBLIC | ACC_FINAL, VIEW, null, "java/lang/Object", null);
        MethodVisitor title=cw.visitMethod(ACC_PRIVATE|ACC_STATIC,"titleUnlessExternal","(Lcom/guardianvillager/client/ProjectionGL;Lorg/joml/Matrix4f;Lorg/joml/Vector3f;)V",null,null);
        title.visitCode();Label skipTitle=new Label();title.visitMethodInsn(INVOKESTATIC,BRIDGE,"externalReady","()Z",false);
        title.visitJumpInsn(IFNE,skipTitle);title.visitVarInsn(ALOAD,0);title.visitVarInsn(ALOAD,1);title.visitVarInsn(ALOAD,2);
        title.visitMethodInsn(INVOKEVIRTUAL,"com/guardianvillager/client/ProjectionGL","title","(Lorg/joml/Matrix4f;Lorg/joml/Vector3f;)V",false);
        title.visitLabel(skipTitle);title.visitInsn(RETURN);title.visitMaxs(0,0);title.visitEnd();
        MethodVisitor m = cw.visitMethod(ACC_PUBLIC | ACC_STATIC, "swapFrame", "()Z", null, null);
        m.visitCode();
        m.visitMethodInsn(INVOKESTATIC,BRIDGE,"pulse","()V",false);
        Label onThread = new Label();
        m.visitMethodInsn(INVOKESTATIC, SYSTEM, "isOnRenderThread", "()Z", false);
        m.visitJumpInsn(IFNE, onThread); m.visitInsn(ICONST_0); m.visitInsn(IRETURN);
        m.visitLabel(onThread);
        m.visitFieldInsn(GETSTATIC, VIEW, "nowFrame", "J");
        m.visitMethodInsn(INVOKESTATIC, GATE, "advance", "(J)J", false);
        m.visitFieldInsn(PUTSTATIC, VIEW, "nowFrame", "J");
        Label alreadyLogged = new Label();
        m.visitMethodInsn(INVOKESTATIC, GATE, "swaps", "()J", false);
        m.visitInsn(LCONST_1); m.visitInsn(LCMP); m.visitJumpInsn(IFNE, alreadyLogged);
        m.visitFieldInsn(GETSTATIC, VIEW, "LOG", "Lorg/slf4j/Logger;");
        m.visitLdcInsn("[SVBK RenderGuard] final-swap hook active (Minecraft 1.20.1)");
        m.visitMethodInsn(INVOKEINTERFACE, "org/slf4j/Logger", "info", "(Ljava/lang/String;)V", true);
        m.visitLabel(alreadyLogged);
        Label start = new Label(), end = new Label(), failure = new Label();
        m.visitTryCatchBlock(start,end,failure,"java/lang/RuntimeException");
        m.visitLabel(start);
        m.visitMethodInsn(INVOKESTATIC, RESILIENCE, "reconcile", "()V", false);
        m.visitMethodInsn(INVOKESTATIC, VIEW, "present", "()Z", false);
        m.visitLabel(end); m.visitInsn(IRETURN);
        m.visitLabel(failure); m.visitMethodInsn(INVOKESTATIC, VIEW, "failed", "(Ljava/lang/RuntimeException;)V", false);
        m.visitInsn(ICONST_0); m.visitInsn(IRETURN); m.visitMaxs(0,0); m.visitEnd();

        m = cw.visitMethod(ACC_PUBLIC | ACC_STATIC, "endSession", "()Z", null, null);
        m.visitCode();
        m.visitMethodInsn(INVOKESTATIC, CLOCK, "close", "()Z", false); m.visitInsn(POP);
        m.visitMethodInsn(INVOKESTATIC, VIEW, "clearScene", "()Z", false); m.visitInsn(POP);
        m.visitMethodInsn(INVOKESTATIC, GATE, "reset", "()V", false);
        m.visitMethodInsn(INVOKESTATIC, RESILIENCE, "reset", "()V", false);
        m.visitLdcInsn(-1L); m.visitFieldInsn(PUTSTATIC, VIEW, "lastDrawn", "J");
        m.visitLdcInsn(-1L); m.visitFieldInsn(PUTSTATIC, VIEW, "lastPresent", "J");
        Label skipGL = new Label();
        m.visitMethodInsn(INVOKESTATIC, SYSTEM, "isOnRenderThread", "()Z", false);
        m.visitJumpInsn(IFEQ, skipGL);
        m.visitFieldInsn(GETSTATIC, VIEW, "GPU", "Lcom/guardianvillager/client/ProjectionGL;");
        m.visitMethodInsn(INVOKEVIRTUAL, "com/guardianvillager/client/ProjectionGL", "close", "()V", false);
        m.visitLabel(skipGL);
        m.visitMethodInsn(INVOKESTATIC, VIEW, "rebuildModel", "()Z", false);
        m.visitInsn(IRETURN); m.visitMaxs(0,0); m.visitEnd(); cw.visitEnd();
        ClassNode additions = read(cw.toByteArray());
        original.methods.addAll(additions.methods);
        return write(original);
    }

    /** Extend the existing combat target policy to other mods' living entities. */
    static byte[] patchHostile(byte[] bytes) {
        ClassNode c=read(bytes);
        String desc="(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/world/entity/MobCategory;Ljava/lang/Class;)Z";
        MethodNode original=c.methods.stream().filter(m->m.name.equals("monster")&&m.desc.equals(desc)).findFirst().orElseThrow();
        ClassWriter generated=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);
        generated.visit(V17,c.access,HOSTILE,null,"java/lang/Object",null);
        MethodVisitor m=generated.visitMethod(original.access,"monster",desc,null,null);
        Label reject=new Label(),allow=new Label();
        m.visitCode();
        m.visitVarInsn(ALOAD,0);m.visitJumpInsn(IFNULL,reject);
        m.visitLdcInsn("guardianvillager");m.visitVarInsn(ALOAD,0);
        m.visitMethodInsn(INVOKEVIRTUAL,"net/minecraft/resources/ResourceLocation","m_135827_","()Ljava/lang/String;",false);
        m.visitMethodInsn(INVOKEVIRTUAL,"java/lang/String","equals","(Ljava/lang/Object;)Z",false);
        m.visitJumpInsn(IFNE,reject);
        m.visitLdcInsn(Type.getObjectType("net/minecraft/world/entity/LivingEntity"));m.visitVarInsn(ALOAD,2);
        m.visitMethodInsn(INVOKEVIRTUAL,"java/lang/Class","isAssignableFrom","(Ljava/lang/Class;)Z",false);
        m.visitJumpInsn(IFEQ,reject);
        m.visitLdcInsn(Type.getObjectType("net/minecraft/world/entity/player/Player"));m.visitVarInsn(ALOAD,2);
        m.visitMethodInsn(INVOKEVIRTUAL,"java/lang/Class","isAssignableFrom","(Ljava/lang/Class;)Z",false);
        m.visitJumpInsn(IFNE,reject);
        m.visitLdcInsn(Type.getObjectType("net/minecraft/world/entity/monster/Enemy"));m.visitVarInsn(ALOAD,2);
        m.visitMethodInsn(INVOKEVIRTUAL,"java/lang/Class","isAssignableFrom","(Ljava/lang/Class;)Z",false);
        m.visitJumpInsn(IFNE,allow);
        m.visitVarInsn(ALOAD,1);
        m.visitFieldInsn(GETSTATIC,"net/minecraft/world/entity/MobCategory","MONSTER","Lnet/minecraft/world/entity/MobCategory;");
        m.visitJumpInsn(IF_ACMPEQ,allow);
        m.visitLdcInsn("minecraft");m.visitVarInsn(ALOAD,0);
        m.visitMethodInsn(INVOKEVIRTUAL,"net/minecraft/resources/ResourceLocation","m_135827_","()Ljava/lang/String;",false);
        m.visitMethodInsn(INVOKEVIRTUAL,"java/lang/String","equals","(Ljava/lang/Object;)Z",false);
        m.visitJumpInsn(IFNE,reject);
        m.visitLabel(allow);m.visitInsn(ICONST_1);m.visitInsn(IRETURN);
        m.visitLabel(reject);m.visitInsn(ICONST_0);m.visitInsn(IRETURN);
        m.visitMaxs(0,0);m.visitEnd();
        generated.visitEnd();
        c.methods.remove(original);
        c.methods.add(read(generated.toByteArray()).methods.get(0));
        MethodNode allowed=c.methods.stream().filter(mm->mm.name.equals("allowed")&&mm.desc.equals("(Lnet/minecraft/world/entity/Entity;)Z")).findFirst().orElseThrow();
        allowed.name="allowedRaw";
        ClassWriter wrapper=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);
        wrapper.visit(V17,c.access,HOSTILE,null,"java/lang/Object",null);
        MethodVisitor trace=wrapper.visitMethod(allowed.access,"allowed","(Lnet/minecraft/world/entity/Entity;)Z",null,null);
        trace.visitCode();trace.visitVarInsn(ALOAD,0);trace.visitMethodInsn(INVOKESTATIC,HOSTILE,"allowedRaw","(Lnet/minecraft/world/entity/Entity;)Z",false);trace.visitVarInsn(ISTORE,1);
        trace.visitVarInsn(ALOAD,0);trace.visitVarInsn(ILOAD,1);trace.visitMethodInsn(INVOKESTATIC,DIAG,"allowed","(Ljava/lang/Object;Z)V",false);
        trace.visitVarInsn(ILOAD,1);trace.visitInsn(IRETURN);trace.visitMaxs(0,0);trace.visitEnd();wrapper.visitEnd();
        c.methods.add(read(wrapper.toByteArray()).methods.get(0));
        return write(c);
    }

    /** Trace the live AI and retry generic removal when a selected target refuses damage. */
    static byte[] patchAI(byte[] bytes) {
        ClassNode c=read(bytes);int hooks=0;
        for(MethodNode method:c.methods) if(method.name.equals("step") && method.desc.equals("(Lnet/minecraft/server/level/ServerLevel;)Z")) {
            InsnList trace=new InsnList();trace.add(new VarInsnNode(ALOAD,0));
            trace.add(new MethodInsnNode(INVOKESTATIC,DIAG,"heartbeat","(Ljava/lang/Object;)V",false));
            method.instructions.insert(trace);hooks++;
        }
        require(hooks==1,"Expected one ProjectionAI.step hook");
        int refusedHooks=0;
        for(MethodNode method:c.methods) if(method.name.equals("update") && method.desc.equals("(Lnet/minecraft/server/level/ServerLevel;)Z")) {
            for(AbstractInsnNode n:method.instructions.toArray()) {
                if(n instanceof MethodInsnNode call && call.owner.equals("net/minecraft/world/entity/LivingEntity") && call.name.equals("m_6469_")) {
                    InsnList retry=new InsnList();
                    retry.add(new VarInsnNode(ALOAD,0));
                    retry.add(new FieldInsnNode(GETFIELD,AI,"target","Lnet/minecraft/world/entity/LivingEntity;"));
                    retry.add(new MethodInsnNode(INVOKESTATIC,DIAG,"afterDamage","(ZLjava/lang/Object;)Z",false));
                    method.instructions.insert(n,retry);
                    refusedHooks++;
                }
            }
        }
        require(refusedHooks==1,"Expected one ranged generic damage retry");
        return write(c);
    }

    /** Run the shared final removal path only after ordinary entity removal was attempted. */
    static byte[] patchPurge(byte[] bytes) {
        ClassNode c=read(bytes);
        int hooks=0, scopedContact=0;
        for(MethodNode method:c.methods) if(method.name.equals("attempt")) {
            for(AbstractInsnNode n:method.instructions.toArray()) {
                if(n instanceof MethodInsnNode call && call.owner.equals("com/guardianvillager/combat/CombatAccess") && call.name.equals("rawPosition")) {
                    // Existing target predicate and attempt counters already ran. Preserve target on stack if ordinary.
                    require(n.getPrevious() instanceof VarInsnNode previous && previous.getOpcode()==ALOAD && previous.var==2 && method.desc.equals("(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;J)Z"),"ContactPurge frame site changed");
                    LabelNode ordinary=new LabelNode();InsnList scoped=new InsnList();scoped.add(new InsnNode(DUP));
                    scoped.add(new MethodInsnNode(INVOKESTATIC,"com/guardianvillager/combat/ScopedPig2End","contact","(Ljava/lang/Object;)Z",false));
                    scoped.add(new JumpInsnNode(IFEQ,ordinary));scoped.add(new InsnNode(POP));
                    // Same 10-tick failure retry schedule as stock contact, without reporting removal prematurely.
                    scoped.add(new VarInsnNode(ALOAD,0));scoped.add(new FieldInsnNode(GETFIELD,PURGE,"nextTry","Ljava/util/Map;"));
                    scoped.add(new VarInsnNode(ALOAD,2));scoped.add(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraft/world/entity/Entity","m_20148_","()Ljava/util/UUID;",false));
                    scoped.add(new VarInsnNode(LLOAD,3));scoped.add(new LdcInsnNode(10L));scoped.add(new InsnNode(LADD));
                    scoped.add(new MethodInsnNode(INVOKESTATIC,"java/lang/Long","valueOf","(J)Ljava/lang/Long;",false));
                    scoped.add(new MethodInsnNode(INVOKEINTERFACE,"java/util/Map","put","(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",true));
                    scoped.add(new InsnNode(POP));scoped.add(new InsnNode(ICONST_0));scoped.add(new InsnNode(IRETURN));scoped.add(ordinary); // Before rawPosition: original locals unchanged, one Entity retained on the stack.
                    scoped.add(new FrameNode(F_SAME1,0,null,1,new Object[]{"net/minecraft/world/entity/Entity"}));
                    method.instructions.insertBefore(n,scoped);scopedContact++;
                }
                if(n instanceof MethodInsnNode call && call.owner.equals("net/minecraft/world/entity/Entity") && call.name.equals("m_146870_")) {
                    InsnList hook=new InsnList();
                    hook.add(new VarInsnNode(ALOAD,2));
                    hook.add(new MethodInsnNode(INVOKESTATIC,DIAG,"attack","(Ljava/lang/Object;)V",false));
                    hook.add(new VarInsnNode(ALOAD,2));
                    hook.add(new MethodInsnNode(INVOKESTATIC,FALLBACK,"remove","(Ljava/lang/Object;)V",false));
                    method.instructions.insert(n,hook);
                    hooks++;
                }
            }
        }
        require(hooks==1&&scopedContact==1,"Expected one generic removal fallback and one pre-position compatible contact hook");
        return write(c);
    }
    /** Disable only the original independent process supervisor, with verifier-clean bodies.
     * It is separate from the in-game combat and overlay. No replacement process is started. */
    static byte[] patchLegacyGuard(byte[] bytes) {
        ClassNode c=read(bytes);
        require(c.name.equals("com/guardianvillager/combat/InstanceGuard"),"Wrong legacy guard class");
        int replaced=0;
        for(MethodNode m:c.methods) {
            boolean noStart=m.name.equals("start")&&m.desc.equals("()V");
            boolean noAlive=m.name.equals("alive")&&m.desc.equals("()Z");
            boolean noShutdown=m.name.equals("lambda$start$0")&&m.desc.equals("()V");
            if(!noStart&&!noAlive&&!noShutdown)continue;
            require((m.access&ACC_STATIC)!=0 && (m.access&(ACC_ABSTRACT|ACC_NATIVE))==0,"Unexpected legacy guard contract");
            m.instructions.clear(); m.tryCatchBlocks.clear(); m.localVariables=null;
            m.visibleLocalVariableAnnotations=null; m.invisibleLocalVariableAnnotations=null; m.attrs=null;
            m.maxLocals=0; m.maxStack=0;
            if(noAlive){m.instructions.add(new InsnNode(ICONST_0));m.instructions.add(new InsnNode(IRETURN));}
            else m.instructions.add(new InsnNode(RETURN));
            replaced++;
        }
        require(replaced==3,"Legacy guard method set changed");
        return write(c);
    }
    static byte[] makeMixin() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(V17, ACC_PUBLIC | ACC_ABSTRACT, MIXIN, null, "java/lang/Object", null);
        AnnotationVisitor mixin = cw.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor targets = mixin.visitArray("value"); targets.visit(null,Type.getObjectType(SYSTEM)); targets.visitEnd();
        mixin.visit("remap", false); mixin.visit("priority", 500); mixin.visitEnd();
        MethodVisitor m = cw.visitMethod(ACC_PRIVATE | ACC_STATIC, "svbk$finalPresent", "(JL" + CI + ";)V", null, null);
        AnnotationVisitor inject = m.visitAnnotation("Lorg/spongepowered/asm/mixin/injection/Inject;", true);
        AnnotationVisitor methods = inject.visitArray("method"); methods.visit(null,"flipFrame(J)V"); methods.visitEnd();
        AnnotationVisitor ats = inject.visitArray("at");
        AnnotationVisitor at = ats.visitAnnotation(null,"Lorg/spongepowered/asm/mixin/injection/At;");
        at.visit("value","INVOKE"); at.visit("target","L" + GLFW + ";glfwSwapBuffers(J)V"); at.visit("remap",false); at.visitEnd(); ats.visitEnd();
        inject.visit("require",1); inject.visit("remap",false); inject.visitEnd();
        m.visitCode(); Label done = new Label();
        m.visitVarInsn(LLOAD,0); m.visitInsn(LCONST_0); m.visitInsn(LCMP); m.visitJumpInsn(IFEQ,done);
        m.visitMethodInsn(INVOKESTATIC,GLFW,"glfwGetCurrentContext","()J",false);
        m.visitVarInsn(LLOAD,0); m.visitInsn(LCMP); m.visitJumpInsn(IFNE,done);
        m.visitMethodInsn(INVOKESTATIC,VIEW,"swapFrame","()Z",false); m.visitInsn(POP);
        m.visitLabel(done); m.visitInsn(RETURN); m.visitMaxs(0,0); m.visitEnd(); cw.visitEnd();
        return cw.toByteArray();
    }

    static byte[] makeCommandMixin() {
        ClassWriter cw=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);
        String dispatcher="com/mojang/brigadier/CommandDispatcher",parse="com/mojang/brigadier/ParseResults";
        String cir="org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
        cw.visit(V17,ACC_PUBLIC|ACC_ABSTRACT,COMMAND_MIXIN,null,"java/lang/Object",null);
        AnnotationVisitor mixin=cw.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;",false);
        AnnotationVisitor targets=mixin.visitArray("value");targets.visit(null,Type.getObjectType(dispatcher));targets.visitEnd();mixin.visit("remap",false);mixin.visitEnd();
        MethodVisitor m=cw.visitMethod(ACC_PRIVATE,"svbk$blockPlayerExecute","(L"+parse+";L"+cir+";)V",null,null);
        AnnotationVisitor inject=m.visitAnnotation("Lorg/spongepowered/asm/mixin/injection/Inject;",true);
        AnnotationVisitor methods=inject.visitArray("method");methods.visit(null,"execute(L"+parse+")I");methods.visitEnd();
        AnnotationVisitor ats=inject.visitArray("at");AnnotationVisitor at=ats.visitAnnotation(null,"Lorg/spongepowered/asm/mixin/injection/At;");at.visit("value","HEAD");at.visitEnd();ats.visitEnd();
        inject.visit("cancellable",true);inject.visit("require",1);inject.visit("remap",false);inject.visitEnd();
        m.visitCode();Label done=new Label();m.visitVarInsn(ALOAD,1);
        m.visitMethodInsn(INVOKESTATIC,"com/guardianvillager/PackRules","shouldBlockParse","(Ljava/lang/Object;)Z",false);
        m.visitJumpInsn(IFEQ,done);m.visitVarInsn(ALOAD,2);m.visitInsn(ICONST_0);
        m.visitMethodInsn(INVOKESTATIC,"java/lang/Integer","valueOf","(I)Ljava/lang/Integer;",false);
        m.visitMethodInsn(INVOKEVIRTUAL,cir,"setReturnValue","(Ljava/lang/Object;)V",false);
        m.visitLabel(done);m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();cw.visitEnd();return cw.toByteArray();
    }

    static byte[] makeRulesSubscriber(boolean creative) {
        String name=creative?"com/guardianvillager/RestrictionCreativeEvents":"com/guardianvillager/RestrictionEvents";
        ClassWriter cw=new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(V17,ACC_PUBLIC|ACC_FINAL,name,null,"java/lang/Object",null);
        AnnotationVisitor a=cw.visitAnnotation("Lnet/minecraftforge/fml/common/Mod$EventBusSubscriber;",true);
        a.visit("modid","guardianvillager");
        if(creative) {
            a.visitEnum("bus","Lnet/minecraftforge/fml/common/Mod$EventBusSubscriber$Bus;","MOD");
            AnnotationVisitor value=a.visitArray("value");value.visitEnum(null,"Lnet/minecraftforge/api/distmarker/Dist;","CLIENT");value.visitEnd();
        }
        a.visitEnd();
        String[][] events=creative?new String[][]{{"creative","net/minecraftforge/event/BuildCreativeModeTabContentsEvent"}}:new String[][]{{"interact","net/minecraftforge/event/entity/player/PlayerInteractEvent"},{"attack","net/minecraftforge/event/entity/player/AttackEntityEvent"},{"command","net/minecraftforge/event/CommandEvent"}};
        for(String[] event:events) {
            MethodVisitor m=cw.visitMethod(ACC_PUBLIC|ACC_STATIC,event[0],"(L"+event[1]+";)V",null,null);
            AnnotationVisitor sub=m.visitAnnotation("Lnet/minecraftforge/eventbus/api/SubscribeEvent;",true);
            sub.visitEnum("priority","Lnet/minecraftforge/eventbus/api/EventPriority;",event[0].equals("command")?"LOWEST":"HIGHEST");sub.visitEnd();
            m.visitCode();m.visitVarInsn(ALOAD,0);m.visitMethodInsn(INVOKESTATIC,"com/guardianvillager/PackRules",event[0],"(Ljava/lang/Object;)V",false);m.visitInsn(RETURN);m.visitMaxs(1,1);m.visitEnd();
        }
        cw.visitEnd();return cw.toByteArray();
    }
    static ClassNode read(byte[] bytes) {
        require(bytes != null,"Missing class input"); ClassNode c = new ClassNode(); new ClassReader(bytes).accept(c,0); return c;
    }
    static byte[] write(ClassNode node) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(cw); return cw.toByteArray();
    }
    static int verify(Map<String,byte[]> entries) throws AnalyzerException {
        int count=0;
        for (Map.Entry<String,byte[]> e:entries.entrySet()) {
            if (!e.getKey().endsWith(".class")) continue;
            ClassNode c=read(e.getValue()); require(c.version==V17,"Unexpected class version in "+c.name);
            Set<String> signatures = new HashSet<>();
            for (MethodNode m:c.methods) {
                require(signatures.add(m.name+m.desc),"Duplicate method "+c.name+"."+m.name+m.desc);
                new Analyzer<BasicValue>(new BasicVerifier()).analyze(c.name,m); count++;
            }
        }
        return count;
    }
    static void require(boolean condition,String message) { if(!condition) throw new IllegalStateException(message); }
}
