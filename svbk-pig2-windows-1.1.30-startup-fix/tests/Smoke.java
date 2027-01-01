import java.nio.file.*;
import java.net.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.jar.*;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import com.guardianvillager.client.SwapFrameGate;

/** Isolated JVM tests, not a Minecraft compatibility test. All fakes stay in build/harness. */
public final class Smoke implements Opcodes {
 static final String VIEW="com/guardianvillager/client/ProjectionView";
 static final String GLFW="org/lwjgl/glfw/GLFW";
 static Path harness;
 static int checks;
 static void check(boolean ok, String message) {if(!ok)throw new AssertionError(message);checks++;}
 static void store(String name, byte[] b)throws Exception {Path p=harness.resolve(name+".class");Files.createDirectories(p.getParent());Files.write(p,b);}
 static boolean calls(MethodNode method,String owner,String name){for(AbstractInsnNode i:method.instructions)if(i instanceof MethodInsnNode call&&call.owner.equals(owner)&&call.name.equals(name))return true;return false;}
 static ClassWriter cls(String name){ClassWriter c=new ClassWriter(3);c.visit(V17,ACC_PUBLIC,name,null,"java/lang/Object",null);return c;}
 static void constant(ClassWriter c,String name,String desc,int insn){MethodVisitor m=c.visitMethod(ACC_PUBLIC|ACC_STATIC,name,desc,null,null);m.visitCode();m.visitInsn(insn);m.visitInsn(desc.endsWith("Z")?IRETURN:RETURN);m.visitMaxs(0,0);m.visitEnd();}
 public static void main(String[] args)throws Exception {
  Path jar=Path.of(args[0]); harness=Path.of(args[1]);
  SwapFrameGate.reset();
  check(SwapFrameGate.advance(5)==5,"normal frame unchanged");
  check(SwapFrameGate.advance(6)==6,"next normal frame unchanged");
  check(SwapFrameGate.advance(6)==7,"stalled frame recovers");
  check(SwapFrameGate.advance(7)==8,"repeated stall recovers");
  check(SwapFrameGate.recovered()==2&&SwapFrameGate.swaps()==4,"gate counters");
  SwapFrameGate.reset(); check(SwapFrameGate.swaps()==0&&SwapFrameGate.recovered()==0,"reset counters");
  check(SwapFrameGate.advance(5)==5,"reset session frame");
  // Supply only the minimal collaborators for the real appended swapFrame method.
  ClassWriter g=cls(GLFW);g.visitField(ACC_PUBLIC|ACC_STATIC,"context","J",null,null).visitEnd();
  MethodVisitor m=g.visitMethod(ACC_PUBLIC|ACC_STATIC,"glfwGetCurrentContext","()J",null,null);m.visitCode();m.visitFieldInsn(GETSTATIC,GLFW,"context","J");m.visitInsn(LRETURN);m.visitMaxs(0,0);m.visitEnd();store(GLFW,g.toByteArray());
  store("org/spongepowered/asm/mixin/injection/callback/CallbackInfo",cls("org/spongepowered/asm/mixin/injection/callback/CallbackInfo").toByteArray());
  ClassWriter rs=cls("com/mojang/blaze3d/systems/RenderSystem");
  rs.visitField(ACC_PUBLIC|ACC_STATIC,"onThread","Z",null,null).visitEnd();
  m=rs.visitMethod(ACC_PUBLIC|ACC_STATIC,"isOnRenderThread","()Z",null,null);m.visitCode();m.visitFieldInsn(GETSTATIC,"com/mojang/blaze3d/systems/RenderSystem","onThread","Z");m.visitInsn(IRETURN);m.visitMaxs(0,0);m.visitEnd();store("com/mojang/blaze3d/systems/RenderSystem",rs.toByteArray());
  ClassWriter logger=new ClassWriter(0);logger.visit(V17,ACC_PUBLIC|ACC_ABSTRACT|ACC_INTERFACE,"org/slf4j/Logger",null,"java/lang/Object",null);logger.visitMethod(ACC_PUBLIC|ACC_ABSTRACT,"info","(Ljava/lang/String;)V",null,null).visitEnd();store("org/slf4j/Logger",logger.toByteArray());
  ClassWriter v=cls(VIEW);constant(v,"clearScene","()Z",ICONST_1);
  for(String f:List.of("nowFrame","calls","failures"))v.visitField(ACC_PUBLIC|ACC_STATIC,f,"J",null,null).visitEnd();
  v.visitField(ACC_PUBLIC|ACC_STATIC,"LOG","Lorg/slf4j/Logger;",null,null).visitEnd();
  v.visitField(ACC_PUBLIC|ACC_STATIC,"throwNow","Z",null,null).visitEnd();
  m=v.visitMethod(ACC_PUBLIC|ACC_STATIC,"present","()Z",null,null);m.visitCode();
  m.visitFieldInsn(GETSTATIC,VIEW,"calls","J");m.visitInsn(LCONST_1);m.visitInsn(LADD);m.visitFieldInsn(PUTSTATIC,VIEW,"calls","J");
  Label ok=new Label();m.visitFieldInsn(GETSTATIC,VIEW,"throwNow","Z");m.visitJumpInsn(IFEQ,ok);
  m.visitTypeInsn(NEW,"java/lang/IllegalStateException");m.visitInsn(DUP);m.visitMethodInsn(INVOKESPECIAL,"java/lang/IllegalStateException","<init>","()V",false);m.visitInsn(ATHROW);
  m.visitLabel(ok);m.visitInsn(ICONST_1);m.visitInsn(IRETURN);m.visitMaxs(0,0);m.visitEnd();
  m=v.visitMethod(ACC_PUBLIC|ACC_STATIC,"failed","(Ljava/lang/RuntimeException;)V",null,null);m.visitCode();
  m.visitFieldInsn(GETSTATIC,VIEW,"failures","J");m.visitInsn(LCONST_1);m.visitInsn(LADD);m.visitFieldInsn(PUTSTATIC,VIEW,"failures","J");m.visitInsn(RETURN);m.visitMaxs(0,0);m.visitEnd();
  try(JarFile j=new JarFile(jar.toFile())){
   check("com.guardianvillager.bootstrap.StandaloneBootstrap".equals(j.getManifest().getMainAttributes().getValue("Main-Class")),"standalone Main-Class packaged");
   check(j.getJarEntry("com/guardianvillager/bootstrap/StandaloneBootstrap.class")!=null,"standalone bootstrap class packaged");
   check(j.getJarEntry("com/guardianvillager/bootstrap/ConstructorBootstrap.class")!=null,"constructor bootstrap class packaged");
   ClassNode modEntry=new ClassNode();new ClassReader(j.getInputStream(j.getJarEntry("com/guardianvillager/GuardianVillagerMod.class"))).accept(modEntry,0);
   check(modEntry.methods.stream().filter(x->x.name.equals("<init>")).anyMatch(x->calls(x,"com/guardianvillager/bootstrap/ConstructorBootstrap","<init>")),"Forge constructor starts independent companion path");
   MethodNode started=modEntry.methods.stream().filter(x->x.name.equals("started")&&x.desc.equals("(Lnet/minecraftforge/event/server/ServerStartedEvent;)Z")).findFirst().orElseThrow();
   List<Integer> startedOpcodes=Arrays.stream(started.instructions.toArray()).map(AbstractInsnNode::getOpcode).filter(x->x>=0).toList();
   check(startedOpcodes.equals(List.of(ICONST_1,IRETURN))&&!calls(started,"com/guardianvillager/combat/InstanceGuard","start"),"Forge startup does not load the obsolete supervisor");
   check(j.getJarEntry("com/guardianvillager/client/ExternalBridge$Anchor.class")!=null,"external bridge record class packaged");
   var head=ImageIO.read(j.getInputStream(j.getJarEntry("assets/guardianvillager/textures/entity/head.png")));
   check(head!=null&&head.getWidth()==64&&head.getHeight()==64,"patched head atlas dimensions");
   int eye=head.getRGB(10,14),hood=head.getRGB(10,1),nose=head.getRGB(26,2);
   check(((eye>>16)&255)>230&&((eye>>8)&255)>230,"original green pupils changed to white");
   check(((hood>>16)&255)>130&&((hood>>8)&255)<70,"red hood top exists");
   check(((nose>>16)&255)>90&&((nose>>8)&255)>60,"original nose skin retained");
   ClassNode real=new ClassNode();new ClassReader(j.getInputStream(j.getJarEntry(VIEW+".class"))).accept(real,0);
   MethodNode begin=real.methods.stream().filter(x->x.name.equals("beginFrame")).findFirst().orElseThrow();
   MethodNode drawing=real.methods.stream().filter(x->x.name.equals("draw")&&x.desc.equals("(Z)Z")).findFirst().orElseThrow();
   MethodNode title=real.methods.stream().filter(x->x.name.equals("titleUnlessExternal")).findFirst().orElseThrow();
   check(calls(begin,"com/guardianvillager/client/ExternalBridge","worldEntered"),"world auto-entry installed");
   check(calls(drawing,"com/guardianvillager/client/ExternalBridge","capture"),"world anchor capture installed");
   check(calls(drawing,VIEW,"titleUnlessExternal")&&calls(title,"com/guardianvillager/client/ExternalBridge","externalReady"),"original title suppressed when EXE lives");
   ClassNode mesh=new ClassNode();new ClassReader(j.getInputStream(j.getJarEntry("com/guardianvillager/client/ProjectionDraw.class"))).accept(mesh,0);
   check(mesh.methods.stream().filter(x->x.name.equals("draw")).anyMatch(x->calls(x,"com/guardianvillager/client/ExternalBridge","externalReady")),"original mesh suppressed when EXE lives");
   real.methods.stream().filter(x->x.name.equals("swapFrame")).findFirst().orElseThrow().accept(v);
  }
  store(VIEW,v.toByteArray());
  try(URLClassLoader packaged=new URLClassLoader(new URL[]{jar.toUri().toURL()},ClassLoader.getPlatformClassLoader())){
   Class<?> bridge=packaged.loadClass("com.guardianvillager.client.ExternalBridge");
   bridge.getMethod("capture",Object.class,Object.class,int.class,int.class).invoke(null,
      new Matrix4f().perspective((float)Math.toRadians(70),16f/9f,.05f,128f),new Vector3f(0,0,-6),1920,1080);
   check(packaged.loadClass("com.guardianvillager.client.ExternalBridge$Anchor")!=null,"packaged world capture resolves its record");
  }

  // Fake only the network holder; use the original 1.0.4 motion and clock classes.
  ClassWriter net=cls("com/guardianvillager/ProjectionNet");
  net.visitField(ACC_PUBLIC|ACC_STATIC,"MOTION","Lcom/guardianvillager/ProjectionMotion;",null,null).visitEnd();
  net.visitField(ACC_PUBLIC|ACC_STATIC,"dimension","Ljava/lang/String;",null,null).visitEnd();
  m=net.visitMethod(ACC_PUBLIC|ACC_STATIC,"now","()J",null,null);m.visitCode();
  m.visitMethodInsn(INVOKESTATIC,"java/lang/System","currentTimeMillis","()J",false);m.visitInsn(LRETURN);m.visitMaxs(0,0);m.visitEnd();
  // A session reset would clear the old packet; the continuation must suppress it.
  m=net.visitMethod(ACC_PUBLIC|ACC_STATIC,"beginSession","()Z",null,null);m.visitCode();
  m.visitFieldInsn(GETSTATIC,"com/guardianvillager/ProjectionNet","MOTION","Lcom/guardianvillager/ProjectionMotion;");
  m.visitInsn(ICONST_0);m.visitFieldInsn(PUTFIELD,"com/guardianvillager/ProjectionMotion","enabled","Z");
  m.visitInsn(ICONST_0);m.visitInsn(IRETURN);m.visitMaxs(0,0);m.visitEnd();
  store("com/guardianvillager/ProjectionNet",net.toByteArray());
  try(URLClassLoader loader=new URLClassLoader(new URL[]{harness.toUri().toURL(),jar.toUri().toURL()},ClassLoader.getPlatformClassLoader())) {
   Class<?> view=loader.loadClass(VIEW.replace('/','.'));
   Class<?> gate=loader.loadClass("com.guardianvillager.client.SwapFrameGate");
   Class<?> gl=loader.loadClass(GLFW.replace('/','.'));
   Class<?> system=loader.loadClass("com.mojang.blaze3d.systems.RenderSystem");
   Class<?> log=loader.loadClass("org.slf4j.Logger");
   Object proxy=java.lang.reflect.Proxy.newProxyInstance(loader,new Class[]{log},(p,method,a)->null);
   view.getField("LOG").set(null,proxy);
   Class<?> netclass=loader.loadClass("com.guardianvillager.ProjectionNet");
   Class<?> motionclass=loader.loadClass("com.guardianvillager.ProjectionMotion");
   Object packet=motionclass.getConstructor().newInstance();
   netclass.getField("MOTION").set(null,packet);
   netclass.getField("dimension").set(null,"");
   Class<?> mixin=loader.loadClass("com.guardianvillager.mixin.ProjectionSwapMixin");
   Method handler=Arrays.stream(mixin.getDeclaredMethods()).filter(x->x.getName().equals("svbk$finalPresent")).findFirst().orElseThrow();handler.setAccessible(true);
   system.getField("onThread").setBoolean(null,true);
   gl.getField("context").setLong(null,7);
   handler.invoke(null,0L,null);check(view.getField("calls").getLong(null)==0,"zero window ignored");
   handler.invoke(null,8L,null);check(view.getField("calls").getLong(null)==0,"wrong context ignored");
   system.getField("onThread").setBoolean(null,false);
   handler.invoke(null,7L,null);check(view.getField("calls").getLong(null)==0,"wrong render thread ignored");
   system.getField("onThread").setBoolean(null,true);
   handler.invoke(null,7L,null);check(view.getField("calls").getLong(null)==1,"real hook reaches real swapFrame method");
   handler.invoke(null,7L,null);check(view.getField("nowFrame").getLong(null)==1,"stalled frame advances through hook");
   view.getField("throwNow").setBoolean(null,true);
   handler.invoke(null,7L,null);check(view.getField("failures").getLong(null)==1,"runtime exception reaches repair handler");
   view.getField("throwNow").setBoolean(null,false);
   handler.invoke(null,7L,null);check(view.getField("calls").getLong(null)==4,"subsequent frame retries after failure");
   check((Long)gate.getMethod("swaps").invoke(null)==4L,"isolated final-swap count");
   Class<?> clockclass=loader.loadClass("com.guardianvillager.ProjectionClock");
   long timestamp=System.currentTimeMillis();
   motionclass.getMethod("place",double.class,double.class,double.class,long.class,long.class).invoke(packet,2.,70.,3.,timestamp,160L);
   netclass.getField("dimension").set(null,"minecraft:overworld");
   handler.invoke(null,7L,null);
   check((Boolean)clockclass.getMethod("enabled").invoke(null),"missing clock restored from authoritative packet");
   Class<?> resilience=loader.loadClass("com.guardianvillager.client.ProjectionResilience");
   check((Long)resilience.getMethod("recoveries").invoke(null)==1L,"clock recovery counted");
   Class<?> continuity=loader.loadClass("com.guardianvillager.client.ProjectionContinuity");
   check((Boolean)continuity.getMethod("keepSession").invoke(null),"world transition retains clock");
   check((Boolean)motionclass.getField("enabled").getBoolean(packet),"world transition retains active packet");
   Object empty=motionclass.getConstructor().newInstance();
   check(continuity.getMethod("select",motionclass).invoke(null,empty)==packet,"new map inactive packet retains prior motion");
   check((Boolean)continuity.getMethod("allowDimension",boolean.class).invoke(null,false),"new map dimension allowed");
   check(!(Boolean)continuity.getMethod("useWorldView",Object.class).invoke(null,new Object()),"new map uses screen anchored view");
   check(continuity.getMethod("viewMatrix",Object.class).invoke(null,new Object())==null,"stale world matrix cleared");
   continuity.getMethod("leaveWorld").invoke(null);
   check((Boolean)continuity.getMethod("carried").invoke(null),"menu projection retained after exit");
   Object newSummon=motionclass.getConstructor().newInstance();
   motionclass.getField("enabled").setBoolean(newSummon,true);
   check(continuity.getMethod("select",motionclass).invoke(null,newSummon)==newSummon,"fresh summon takes ownership");
   check(!(Boolean)continuity.getMethod("carried").invoke(null),"fresh summon returns to world view");
   motionclass.getField("enabled").setBoolean(packet,false);
   continuity.getMethod("select",motionclass).invoke(null,packet);
   clockclass.getMethod("close").invoke(null);
   handler.invoke(null,7L,null);
   check(!(Boolean)clockclass.getMethod("enabled").invoke(null),"explicit recall does not restore clock");
   motionclass.getField("enabled").setBoolean(packet,true);
   continuity.getMethod("select",motionclass).invoke(null,packet);
   clockclass.getMethod("accept",motionclass,String.class,long.class,long.class).invoke(null,packet,"minecraft:overworld",timestamp,System.nanoTime());
   continuity.getMethod("leaveWorld").invoke(null);
   Class<?> control=loader.loadClass("com.guardianvillager.ProjectionControl");
   control.getMethod("requestRecall").invoke(null);
   check(continuity.getMethod("select",motionclass).invoke(null,empty)==empty,"recall in new world accepts disabled packet");
   check(!(Boolean)continuity.getMethod("carried").invoke(null),"recall clears carry mode");
   check(continuity.getMethod("snapshot").invoke(null)==null,"recall clears private snapshot");
   clockclass.getMethod("close").invoke(null);
  }
  // The existing motion sampler/clock still support explicit summon and recall.
  try(URLClassLoader loader=new URLClassLoader(new URL[]{jar.toUri().toURL()},ClassLoader.getPlatformClassLoader())){
   Class<?> motion=loader.loadClass("com.guardianvillager.ProjectionMotion");Object state=motion.getConstructor().newInstance();
   long now=System.currentTimeMillis();motion.getMethod("place",double.class,double.class,double.class,long.class,long.class).invoke(state,1.,64.,2.,now,160L);
   Class<?> clock=loader.loadClass("com.guardianvillager.ProjectionClock");
   check((Boolean)clock.getMethod("accept",motion,String.class,long.class,long.class).invoke(null,state,"minecraft:overworld",now,System.nanoTime()),"summon activates clock");
   try {
    check(clock.getMethod("frame").invoke(null)!=null,"summoned frame available");
    motion.getField("enabled").setBoolean(state,false);
    clock.getMethod("accept",motion,String.class,long.class,long.class).invoke(null,state,"minecraft:overworld",now,System.nanoTime());
    check(clock.getMethod("frame").invoke(null)==null,"explicit recall respected");
   } finally {clock.getMethod("close").invoke(null);}
   check(!(Boolean)clock.getMethod("enabled").invoke(null),"clock stops at cleanup");
  }
  System.out.println("PASS: "+checks+" isolated JVM smoke checks (not an in-game test)");
 }
}
