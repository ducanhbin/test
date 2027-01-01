package svbk.agent;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class LateAgentJarContractSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] read(JarFile z,String n)throws IOException{JarEntry e=z.getJarEntry(n);check(e!=null,"missing "+n);try(InputStream in=z.getInputStream(e)){return in.readAllBytes();}}
 static final Set<String> forbiddenOwners=Set.of("sun/misc/Unsafe","jdk/internal/misc/Unsafe","com/sun/tools/attach/VirtualMachine","java/lang/Runtime");
 static final Set<String> forbiddenMethods=Set.of("java/lang/instrument/Instrumentation.getAllLoadedClasses","java/lang/instrument/Instrumentation.redefineClasses","java/lang/instrument/Instrumentation.appendToBootstrapClassLoaderSearch","java/lang/instrument/Instrumentation.appendToSystemClassLoaderSearch","java/lang/System.load","java/lang/System.loadLibrary");
 public static void main(String[] args)throws Exception{
  check(args.length==1,"usage: LateAgentJarContractSmoke agent.jar");Path p=Path.of(args[0]);
  try(JarFile z=new JarFile(p.toFile())){
   Manifest m=z.getManifest();check(m!=null,"manifest absent");Attributes at=m.getMainAttributes();
   check("svbk.agent.SvbkLateAgent".equals(at.getValue("Premain-Class")),"premain class");
   check("true".equalsIgnoreCase(at.getValue("Can-Retransform-Classes")),"retransform flag");
   for(String n:List.of("Agent-Class","Launcher-Agent-Class","Boot-Class-Path","Class-Path","Can-Set-Native-Method-Prefix"))check(at.getValue(n)==null,"unexpected manifest attribute "+n);
   check(!"true".equalsIgnoreCase(at.getValue("Can-Redefine-Classes")),"unexpected general redefine privilege");
   Set<String> names=new HashSet<>();int own=0,shaded=0;Set<String> transformers=new HashSet<>();Map<String,Integer> sensitive=new TreeMap<>();
   for(JarEntry e:Collections.list(z.entries())){
    String n=e.getName();check(names.add(n),"duplicate archive entry "+n);if(e.isDirectory())continue;
    String lower=n.toLowerCase(Locale.ROOT);
    check(!lower.endsWith(".dll")&&!lower.endsWith(".so")&&!lower.endsWith(".dylib")&&!lower.endsWith(".exe"),"embedded native/exe "+n);
    check(!n.startsWith("kakiku/")&&!n.startsWith("net/minecraft/")&&!n.startsWith("org/objectweb/asm/"),"bundled game or unshaded class "+n);
    if(n.startsWith("svbk/agent/shaded/asm/")&&n.endsWith(".class")){shaded++;continue;}
    if(!n.endsWith(".class"))continue;check(n.startsWith("svbk/agent/"),"unknown executable class "+n);own++;
    ClassNode c=new ClassNode();new ClassReader(read(z,n)).accept(c,0);
    if(c.interfaces.contains("java/lang/instrument/ClassFileTransformer"))transformers.add(c.name);
    for(MethodNode method:c.methods){
      check((method.access&Opcodes.ACC_NATIVE)==0,"native agent method "+c.name+"."+method.name);
      for(AbstractInsnNode i:method.instructions){
       if(i instanceof MethodInsnNode x){
        check(!forbiddenOwners.contains(x.owner)&&!forbiddenMethods.contains(x.owner+"."+x.name),"forbidden agent call "+x.owner+"."+x.name);
        if(x.owner.equals("java/lang/instrument/Instrumentation")&&(x.name.equals("addTransformer")||x.name.equals("removeTransformer")||x.name.equals("retransformClasses")||x.name.equals("redefineModule")))sensitive.merge(x.name,1,Integer::sum);
        if(x.owner.equals("java/lang/ProcessBuilder")&&x.name.equals("start"))check(c.name.equals("svbk/agent/AgentCompanion"),"process creation outside companion");
       }
      }
    }
   }
   for(String n:List.of("SvbkLateAgent","SvbkLateAgent$ExactTransformer","AgentCompanion","Pig2BodyPatcher"))check(names.contains("svbk/agent/"+n+".class"),"missing "+n);
   check(transformers.equals(Set.of("svbk/agent/SvbkLateAgent$ExactTransformer")),"unexpected transformer implementations "+transformers);
   check(shaded>0&&own>=4,"shaded/package classes missing");
   check(sensitive.getOrDefault("addTransformer",0)==1&&sensitive.getOrDefault("removeTransformer",0)==1&&sensitive.getOrDefault("retransformClasses",0)==2,"unexpected instrumentation call sites "+sensitive);
   System.out.println("PASS agent archive contract: premain-only, retransform-only flag, exact sole transformer, "+own+" app classes, "+shaded+" relocated ASM classes, no game/native/attach/global redefine, sensitive sites="+sensitive);
  }
  System.out.println("Agent SHA256 "+HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p))));
 }
}