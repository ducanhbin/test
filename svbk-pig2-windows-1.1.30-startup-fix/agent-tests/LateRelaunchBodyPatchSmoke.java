package svbk.agent;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Exact original MyCheckB f16 offline body test; only synthetic appended-array fixture is defined. */
public final class LateRelaunchBodyPatchSmoke {
 static final String CLASS="kakiku/pig2mod/xform/MyCheckB", F16="f16()[Ljava/lang/String;";
 static final String CLASS_SHA="722A12F3F285687FF207B99EFA4580186F6A98D2E5C9E4615CBE180392235F20";
 static final String JAR_SHA=LateAgentBodyPatchSmoke.JAR_SHA;
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static List<AbstractInsnNode> real(MethodNode m){List<AbstractInsnNode> list=new ArrayList<>();for(AbstractInsnNode n:m.instructions)if(n.getOpcode()>=0)list.add(n);return list;}
 static List<String> appendShape(String token){
  return List.of("89","190","4","96","184:java/util/Arrays.copyOf([Ljava/lang/Object;I)[Ljava/lang/Object;:false","192:[Ljava/lang/String;","89","89","190","4","100","18:"+token,"83");
 }
 static final class FixtureLoader extends ClassLoader {Class<?> define(byte[] code){return defineClass("svbk.fixture.RelaunchAppend",code,0,code.length);}}
 static void exerciseAppend(List<AbstractInsnNode> extra,String token)throws Exception{
   // Copy only the verified straight-line append instructions into a synthetic class, never define MyCheckB.
   ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);
   w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"svbk/fixture/RelaunchAppend",null,"java/lang/Object",null);
   MethodVisitor v=w.visitMethod(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC,"apply","([Ljava/lang/String;)[Ljava/lang/String;",null,null);
   v.visitCode();v.visitVarInsn(Opcodes.ALOAD,0);for(AbstractInsnNode n:extra)n.accept(v);v.visitInsn(Opcodes.ARETURN);v.visitMaxs(0,0);v.visitEnd();w.visitEnd();
   Class<?> synthetic=new FixtureLoader().define(w.toByteArray());var f=synthetic.getMethod("apply",String[].class);
   String[] stock={"-Xmx4096M","-Xms1024M"};String[] result=(String[])f.invoke(null,(Object)stock);
   check(Arrays.equals(result,new String[]{stock[0],stock[1],token})&&result!=stock&&stock.length==2,"ordered heap flags not preserved/one append");
   check(Arrays.equals((String[])f.invoke(null,(Object)new String[0]),new String[]{token}),"valid successful empty heap list gets one token");
   System.out.println("PASS synthetic append fragment: unchanged ordered stock flags + exact one token, no other flags modified");
 }
 static byte[] mutate(byte[] original,String method){ClassNode n=LateAgentBodyPatchSmoke.read(original);LateAgentBodyPatchSmoke.methods(n).get(method).instructions.insert(new InsnNode(Opcodes.NOP));return LateAgentBodyPatchSmoke.write(n);}
 public static void main(String[] args)throws Exception{
   check(args.length==1,"usage: LateRelaunchBodyPatchSmoke original-Pig2.jar");
   Path jar=Path.of(args[0]);check(LateAgentBodyPatchSmoke.sha(Files.readAllBytes(jar)).equals(JAR_SHA),"original jar hash");
   byte[] original;try(ZipFile z=new ZipFile(jar.toFile())){try(var in=z.getInputStream(z.getEntry(CLASS+".class"))){original=in.readAllBytes();}}
   check(LateAgentBodyPatchSmoke.sha(original).equals(CLASS_SHA),"original MyCheckB class hash");
   String token="-javaagent:C:\\Users\\cuanh\\AppData\\Roaming\\.minecraft\\versions\\dcmm\\mods\\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar="+"A".repeat(64);
   byte[] patched=Pig2RelaunchBodyPatcher.patch(original,token);check(patched!=null&&!Arrays.equals(original,patched),"exact original/token must patch");
   ClassNode a=LateAgentBodyPatchSmoke.read(original),b=LateAgentBodyPatchSmoke.read(patched);LateAgentBodyPatchSmoke.schema(a,b);
   Map<String,MethodNode> am=LateAgentBodyPatchSmoke.methods(a),bm=LateAgentBodyPatchSmoke.methods(b);
   Set<String> changed=new LinkedHashSet<>();for(String k:am.keySet())if(!LateAgentBodyPatchSmoke.fingerprint(am.get(k)).equals(LateAgentBodyPatchSmoke.fingerprint(bm.get(k))))changed.add(k);
   check(changed.equals(Set.of(F16)),"unexpected method/body/marker change "+changed);
   MethodNode prior=am.get(F16),next=bm.get(F16);List<AbstractInsnNode> before=real(prior),after=real(next);check(after.size()==before.size()+13,"unexpected injected instruction count "+(after.size()-before.size()));
   List<Integer> returns=new ArrayList<>();for(int i=0;i<after.size();i++)if(after.get(i).getOpcode()==Opcodes.ARETURN)returns.add(i);check(returns.size()==2,"changed normal/exception return count");
   int failure=returns.get(0);check(after.get(failure-1) instanceof TypeInsnNode t&&t.getOpcode()==Opcodes.ANEWARRAY&&t.desc.equals("java/lang/String")&&after.get(failure-2).getOpcode()==Opcodes.ICONST_0,"exception empty return altered");
   int success=returns.get(1);check(success==after.size()-1,"success epilogue not last");List<AbstractInsnNode> extra=after.subList(success-13,success);List<String> got=LateAgentBodyPatchSmoke.fingerprint(next);
   List<String> old=LateAgentBodyPatchSmoke.fingerprint(prior);check(got.subList(success-13,success).equals(appendShape(token)),"unexpected append shape "+got.subList(success-13,success));
   List<String> stripped=new ArrayList<>(got);stripped.subList(success-13,success).clear();check(stripped.equals(old),"non-append f16 instructions/handler changed");
   new Analyzer<>(new BasicVerifier()).analyze(CLASS,next);
   exerciseAppend(extra,token);
   check(Pig2RelaunchBodyPatcher.patch(patched,token)==null,"double patch accepted");
   check(Pig2RelaunchBodyPatcher.patch(mutate(original,F16),token)==null,"mutated f16 accepted");
   check(Pig2RelaunchBodyPatcher.patch(mutate(original,"f10()Z"),token)==null,"mutated guard class accepted");
   check(Pig2RelaunchBodyPatcher.patch(new byte[]{1,2,3},token)==null,"alien bytes accepted");
   for(String bad:List.of(token.substring(0,token.length()-1),token.replace("A".repeat(64),"Z".repeat(64)),token.replace("1.1.30","1.1.26"),token.replace("\\dcmm\\","\\other\\"),token.replace("C:\\Users\\cuanh\\AppData\\Roaming\\",""),token.replace("\\mods\\","\\mods\\..\\mods\\"),token+"\n"))check(Pig2RelaunchBodyPatcher.patch(original,bad)==null,"invalid token accepted");
   check(LateAgentBodyPatchSmoke.sha(Files.readAllBytes(jar)).equals(JAR_SHA),"original Pig2 jar changed");
   System.out.println("PASS original MyCheckB pinned class: only f16 success return patched, exception empty unchanged, all schema/access and f02/f07/f10/check1b marker/other code intact, ASM verified, invalid/mutated/double rejected (offline only)");
 }
}