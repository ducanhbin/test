package svbk.agent;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Read-only exact combined JAR contract; no class initialization or premain. */
public final class LateCombinedJarContractSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static String sha(byte[] b)throws Exception{return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static byte[] read(JarFile z,String n)throws IOException{JarEntry e=z.getJarEntry(n);check(e!=null,"missing "+n);try(InputStream in=z.getInputStream(e)){return in.readAllBytes();}}
 static final Set<String> forbiddenOwners=Set.of("sun/misc/Unsafe","jdk/internal/misc/Unsafe","com/sun/tools/attach/VirtualMachine","java/lang/Runtime");
 static final Set<String> forbiddenMethods=Set.of("java/lang/instrument/Instrumentation.getAllLoadedClasses","java/lang/instrument/Instrumentation.redefineClasses","java/lang/instrument/Instrumentation.appendToBootstrapClassLoaderSearch","java/lang/instrument/Instrumentation.appendToSystemClassLoaderSearch","java/lang/System.load","java/lang/System.loadLibrary");
 static boolean gameLink(String s){return s!=null&&(s.contains("com/guardianvillager/")||s.contains("net/minecraft/")||s.contains("kakiku/pig2mod/")||s.contains("net/minecraftforge/"));}
 static boolean agentLink(String s){return s!=null&&s.contains("svbk/agent/");}
 static void checkDirectLink(ClassNode c,boolean agent) {
  java.util.function.Predicate<String> bad=agent?LateCombinedJarContractSmoke::gameLink:LateCombinedJarContractSmoke::agentLink;
  check(!bad.test(c.superName)&&c.interfaces.stream().noneMatch(bad),"cross-loader parent/interface "+c.name);
  for(FieldNode f:c.fields)check(!bad.test(f.desc),"cross-loader field signature "+c.name+"."+f.name);
  for(MethodNode m:c.methods){
   check(!bad.test(m.desc),"cross-loader method signature "+c.name+"."+m.name);
   for(AbstractInsnNode i:m.instructions){
    if(i instanceof MethodInsnNode x)check(!bad.test(x.owner)&&!bad.test(x.desc),"direct cross-loader invocation "+c.name+"."+m.name+" -> "+x.owner+"."+x.name);
    else if(i instanceof FieldInsnNode x)check(!bad.test(x.owner)&&!bad.test(x.desc),"direct cross-loader field "+c.name+"."+m.name);
    else if(i instanceof TypeInsnNode x)check(!bad.test(x.desc),"direct cross-loader type instruction "+c.name+"."+m.name);
    else if(i instanceof LdcInsnNode x&&x.cst instanceof Type t)check(!bad.test(t.getDescriptor()),"direct cross-loader class literal");
   }
  }
 }
 static Map<String,String> content(Path p)throws Exception {
  Map<String,String> out=new TreeMap<>();try(JarFile z=new JarFile(p.toFile())){for(JarEntry e:Collections.list(z.entries()))if(!e.isDirectory()){check(out.put(e.getName(),sha(read(z,e.getName())))==null,"duplicate payload "+e.getName());}}return out;
 }
 static void compareUnion(Path combined,Path mod,Path agent)throws Exception {
   Map<String,String> actual=content(combined),m=content(mod),a=content(agent);
   actual.remove("META-INF/MANIFEST.MF");m.remove("META-INF/MANIFEST.MF");a.remove("META-INF/MANIFEST.MF");
   Map<String,String> wanted=new TreeMap<>(m);
   for(var e:a.entrySet()){String prior=wanted.putIfAbsent(e.getKey(),e.getValue());check(prior==null||prior.equals(e.getValue()),"conflicting baseline resource "+e.getKey());}
   if(!wanted.equals(actual)){Set<String> missing=new TreeSet<>(wanted.keySet());missing.removeAll(actual.keySet());Set<String> extra=new TreeSet<>(actual.keySet());extra.removeAll(wanted.keySet());List<String> changed=wanted.keySet().stream().filter(actual::containsKey).filter(k->!wanted.get(k).equals(actual.get(k))).toList();throw new AssertionError("entry union mismatch missing="+missing+" extra="+extra+" changed="+changed);}
   System.out.println("PASS exact combined archive entry union of mod baseline plus shaded agent; only manifest merged ("+actual.size()+" non-manifest payloads)");
 }
 static String relocate(String s){return s.replace("org/objectweb/asm","svbk/agent/shaded/asm").replace("org.objectweb.asm","svbk.agent.shaded.asm");}
 static byte[] relocatedClass(byte[] input)throws IOException{
   ByteArrayOutputStream result=new ByteArrayOutputStream(input.length+256);
   try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(input));DataOutputStream out=new DataOutputStream(result)){
     check(in.readInt()==0xCAFEBABE,"invalid classfile");out.writeInt(0xCAFEBABE);out.write(in.readNBytes(4));int count=in.readUnsignedShort();out.writeShort(count);
     for(int slot=1;slot<count;slot++){
       int tag=in.readUnsignedByte();out.writeByte(tag);
       if(tag==1){out.writeUTF(relocate(in.readUTF()));continue;}
       int bytes=switch(tag){case 3,4,9,10,11,12,17,18->4;case 5,6->8;case 7,8,16,19,20->2;case 15->3;default->throw new IOException("unknown tag "+tag);};
       byte[] data=in.readNBytes(bytes);if(data.length!=bytes)throw new IOException("truncated constant pool");out.write(data);if(tag==5||tag==6)slot++;
     }
     out.write(in.readAllBytes());out.flush();
   }return result.toByteArray();
 }
 static void addExpected(Map<String,String> wanted,String n,byte[] bytes)throws Exception{check(wanted.putIfAbsent(n,sha(bytes))==null,"unexpected entry collision "+n);}
 static void compareBuild(Path combined,Path base,Path compiled,Path[] asm,Path license)throws Exception{
   Map<String,String> actual=content(combined),wanted=content(base);actual.remove("META-INF/MANIFEST.MF");wanted.remove("META-INF/MANIFEST.MF");
   try(var walk=Files.walk(compiled)){for(Path f:walk.filter(Files::isRegularFile).toList()){
      String n=compiled.relativize(f).toString().replace('\\','/');check(n.startsWith("svbk/agent/")&&n.endsWith(".class"),"unexpected compiled agent file "+n);addExpected(wanted,n,relocatedClass(Files.readAllBytes(f)));
   }}
   for(Path lib:asm)try(JarFile z=new JarFile(lib.toFile())){for(JarEntry e:Collections.list(z.entries()))if(!e.isDirectory()){String n=e.getName();if(n.startsWith("org/objectweb/asm/")&&n.endsWith(".class"))addExpected(wanted,relocate(n),relocatedClass(read(z,n)));else if(n.toUpperCase(Locale.ROOT).contains("LICENSE")||n.toUpperCase(Locale.ROOT).contains("NOTICE"))addExpected(wanted,"META-INF/licenses/"+lib.getFileName()+"-"+n.substring(n.lastIndexOf('/')+1),read(z,n));}}
   addExpected(wanted,"META-INF/licenses/ASM-LICENSE.txt",Files.readAllBytes(license));
   if(!wanted.equals(actual)){Set<String> missing=new TreeSet<>(wanted.keySet());missing.removeAll(actual.keySet());Set<String> extra=new TreeSet<>(actual.keySet());extra.removeAll(wanted.keySet());List<String> changed=wanted.keySet().stream().filter(actual::containsKey).filter(k->!wanted.get(k).equals(actual.get(k))).toList();throw new AssertionError("exact payload union mismatch missing="+missing+" extra="+extra+" changed="+changed);}
   try(JarFile b=new JarFile(base.toFile());JarFile c=new JarFile(combined.toFile())){
    Manifest bm=b.getManifest(),cm=c.getManifest();Attributes expected=new Attributes(bm.getMainAttributes());expected.putValue("Premain-Class","svbk.agent.SvbkLateAgent");expected.putValue("Can-Retransform-Classes","true");expected.putValue("Can-Redefine-Classes","false");check(expected.equals(cm.getMainAttributes())&&bm.getEntries().equals(cm.getEntries()),"base manifest altered beyond three agent fields");
   }
   System.out.println("PASS exact every-byte payload union: base mod + relocated compiled agent + relocated 3 ASM libs + licenses, only 3 added manifest roles ("+actual.size()+" payloads)");
 }
 public static void main(String[] args)throws Exception{
   check(args.length==1||args.length==3||args.length==7,"usage: combined.jar [mod-baseline.jar agent-baseline.jar | base.jar compiled asm asm-tree asm-analysis license]");
   Path p=Path.of(args[0]).toRealPath();Set<String> names=new HashSet<>(),transformers=new HashSet<>();int own=0,shaded=0,mods=0;Map<String,Integer> sensitive=new TreeMap<>();
   try(JarFile z=new JarFile(p.toFile())){
    Manifest m=z.getManifest();check(m!=null,"manifest absent");Attributes at=m.getMainAttributes();
    check("svbk.agent.SvbkLateAgent".equals(at.getValue("Premain-Class")),"premain");
    check("com.guardianvillager.bootstrap.StandaloneBootstrap".equals(at.getValue("Main-Class")),"main class lost");
    check("guardianvillager.mixins.json".equals(at.getValue("MixinConfigs")),"mixin config manifest");
    check(at.getValue("Implementation-Version").contains("1.1.30"),"version");
    check("true".equalsIgnoreCase(at.getValue("Can-Retransform-Classes")),"retransform flag");
    check("false".equalsIgnoreCase(at.getValue("Can-Redefine-Classes")),"explicit redefine disabled required");
    for(String n:List.of("Agent-Class","Launcher-Agent-Class","Boot-Class-Path","Class-Path","Can-Set-Native-Method-Prefix"))check(at.getValue(n)==null,"unexpected manifest attribute "+n);
    check(new String(read(z,"META-INF/mods.toml"),java.nio.charset.StandardCharsets.UTF_8).contains("1.1.30"),"Forge version");
    String mixins=new String(read(z,"guardianvillager.mixins.json"),java.nio.charset.StandardCharsets.UTF_8);check(mixins.contains("QaSwordSpawnMixin")&&!mixins.contains("ScopedPig2EndMixin"),"mixin config");
    for(JarEntry e:Collections.list(z.entries())){
      String n=e.getName();check(names.add(n),"duplicate archive entry "+n);if(e.isDirectory())continue;
      check(!n.equals("META-INF/services/cpw.mods.modlauncher.api.ITransformationService")&&!n.equals("META-INF/services/cpw.mods.modlauncher.serviceapi.ILaunchPluginService")&&!n.equals("META-INF/coremods.json"),"unexpected auto transformation service "+n);check(!n.startsWith("kakiku/")&&!n.startsWith("net/minecraft/")&&!n.startsWith("org/objectweb/asm/")&&!n.endsWith("Smoke.class"),"game/unaltered ASM/test embedded "+n);
      String lower=n.toLowerCase(Locale.ROOT);
      if(lower.endsWith(".dll")||lower.endsWith(".so")||lower.endsWith(".dylib")||lower.endsWith(".exe"))check(n.startsWith("native/"),"unexpected native outside original mod asset namespace "+n);
      if(n.startsWith("svbk/agent/shaded/asm/")&&n.endsWith(".class")){shaded++;continue;}
      if(!n.endsWith(".class"))continue;
      boolean isAgent=n.startsWith("svbk/agent/"),isMod=n.startsWith("com/guardianvillager/");check(isAgent||isMod,"unexpected executable class "+n);
      ClassNode c=new ClassNode();new ClassReader(read(z,n)).accept(c,0);
      checkDirectLink(c,isAgent);
      if(!isAgent){mods++;continue;}own++;
      if(c.interfaces.contains("java/lang/instrument/ClassFileTransformer"))transformers.add(c.name);
      for(MethodNode method:c.methods){
       check((method.access&Opcodes.ACC_NATIVE)==0,"native agent method "+c.name+"."+method.name);
       for(AbstractInsnNode i:method.instructions)if(i instanceof MethodInsnNode x){
        check(!forbiddenOwners.contains(x.owner)&&!forbiddenMethods.contains(x.owner+"."+x.name),"forbidden agent call "+x.owner+"."+x.name);
        if(x.owner.equals("java/lang/instrument/Instrumentation")&&(x.name.equals("addTransformer")||x.name.equals("removeTransformer")||x.name.equals("retransformClasses")||x.name.equals("redefineModule")))sensitive.merge(x.name,1,Integer::sum);
        if(x.owner.equals("java/lang/ProcessBuilder")&&x.name.equals("start"))check(c.name.equals("svbk/agent/AgentCompanion"),"process creation outside companion");if(c.name.startsWith("svbk/agent/Pig2Relaunch"))check(!x.owner.equals("java/lang/ProcessBuilder")&&!(x.owner.equals("java/lang/System")&&(x.name.equals("setProperty")||x.name.equals("clearProperty")||x.name.equals("setProperties")))&&!(x.owner.equals("java/lang/instrument/Instrumentation")&&x.name.equals("retransformClasses")),"early propagation touches process/global property/retransform");if(c.name.startsWith("svbk/agent/Pig2InitialLoad")||c.name.startsWith("svbk/agent/Pig2StockReturnBodyPatcher")){check(!x.owner.equals("java/lang/ProcessBuilder")&&!(x.owner.equals("java/lang/System")&&(x.name.equals("setProperty")||x.name.equals("clearProperty")||x.name.equals("setProperties")))&&!(x.owner.equals("java/lang/instrument/Instrumentation")&&(x.name.equals("retransformClasses")||x.name.equals("redefineModule"))),"initial stock controller changes process/global/module/retransform");}if(x.owner.equals("java/lang/instrument/Instrumentation")&&x.name.equals("addTransformer")){AbstractInsnNode prev=x.getPrevious();while(prev!=null&&prev.getOpcode()<0)prev=prev.getPrevious();check(prev!=null&&prev.getOpcode()==((c.name.equals("svbk/agent/Pig2RelaunchPropagation")||c.name.equals("svbk/agent/Pig2InitialLoad"))?Opcodes.ICONST_0:Opcodes.ICONST_1),"wrong early/late transformer retransform registration");}
       }
      }
    }
    for(String n:List.of("SvbkLateAgent","SvbkLateAgent$ExactTransformer","AgentCompanion","Pig2BodyPatcher","Pig2RelaunchPropagation","Pig2RelaunchBodyPatcher","Pig2InitialLoad","Pig2InitialLoad$Bootstrap","Pig2StockReturnBodyPatcher"))check(names.contains("svbk/agent/"+n+".class"),"missing "+n);
    for(String n:List.of("QaSwordScope","QaSwordGate","QaSwordTypeData","AutoSwordAttack","AutoSwordQueue","RecoveryLedger","LatePig2Hook","LatePig2Bridge","ScopedPig2End","ScopedPig2Callback"))check(names.contains("com/guardianvillager/combat/"+n+".class"),"missing mod "+n);
    check(transformers.equals(Set.of("svbk/agent/SvbkLateAgent$ExactTransformer","svbk/agent/Pig2RelaunchPropagation$EarlyTransformer","svbk/agent/Pig2InitialLoad$Bootstrap")),"unexpected transformer implementations "+transformers);
    check(shaded>0&&own>=4&&mods>60,"missing mod or agent classes");
    check(sensitive.getOrDefault("addTransformer",0)==3&&sensitive.getOrDefault("removeTransformer",0)==3&&sensitive.getOrDefault("retransformClasses",0)==2,"unexpected instrumentation call sites "+sensitive);
    System.out.println("PASS combined JAR manifest dual Main/Premain, "+mods+" mod, "+own+" agent, "+shaded+" shaded ASM classes, isolated direct links, three exact transformers, no embedded game/test/unexpected native classes");
   }
   if(args.length==3)compareUnion(p,Path.of(args[1]),Path.of(args[2]));if(args.length==7)compareBuild(p,Path.of(args[1]),Path.of(args[2]),new Path[]{Path.of(args[3]),Path.of(args[4]),Path.of(args[5])},Path.of(args[6]));
   System.out.println("Combined SHA256 "+sha(Files.readAllBytes(p)));
 }
}