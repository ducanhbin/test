package svbk.agent;
import java.lang.reflect.*;import java.nio.file.*;import java.util.zip.*;import java.io.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class LateReviveBodySmoke implements Opcodes {
 static final String NAME="svbk/fixture/Revive",HOOK="com.guardianvillager.combat.LatePig2Hook";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static final class Loader extends ClassLoader{Class<?> define(byte[] b){return defineClass(NAME.replace('/','.'),b,0,b.length);}}
 static Class<?> fixture(MethodNode body)throws Exception{
   ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);w.visit(V17,ACC_PUBLIC,NAME,null,"java/lang/Object",null);
   w.visitField(ACC_PUBLIC,"health","F",null,null).visitEnd();w.visitField(ACC_PUBLIC,"reviveCalls","I",null,null).visitEnd();w.visitField(ACC_PUBLIC,"f_20919_","I",null,null).visitEnd();
   MethodVisitor v=w.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
   v=w.visitMethod(ACC_PUBLIC,"m_21153_","(F)V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitVarInsn(FLOAD,1);v.visitFieldInsn(PUTFIELD,NAME,"health","F");v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
   v=w.visitMethod(ACC_PUBLIC,"revive","()V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitInsn(DUP);v.visitFieldInsn(GETFIELD,NAME,"reviveCalls","I");v.visitInsn(ICONST_1);v.visitInsn(IADD);v.visitFieldInsn(PUTFIELD,NAME,"reviveCalls","I");v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
   MethodNode copy=new MethodNode(ASM9,body.access,body.name,body.desc,body.signature,body.exceptions.toArray(String[]::new));body.accept(copy);
   for(AbstractInsnNode n:copy.instructions){if(n instanceof MethodInsnNode m&&m.owner.equals(LateAgentBodyPatchSmoke.CLASS))m.owner=NAME;if(n instanceof FieldInsnNode f&&f.owner.equals(LateAgentBodyPatchSmoke.CLASS))f.owner=NAME;}
   copy.localVariables=null;copy.accept(w);w.visitEnd();return new Loader().define(w.toByteArray());
 }
 static void invoke(Method m,Object target)throws Throwable{try{m.invoke(target);}catch(InvocationTargetException e){throw e.getCause();}}
 static void reset(Object o)throws Exception{Class<?> c=o.getClass();c.getField("health").setFloat(o,1f);c.getField("reviveCalls").setInt(o,0);c.getField("f_20919_").setInt(o,9);}
 static void outcome(Object o,boolean stock)throws Exception{Class<?> c=o.getClass();check(c.getField("health").getFloat(o)==(stock?10f:1f)&&c.getField("reviveCalls").getInt(o)==(stock?1:0)&&c.getField("f_20919_").getInt(o)==(stock?0:9),"wrong stock/no-op state");}
 public static void main(String[] args)throws Throwable{
   byte[] original;try(ZipFile z=new ZipFile(args[0]);InputStream in=z.getInputStream(z.getEntry(LateAgentBodyPatchSmoke.CLASS+".class"))){original=in.readAllBytes();}
   byte[] patched=Pig2BodyPatcher.patch(original,original,null);check(patched!=null,"body patch refused");
   MethodNode body=LateAgentBodyPatchSmoke.methods(LateAgentBodyPatchSmoke.read(patched)).get(LateAgentBodyPatchSmoke.REVIVE);
   Class<?> fixture=fixture(body);Object o=fixture.getConstructor().newInstance();Method m=fixture.getDeclaredMethod("myRevive");m.setAccessible(true);reset(o);
   if(args[1].equals("missing")){try{Class.forName(HOOK);throw new AssertionError("helper unexpectedly present");}catch(ClassNotFoundException expected){}invoke(m,o);outcome(o,true);System.out.println("PASS missing recovery hook executes exact stock suffix");return;}
   Class<?> hook=Class.forName(HOOK);Field suppress=hook.getField("suppress"),failure=hook.getField("failure"),seen=hook.getField("observed");
   suppress.setBoolean(null,true);invoke(m,o);outcome(o,false);check(seen.get(null)==o,"wrong selected object passed");
   suppress.setBoolean(null,false);reset(o);invoke(m,o);outcome(o,true);
   failure.set(null,new IllegalStateException("fixture"));reset(o);invoke(m,o);outcome(o,true);
   for(Throwable fatal:new Throwable[]{new OutOfMemoryError("synthetic only"),new ThreadDeath()}){failure.set(null,fatal);reset(o);try{invoke(m,o);throw new AssertionError("fatal swallowed");}catch(Throwable x){check(x==fatal,"wrong fatal propagation");}outcome(o,false);}
   System.out.println("PASS synthetic extracted myRevive body: selected true no-op, false/nonfatal original HP/revive/death reset, fatal propagated, exact object passed");
 }
}
