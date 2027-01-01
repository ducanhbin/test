package svbk.agent;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Compare actual pinned MyXformer2 offline; execute only extracted wrapper against synthetic stock/helper fixtures. */
public final class LateStockReturnBodySmoke implements Opcodes {
 static final String OWNER="kakiku/pig2mod/xform/MyXformer2";
 static final String SHA="666D5DF19925AEB5081A423CF3E34EB9AEA612B276273313C0DA492CF6C927EA";
 static final String OUTER_DESC="(Ljava/lang/Module;Ljava/lang/ClassLoader;Ljava/lang/String;Ljava/lang/Class;Ljava/security/ProtectionDomain;[B)[B";
 static final String OUTER="transform"+OUTER_DESC, INNER="transform(Ljava/lang/String;[B)[B", TARGET="kakiku/pig2mod/entity/Pig2";
 static final String FIXTURE="svbk/fixture/StockReturnHarness";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] pinned(Path jar,String name)throws Exception {
   check(LateAgentBodyPatchSmoke.sha(Files.readAllBytes(jar)).equals(LateAgentBodyPatchSmoke.JAR_SHA),"original full JAR");
   try(ZipFile z=new ZipFile(jar.toFile());InputStream in=z.getInputStream(z.getEntry(name+".class"))){return in.readAllBytes();}
 }
 static List<AbstractInsnNode> real(MethodNode m){List<AbstractInsnNode> r=new ArrayList<>();for(AbstractInsnNode n:m.instructions)if(n.getOpcode()>=0)r.add(n);return r;}
 static final class Loader extends ClassLoader {
   Class<?> define(byte[] bytes){return defineClass(FIXTURE.replace('/','.'),bytes,0,bytes.length);}
 }
 static Class<?> fixture(MethodNode wrap)throws Exception {
   ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS|ClassWriter.COMPUTE_FRAMES);
   w.visit(V17,ACC_PUBLIC,FIXTURE,null,"java/lang/Object",null);
   w.visitField(ACC_PUBLIC,"stock","[B",null,null).visitEnd();
   w.visitField(ACC_PUBLIC,"failure","Ljava/lang/Throwable;",null,null).visitEnd();
   w.visitField(ACC_PUBLIC,"calls","I",null,null).visitEnd();
   MethodVisitor v=w.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
   v=w.visitMethod(ACC_PRIVATE,"transform","(Ljava/lang/String;[B)[B",null,null);v.visitCode();
   v.visitVarInsn(ALOAD,0);v.visitInsn(DUP);v.visitFieldInsn(GETFIELD,FIXTURE,"calls","I");v.visitInsn(ICONST_1);v.visitInsn(IADD);v.visitFieldInsn(PUTFIELD,FIXTURE,"calls","I");
   Label ok=new Label();v.visitVarInsn(ALOAD,0);v.visitFieldInsn(GETFIELD,FIXTURE,"failure","Ljava/lang/Throwable;");v.visitJumpInsn(IFNULL,ok);v.visitVarInsn(ALOAD,0);v.visitFieldInsn(GETFIELD,FIXTURE,"failure","Ljava/lang/Throwable;");v.visitInsn(ATHROW);v.visitLabel(ok);
   v.visitVarInsn(ALOAD,0);v.visitFieldInsn(GETFIELD,FIXTURE,"stock","[B");v.visitInsn(ARETURN);v.visitMaxs(0,0);v.visitEnd();
   // Do not define/load any original game type. Relocate only the verified stock invocation owner.
   MethodNode cloned=new MethodNode(ASM9,wrap.access,wrap.name,wrap.desc,wrap.signature,wrap.exceptions.toArray(String[]::new));wrap.accept(cloned);
   for(AbstractInsnNode n:cloned.instructions)if(n instanceof MethodInsnNode c&&c.owner.equals(OWNER)&&c.name.equals("transform")&&c.desc.equals("(Ljava/lang/String;[B)[B"))c.owner=FIXTURE;
   cloned.localVariables=null;
   cloned.accept(w);w.visitEnd();return new Loader().define(w.toByteArray());
 }
 static Object invoke(Method m,Object obj,String name,Class<?> redef,byte[] incoming)throws Throwable {
   try{return m.invoke(obj,Object.class.getModule(),LateStockReturnBodySmoke.class.getClassLoader(),name,redef,LateStockReturnBodySmoke.class.getProtectionDomain(),incoming);}
   catch(InvocationTargetException e){throw e.getCause();}
 }
 static void expectThrow(Method m,Object obj,String name,Throwable expected,byte[] incoming)throws Throwable{
   try{invoke(m,obj,name,null,incoming);throw new AssertionError("expected exact Throwable "+expected);}
   catch(Throwable x){check(x==expected,"fatal/stock throw changed: "+x);}
 }
 static void exercise(MethodNode patched,boolean helperPresent)throws Throwable {
   Class<?> c=fixture(patched);Object obj=c.getConstructor().newInstance();Field stock=c.getField("stock"),failure=c.getField("failure"),calls=c.getField("calls");
   Method m=c.getMethod("transform",Module.class,ClassLoader.class,String.class,Class.class,java.security.ProtectionDomain.class,byte[].class);
   byte[] originalStock={7,8,9},input={1,2,3};stock.set(obj,originalStock);
   Class<?> helper=null;
   try{helper=Class.forName("svbk.agent.SvbkLateAgent",false,ClassLoader.getSystemClassLoader());}catch(ClassNotFoundException expected){}
   if(!helperPresent){
     check(helper==null,"missing-helper fixture unexpectedly resolved actual class");
     check(invoke(m,obj,TARGET,null,input)==originalStock,"missing helper must preserve exact stock identity");
     check(calls.getInt(obj)==1,"stock called multiple times");
     System.out.println("PASS synthetic extracted wrapper missing system helper: identical stock return");
     return;
   }
   check(helper!=null,"synthetic helper unavailable");Field mode=helper.getField("mode"),n=helper.getField("calls"),seen=helper.getField("seen"),result=helper.getField("result"),thrown=helper.getField("thrown");
   mode.setInt(null,1);
   check(invoke(m,obj,"java/lang/Object",null,input)==originalStock&&n.getInt(null)==0,"non-target changed stock or reached helper");
   check(invoke(m,obj,null,null,input)==originalStock&&n.getInt(null)==0,"null name changed stock");
   check(invoke(m,obj,TARGET,Object.class,input)==originalStock&&n.getInt(null)==0,"redefined target helper reached");check(invoke(m,obj,OWNER,Object.class,input)==originalStock&&n.getInt(null)==0,"mismatched service redefined class reached helper");check(invoke(m,obj,OWNER,null,input)==originalStock&&n.getInt(null)==0,"initial service callback reached helper");
   stock.set(obj,null);check(invoke(m,obj,TARGET,null,input)==null&&n.getInt(null)==0,"null stock not preserved");stock.set(obj,originalStock);
   byte[] changed={42};result.set(null,changed);
   check(invoke(m,obj,TARGET,null,input)==changed&&n.getInt(null)==1&&seen.get(null)==originalStock,"wrapper failed exact returned patched bytes / passed input instead of stock");check(invoke(m,obj,OWNER,c,input)==changed&&n.getInt(null)==2&&seen.get(null)==originalStock,"exact self redefined service did not reach helper");
   mode.setInt(null,2);check(invoke(m,obj,TARGET,null,input)==originalStock,"null helper result changed stock");
   mode.setInt(null,3);check(invoke(m,obj,TARGET,null,input)==originalStock,"nonbyte helper result changed stock");
   mode.setInt(null,4);thrown.set(null,new IllegalStateException("fixture"));check(invoke(m,obj,TARGET,null,input)==originalStock,"nonfatal helper error changed stock");
   Error fatal=new OutOfMemoryError("synthetic fixture only");thrown.set(null,fatal);expectThrow(m,obj,TARGET,fatal,input);
   ThreadDeath death=new ThreadDeath();thrown.set(null,death);expectThrow(m,obj,TARGET,death,input);
   RuntimeException stockError=new RuntimeException("stock fixture");failure.set(obj,stockError);int before=n.getInt(null);expectThrow(m,obj,TARGET,stockError,input);check(n.getInt(null)==before,"stock failure reached helper");
   check(calls.getInt(obj)==14,"stock call not exactly once per invocation: "+calls.getInt(obj));
   check(Arrays.equals(originalStock,new byte[]{7,8,9})&&Arrays.equals(input,new byte[]{1,2,3}),"wrapper mutated source arrays");
   System.out.println("PASS synthetic extracted wrapper: exact stock once, null/non-target/redefined/missing/nonbyte/nonfatal fallback identity, exact result, original failure and fatal helper propagated");
 }
 public static void main(String[] args)throws Throwable {
   Path jar=Path.of(args[0]);byte[] bytes=pinned(jar,OWNER);
   check(bytes.length==100666&&LateAgentBodyPatchSmoke.sha(bytes).equals(SHA),"original MyXformer2 pin");
   byte[] patched=Pig2StockReturnBodyPatcher.patch(bytes);check(patched!=null&&!Arrays.equals(patched,bytes),"pinned outer patch must produce changed bytes");
   ClassNode a=LateAgentBodyPatchSmoke.read(bytes),b=LateAgentBodyPatchSmoke.read(patched);LateAgentBodyPatchSmoke.schema(a,b);
   Map<String,MethodNode> am=LateAgentBodyPatchSmoke.methods(a),bm=LateAgentBodyPatchSmoke.methods(b);
   Set<String> changed=new HashSet<>();for(String k:am.keySet())if(!LateAgentBodyPatchSmoke.fingerprint(am.get(k)).equals(LateAgentBodyPatchSmoke.fingerprint(bm.get(k))))changed.add(k);check(changed.equals(Set.of(OUTER)),"unexpected changed methods "+changed);
   check(LateAgentBodyPatchSmoke.fingerprint(am.get(INNER)).equals(LateAgentBodyPatchSmoke.fingerprint(bm.get(INNER))),"stock private transform changed");
   List<String> old=LateAgentBodyPatchSmoke.fingerprint(am.get(OUTER)),next=LateAgentBodyPatchSmoke.fingerprint(bm.get(OUTER));
   check(old.equals(List.of("25:0","25:3","25:6","182:"+OWNER+".transform(Ljava/lang/String;[B)[B:false","176")),"unexpected original stock outer: "+old);
   check(next.subList(0,4).equals(old.subList(0,4)),"stock prefix changed");
   check(LateAgentBodyPatchSmoke.calls(bm.get(OUTER)).stream().filter(x->x.owner.equals(OWNER)&&x.name.equals("transform")).count()==1,"stock invocation not exactly one");
   check(LateAgentBodyPatchSmoke.calls(bm.get(OUTER)).stream().noneMatch(x->x.owner.contains("svbk/agent")||x.owner.contains("java/lang/instrument")||x.owner.contains("Unsafe")||x.owner.contains("ProcessBuilder")||x.owner.contains("Runtime")),"direct helper/global instrument link not allowed");
   check(LateAgentBodyPatchSmoke.fieldRefs(am.get(OUTER),null).equals(LateAgentBodyPatchSmoke.fieldRefs(bm.get(OUTER),null)) || LateAgentBodyPatchSmoke.fieldRefs(bm.get(OUTER),null).keySet().stream().allMatch(x->x.startsWith(GETSTATIC+":java/lang/")),"unexpected field accesses");
   new Analyzer<>(new BasicVerifier()).analyze(OWNER,bm.get(OUTER));
   byte[] corrupt=bytes.clone();corrupt[corrupt.length-1]^=1;check(Pig2StockReturnBodyPatcher.patch(corrupt)==null,"corrupt original accepted");
   check(Pig2StockReturnBodyPatcher.patch(patched)==null&&Pig2StockReturnBodyPatcher.patch(null)==null&&Pig2StockReturnBodyPatcher.patch(new byte[]{1,2})==null,"duplicate/null/alien accepted");
   check(LateAgentBodyPatchSmoke.sha(Files.readAllBytes(jar)).equals(LateAgentBodyPatchSmoke.JAR_SHA),"original JAR changed");
   System.out.println("PASS pinned MyXformer2: exact public outer body only, all private stock/other methods/schema unchanged, original 4-op prefix retained, ASM verifier, malformed/duplicate rejected");
   if(args.length>1)exercise(bm.get(OUTER),args[1].equals("helper"));
 }
}
