package svbk.agent;
import java.io.*;
import java.lang.instrument.*;
import java.lang.module.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.jar.*;
import org.objectweb.asm.*;

/** Exercise actual one-shot callback with synthetic named module/loader metadata and real original bytes, no target class definition. */
public final class LateRelaunchTransformerSmoke {
 static final String TARGET="kakiku/pig2mod/xform/MyCheckB";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static final class Fixture {
   final cpw.mods.cl.ModuleClassLoader loader;final Module module;
   Fixture(Path tmp,String moduleName,String loaderName)throws Exception{
    Path f=tmp.resolve(moduleName+"-fixture.jar");Manifest manifest=new Manifest();manifest.getMainAttributes().putValue("Manifest-Version","1.0");manifest.getMainAttributes().putValue("Automatic-Module-Name",moduleName);
    // Module metadata only. No real Pig2 class in fixture.
    ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"synthetic/pig2/Placeholder",null,"java/lang/Object",null);w.visitEnd();
    try(JarOutputStream z=new JarOutputStream(Files.newOutputStream(f),manifest)){z.putNextEntry(new JarEntry("synthetic/pig2/Placeholder.class"));z.write(w.toByteArray());z.closeEntry();}
    ModuleFinder finder=ModuleFinder.of(f);Configuration cfg=ModuleLayer.boot().configuration().resolve(finder,ModuleFinder.of(),Set.of(moduleName));
    loader=new cpw.mods.cl.ModuleClassLoader(loaderName,ClassLoader.getSystemClassLoader());ModuleLayer layer=ModuleLayer.defineModules(cfg,List.of(ModuleLayer.boot()),name->loader).layer();module=layer.findModule(moduleName).orElseThrow();check(module.getClassLoader()==loader,"fixture loader identity");
   }
 }
 static final class Probe {
   final AtomicInteger removes=new AtomicInteger();final Object obj;final Method transform,cancel;
   Probe(Path original,String authorized)throws Exception {
     Instrumentation fake=(Instrumentation)java.lang.reflect.Proxy.newProxyInstance(LateRelaunchTransformerSmoke.class.getClassLoader(),new Class[]{Instrumentation.class},(proxy,method,args)->{if(method.getName().equals("removeTransformer")){removes.incrementAndGet();return true;}throw new AssertionError("unexpected instrumentation method "+method.getName());});
     Class<?> c=Class.forName("svbk.agent.Pig2RelaunchPropagation$EarlyTransformer");
     Constructor<?> ctor=c.getDeclaredConstructor(Instrumentation.class,Path.class,String.class);ctor.setAccessible(true);obj=ctor.newInstance(fake,original,authorized);
     transform=c.getDeclaredMethod("transform",Module.class,ClassLoader.class,String.class,Class.class,ProtectionDomain.class,byte[].class);transform.setAccessible(true);
     cancel=c.getDeclaredMethod("cancelIfUnclaimed",String.class);cancel.setAccessible(true);
   }
   byte[] invoke(Module m,ClassLoader l,String n,Class<?> redef,ProtectionDomain d,byte[] b)throws Exception{return(byte[])transform.invoke(obj,m,l,n,redef,d,b);}
 }
 static ProtectionDomain domain(Path path,ClassLoader loader)throws Exception{return new ProtectionDomain(new CodeSource(path.toUri().toURL(),(Certificate[])null),null,loader,null);}
 public static void main(String[] args)throws Exception{
  check(args.length==1,"usage: LateRelaunchTransformerSmoke original-Pig2.jar");
  Path original=Path.of(args[0]).toRealPath();byte[] bytes;try(JarFile z=new JarFile(original.toFile());InputStream in=z.getInputStream(z.getJarEntry(TARGET+".class"))){bytes=in.readAllBytes();}
  Path temp=Files.createTempDirectory("svbk-relaunch-transformer-fixture");
  Path optsDir=Files.createDirectories(temp.resolve(".minecraft/versions/dcmm/mods"));Path fakeJar=optsDir.resolve("sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar");Files.write(fakeJar,new byte[]{1});
  String token="-javaagent:"+fakeJar+"="+"A".repeat(64);
  Fixture good=new Fixture(temp,"pig2mod","LAYER SERVICE"),wrong=new Fixture(temp,"testwrong","LAYER GAME");ProtectionDomain source=domain(original,good.loader);
  Probe p=new Probe(original,token);
  check(p.invoke(good.module,good.loader,"java/lang/ProcessBuilder",null,source,bytes)==null&&p.removes.get()==0,"JDK unrelated class must not consume one-shot");
  check(p.invoke(good.module,good.loader,TARGET,Object.class,source,bytes)==null&&p.removes.get()==0,"retransform refused");
  check(p.invoke(wrong.module,wrong.loader,TARGET,null,source,bytes)==null&&p.removes.get()==0,"wrong module/load name refused");
  check(p.invoke(good.module,wrong.loader,TARGET,null,source,bytes)==null&&p.removes.get()==0,"module loader mismatch refused");
  byte[] patched=p.invoke(good.module,good.loader,TARGET,null,source,bytes);check(patched!=null&&!Arrays.equals(bytes,patched)&&p.removes.get()==1,"exact matching metadata and pinned bytes did not patch/retire once");
  check(p.invoke(good.module,good.loader,TARGET,null,source,bytes)==null&&p.removes.get()==1,"later callback not inert");
  Probe wrongSource=new Probe(original,token);check(wrongSource.invoke(good.module,good.loader,TARGET,null,domain(fakeJar,good.loader),bytes)==null&&wrongSource.removes.get()==1,"wrong code source not refused/retired");
  Probe wrongBytes=new Probe(original,token);byte[] changed=bytes.clone();changed[changed.length-1]^=1;check(wrongBytes.invoke(good.module,good.loader,TARGET,null,source,changed)==null&&wrongBytes.removes.get()==1,"wrong bytes not refused/retired");
  Probe canceled=new Probe(original,token);canceled.cancel.invoke(canceled.obj,"SYNTHETIC_TIMEOUT");check(canceled.removes.get()==1&&canceled.invoke(good.module,good.loader,TARGET,null,source,bytes)==null,"cancel not inert");
  check(LateAgentBodyPatchSmoke.sha(Files.readAllBytes(original)).equals(LateAgentBodyPatchSmoke.JAR_SHA),"original jar hash changed");
  System.out.println("PASS synthetic actual EarlyTransformer: only one exact initial class/module/loader/source/pinned bytes; wrong names/redefine/loader not consumed, wrong source/bytes terminal, cancel/duplicate inert; no instrumentation/game used");
 }
}