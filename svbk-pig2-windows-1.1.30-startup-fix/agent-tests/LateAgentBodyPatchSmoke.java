package svbk.agent;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Reads actual Pig2 class bytes without defining/loading the target class. */
public final class LateAgentBodyPatchSmoke {
 static final String CLASS="kakiku/pig2mod/entity/Pig2", TICK="m_8119_()V", REMOVE="m_142467_(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", REVIVE="myRevive()V";
 static final String JAR_SHA="40AF7684524B479426CED039A28594DDB7EFB4E872937BD9DB051F771D9B5DCC", CLASS_SHA="259F2B229CB2D4E021CC0D380A07E2F2A8740983A73FB042ECCF9C9C15D6BFC3";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static String sha(byte[] b)throws Exception{return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static ClassNode read(byte[] b){ClassNode n=new ClassNode();new ClassReader(b).accept(n,ClassReader.EXPAND_FRAMES);return n;}
 static byte[] write(ClassNode n){ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);n.accept(w);return w.toByteArray();}
 static String key(MethodNode m){return m.name+m.desc;}
 static Map<String,MethodNode> methods(ClassNode n){Map<String,MethodNode> m=new LinkedHashMap<>();for(MethodNode x:n.methods)check(m.put(key(x),x)==null,"duplicate method");return m;}
 static String field(FieldNode f){return f.access+"|"+f.name+"|"+f.desc+"|"+f.signature+"|"+String.valueOf(f.value);}
 static String methodSchema(MethodNode m){return m.access+"|"+m.name+"|"+m.desc+"|"+m.signature+"|"+m.exceptions;}
 static void schema(ClassNode a,ClassNode b){
   check(a.name.equals(b.name)&&Objects.equals(a.superName,b.superName)&&a.version==b.version&&a.access==b.access&&Objects.equals(a.signature,b.signature)&&Objects.equals(a.interfaces,b.interfaces)&&Objects.equals(a.nestHostClass,b.nestHostClass)&&Objects.equals(a.nestMembers,b.nestMembers)&&Objects.equals(a.permittedSubclasses,b.permittedSubclasses)&&Objects.equals(a.outerClass,b.outerClass)&&Objects.equals(a.outerMethod,b.outerMethod)&&Objects.equals(a.outerMethodDesc,b.outerMethodDesc),"class schema changed");
   check(a.fields.stream().map(LateAgentBodyPatchSmoke::field).toList().equals(b.fields.stream().map(LateAgentBodyPatchSmoke::field).toList()),"field schema/access changed");
   check(a.methods.stream().map(LateAgentBodyPatchSmoke::methodSchema).toList().equals(b.methods.stream().map(LateAgentBodyPatchSmoke::methodSchema).toList()),"method schema/access changed");
   check(a.innerClasses.stream().map(x->x.name+"|"+x.outerName+"|"+x.innerName+"|"+x.access).toList().equals(b.innerClasses.stream().map(x->x.name+"|"+x.outerName+"|"+x.innerName+"|"+x.access).toList()),"inner-class schema changed");
 }
 static int label(Map<LabelNode,Integer> labels,LabelNode l){Integer i=labels.get(l);check(i!=null,"unknown label");return i;}
 static List<String> fingerprint(MethodNode m){
   IdentityHashMap<LabelNode,Integer> labels=new IdentityHashMap<>();int p=0;
   for(AbstractInsnNode n:m.instructions){if(n instanceof LabelNode l)labels.put(l,p);if(n.getOpcode()>=0)p++;}
   List<String> s=new ArrayList<>();
   for(AbstractInsnNode n:m.instructions){
     int op=n.getOpcode();if(op<0)continue;String v=""+op;
     if(n instanceof IntInsnNode x)v+=":"+x.operand;
     else if(n instanceof VarInsnNode x)v+=":"+x.var;
     else if(n instanceof TypeInsnNode x)v+=":"+x.desc;
     else if(n instanceof FieldInsnNode x)v+=":"+x.owner+"."+x.name+x.desc;
     else if(n instanceof MethodInsnNode x)v+=":"+x.owner+"."+x.name+x.desc+":"+x.itf;
     else if(n instanceof InvokeDynamicInsnNode x)v+=":"+x.name+x.desc+":"+x.bsm+":"+Arrays.deepToString(x.bsmArgs);
     else if(n instanceof JumpInsnNode x)v+=":"+label(labels,x.label);
     else if(n instanceof LdcInsnNode x)v+=":"+String.valueOf(x.cst);
     else if(n instanceof IincInsnNode x)v+=":"+x.var+":"+x.incr;
     else if(n instanceof TableSwitchInsnNode x)v+=":"+x.min+":"+x.max+":"+label(labels,x.dflt)+":"+x.labels.stream().map(l->label(labels,l)).toList();
     else if(n instanceof LookupSwitchInsnNode x)v+=":"+x.keys+":"+label(labels,x.dflt)+":"+x.labels.stream().map(l->label(labels,l)).toList();
     else if(n instanceof MultiANewArrayInsnNode x)v+=":"+x.desc+":"+x.dims;
     s.add(v);
   }
   for(TryCatchBlockNode t:m.tryCatchBlocks)s.add("catch:"+t.type+":"+label(labels,t.start)+":"+label(labels,t.end)+":"+label(labels,t.handler));
   return s;
 }
 static List<MethodInsnNode> calls(MethodNode m){List<MethodInsnNode> list=new ArrayList<>();for(AbstractInsnNode n:m.instructions)if(n instanceof MethodInsnNode x)list.add(x);return list;}
 static String call(MethodInsnNode c){return c.owner+"."+c.name+c.desc;}
 static Map<String,Integer> fieldRefs(MethodNode m,String field){Map<String,Integer> refs=new HashMap<>();for(AbstractInsnNode n:m.instructions)if(n instanceof FieldInsnNode f&&(field==null||field.equals(f.name)))refs.merge(f.getOpcode()+":"+f.owner+"."+f.name+f.desc,1,Integer::sum);return refs;}
 static void assertNoNewGlobalFields(MethodNode a,MethodNode b){
   check(fieldRefs(a,"gJisatsuPigIDs").equals(fieldRefs(b,"gJisatsuPigIDs")),"new shared Jisatsu ID access");
   check(fieldRefs(a,"gKilledEnemyUUIDs").equals(fieldRefs(b,"gKilledEnemyUUIDs")),"new global killed UUID access");
   check(fieldRefs(a,"gKilledEnemyTypes").equals(fieldRefs(b,"gKilledEnemyTypes")),"new global killed type access");
 }
 static void analyze(ClassNode node)throws AnalyzerException{
   for(MethodNode m:node.methods)if(key(m).equals(TICK)||key(m).equals(REMOVE)||key(m).equals(REVIVE))new Analyzer<>(new BasicVerifier()).analyze(node.name,m);
 }
 static void inspectBridgeCalls(MethodNode before,MethodNode after){
   Map<String,Integer> old=new HashMap<>();for(MethodInsnNode c:calls(before))old.merge(call(c),1,Integer::sum);
   List<String> added=new ArrayList<>();for(MethodInsnNode c:calls(after)){String k=call(c);Integer left=old.get(k);if(left!=null&&left>0)old.put(k,left-1);else added.add(k);}
   System.out.println("Added "+after.name+" calls: "+added);
   check(!added.isEmpty(),"missing hook calls "+after.name);
   for(String c:added)check(!c.contains("java/lang/Runtime")&&!c.contains("java/lang/ProcessBuilder")&&!c.contains("Unsafe")&&!c.contains("java/lang/instrument")&&!c.contains("loadLibrary"),"forbidden external call "+c);
 }
 static final String HOOK="com/guardianvillager/combat/LatePig2Hook";
 static void exactHook(MethodNode before,MethodNode after,boolean tick){
   List<String> expected=tick?List.of("claimAndPrepare(Ljava/lang/Object;ZLjava/util/Set;Ljava/lang/Object;Z)Z","ready(Ljava/lang/Object;)V","finish(Ljava/lang/Object;Ljava/lang/Throwable;)V"):List.of("claimClient(Ljava/lang/Object;Ljava/lang/Object;)Z","verifyClient(Ljava/lang/Object;)V");
   List<String> actual=calls(after).stream().filter(c->c.owner.equals(HOOK)).map(c->c.name+c.desc).toList();
   check(actual.equals(expected),"wrong hook order/signatures: "+actual);
   boolean sideGuard=false,claimSeen=false,readySeen=false,removeSeen=false;
   for(AbstractInsnNode n:after.instructions){
     if(n instanceof TypeInsnNode t&&t.getOpcode()==Opcodes.INSTANCEOF&&t.desc.equals(tick?"net/minecraft/server/level/ServerLevel":"net/minecraft/client/multiplayer/ClientLevel"))sideGuard=true;
     if(n instanceof MethodInsnNode c&&c.owner.equals(HOOK)&&(c.name.equals("claimAndPrepare")||c.name.equals("claimClient"))){check(sideGuard,"claim before side gate");claimSeen=true;AbstractInsnNode next=c.getNext();while(next!=null&&next.getOpcode()<0)next=next.getNext();check(next instanceof JumpInsnNode&&next.getOpcode()==Opcodes.IFEQ,"claim false lacks stock branch");}
     if(n instanceof FieldInsnNode f&&f.owner.equals(CLASS)&&f.name.equals("mIsJisatsu")&&f.getOpcode()==Opcodes.PUTFIELD){check(claimSeen,"flag write before claim");}
     if(n instanceof MethodInsnNode c&&c.owner.equals(HOOK)&&c.name.equals("ready"))readySeen=true;
     if(tick&&readySeen&&n instanceof MethodInsnNode c&&c.owner.equals(CLASS)&&c.name.equals("m_142467_")&&c.desc.equals("(Lnet/minecraft/world/entity/Entity$RemovalReason;)V"))removeSeen=true;
     if(tick&&n instanceof MethodInsnNode c&&c.owner.equals(HOOK)&&c.name.equals("finish"))check(removeSeen,"finish before scoped stock removal");
   }
   Map<String,Integer> a=fieldRefs(before,null),b=fieldRefs(after,null);String flag=Opcodes.PUTFIELD+":"+CLASS+".mIsJisatsuZ";
   for(String k:new HashSet<>(b.keySet()))if(k.startsWith(Opcodes.PUTFIELD+":")||k.startsWith(Opcodes.PUTSTATIC+":"))check(b.get(k)-a.getOrDefault(k,0)==(k.equals(flag)?1:0),"unexpected added field write "+k+" "+b.get(k));
   check(b.getOrDefault(flag,0)==a.getOrDefault(flag,0)+1,"exact one ending flag write");
 }
 static List<AbstractInsnNode> real(MethodNode m){List<AbstractInsnNode> r=new ArrayList<>();for(AbstractInsnNode n:m.instructions)if(n.getOpcode()>=0)r.add(n);return r;}
 static void exactRevive(MethodNode before,MethodNode after){
   List<String> old=fingerprint(before),next=fingerprint(after);List<AbstractInsnNode> ops=real(after);
   check(old.size()==9&&old.get(0).equals("25:0")&&old.get(1).equals("18:10.0")&&old.get(8).equals("177"),"unexpected stock recovery body "+old);
   int start=ops.size()-old.size();check(start>=4&&next.subList(start,start+old.size()).equals(old),"stock recovery suffix changed");
   check(ops.get(0).getOpcode()==Opcodes.ALOAD&&ops.get(1) instanceof MethodInsnNode c&&c.owner.equals(HOOK)&&c.name.equals("suppressRecovery")&&c.desc.equals("(Ljava/lang/Object;)Z")&&ops.get(2) instanceof JumpInsnNode j&&j.getOpcode()==Opcodes.IFEQ&&ops.get(3).getOpcode()==Opcodes.RETURN,"wrong selected neutral return prefix");
   JumpInsnNode j=(JumpInsnNode)ops.get(2);AbstractInsnNode target=j.label;while(target!=null&&target.getOpcode()<0)target=target.getNext();check(target==ops.get(start),"false does not fall through exact stock recovery");
   check(fieldRefs(before,null).equals(fieldRefs(after,null)),"extra recovery field access");
   check(after.tryCatchBlocks.size()==1&&after.tryCatchBlocks.get(0).type.equals("java/lang/Throwable"),"recovery hook exception gate");
   check(calls(after).stream().filter(x->x.owner.equals(HOOK)).map(x->x.name+x.desc).toList().equals(List.of("suppressRecovery(Ljava/lang/Object;)Z")),"unexpected recovery hook call");
 }
 static byte[] mutateTarget(byte[] b){ClassNode n=read(b);methods(n).get(TICK).instructions.insert(new InsnNode(Opcodes.NOP));return write(n);}
 static byte[] mutateSchema(byte[] b){ClassNode n=read(b);FieldNode f=n.fields.stream().filter(x->x.name.equals("mIsJisatsu")).findFirst().orElseThrow();f.access=(f.access&~Opcodes.ACC_PRIVATE)|Opcodes.ACC_PUBLIC;return write(n);}
 static byte[] unrelated(){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"svbk/test/Unrelated",null,"java/lang/Object",null);w.visitEnd();return w.toByteArray();}
 public static void main(String[] args)throws Exception{
   check(args.length==1,"usage: LateAgentBodyPatchSmoke Pig2-original.jar");
   Path jar=Path.of(args[0]);check(sha(Files.readAllBytes(jar)).equals(JAR_SHA),"original JAR hash mismatch");byte[] original;
   try(ZipFile z=new ZipFile(jar.toFile())){ZipEntry e=z.getEntry(CLASS+".class");check(e!=null,"missing target class");try(var in=z.getInputStream(e)){original=in.readAllBytes();}}
   check(sha(original).equals(CLASS_SHA),"unexpected pinned original class hash");
   ClassLoader loader=LateAgentBodyPatchSmoke.class.getClassLoader();
   byte[] patched=Pig2BodyPatcher.patch(original,original,loader);
   check(patched!=null&&!Arrays.equals(original,patched),"exact original must patch");
   ClassNode a=read(original),b=read(patched);schema(a,b);Map<String,MethodNode> am=methods(a),bm=methods(b);
   Set<String> changed=new LinkedHashSet<>();
   for(String k:am.keySet()){if(!fingerprint(am.get(k)).equals(fingerprint(bm.get(k))))changed.add(k);}
   check(changed.equals(Set.of(TICK,REMOVE,REVIVE)),"unexpected method body changes "+changed);
   for(String k:changed){assertNoNewGlobalFields(am.get(k),bm.get(k));inspectBridgeCalls(am.get(k),bm.get(k));if(k.equals(REVIVE))exactRevive(am.get(k),bm.get(k));else exactHook(am.get(k),bm.get(k),k.equals(TICK));}
   analyze(b);
   check(Pig2BodyPatcher.patch(unrelated(),original,loader)==null,"unrelated class mutated");
   check(Pig2BodyPatcher.patch(mutateTarget(original),original,loader)==null,"modified target body accepted");
   check(Pig2BodyPatcher.patch(mutateSchema(original),original,loader)==null,"changed target schema accepted");
   check(Pig2BodyPatcher.patch(original,mutateSchema(original),loader)==null,"wrong pinned original accepted");
   ClassNode changedRevive=read(original);methods(changedRevive).get(REVIVE).instructions.insert(new InsnNode(Opcodes.NOP));check(Pig2BodyPatcher.patch(write(changedRevive),original,loader)==null,"modified recovery body accepted");check(Pig2BodyPatcher.patch(patched,original,loader)==null,"already patched class must not be patched twice");
   ClassNode prior=read(original);MethodNode other=prior.methods.stream().filter(m->!key(m).equals(TICK)&&!key(m).equals(REMOVE)&&!key(m).equals(REVIVE)&&!m.name.startsWith("<")&&!m.name.equals("isOshimai")&&m.instructions.size()>0).findFirst().orElseThrow();other.instructions.insert(new InsnNode(Opcodes.NOP));
   byte[] earlier=write(prior);byte[] afterEarlier=Pig2BodyPatcher.patch(earlier,original,loader);
   check(afterEarlier!=null,"actual prior unrelated body must be preserved");if(afterEarlier!=null){check(fingerprint(methods(read(earlier)).get(key(other))).equals(fingerprint(methods(read(afterEarlier)).get(key(other)))),"earlier unrelated body destroyed");schema(read(earlier),read(afterEarlier));analyze(read(afterEarlier));System.out.println("Late order: prior non-target method body preserved");}else System.out.println("Late order: unexpected prior body rejected conservatively, no changes");
   check(sha(Files.readAllBytes(jar)).equals(JAR_SHA),"original JAR changed");
   System.out.println("PASS actual original Pig2 offline patch: pinned hash / exactly 3 method bodies / schema+fields/access intact / no global IDs / ASM BasicVerifier / mismatch and duplicate rejection (not real runtime)");
 }
}