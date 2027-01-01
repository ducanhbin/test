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
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Exercises actual initial controller against only synthetic module/loader/class metadata and pinned archive bytes. */
public final class LateInitialControllerSmoke implements Opcodes {
 static final String SERVICE="kakiku/pig2mod/xform/MyXformer2", ENTITY="kakiku/pig2mod/entity/Pig2";
 static final String HOOK="com/guardianvillager/combat/LatePig2Hook", PKG="com.guardianvillager.combat";
 static final String OUTER=LateStockReturnBodySmoke.OUTER_DESC;
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] entry(Path path,String entry)throws Exception{try(ZipFile z=new ZipFile(path.toFile());InputStream in=z.getInputStream(z.getEntry(entry))){return in.readAllBytes();}}
 static String sha(Path p)throws Exception{return LateAgentBodyPatchSmoke.sha(Files.readAllBytes(p));}
 static Field field(Class<?> c,String name)throws Exception{Field f=c.getDeclaredField(name);f.setAccessible(true);return f;}
 static ProtectionDomain source(Path p,ClassLoader loader)throws Exception{return new ProtectionDomain(new CodeSource(p.toUri().toURL(),(Certificate[])null),null,loader,null);}
 static final class Ref extends ModuleReference {
  Ref(String name,Path archive,Set<String> packages){super(ModuleDescriptor.newModule(name).packages(packages).build(),archive.toUri());}
  public ModuleReader open(){throw new UnsupportedOperationException("synthetic module metadata only");}
 }
 static ModuleLayer.Controller layer(ClassLoader loader,Ref... refs) {
  Map<String,ModuleReference> map=new HashMap<>();for(Ref r:refs)map.put(r.descriptor().name(),r);
  ModuleFinder f=new ModuleFinder(){public Optional<ModuleReference> find(String n){return Optional.ofNullable(map.get(n));}public Set<ModuleReference> findAll(){return new HashSet<>(map.values());}};
  Configuration config=ModuleLayer.boot().configuration().resolve(f,ModuleFinder.of(),map.keySet());
  ModuleLayer.Controller c=ModuleLayer.defineModules(config,List.of(ModuleLayer.boot()),n->loader);for(Module m:c.layer().modules())controllers.put(m,c);return c;
 }
 // Nonexistent fixtures never open source bytes; ModuleReference URI is tested independently.
 static final class ServiceFixture {
   final cpw.mods.cl.ModuleClassLoader loader;final Module module;Object wrapper;Method method;
   ServiceFixture(Path pig,String loaderName)throws Exception{
    loader=new cpw.mods.cl.ModuleClassLoader(loaderName,ClassLoader.getSystemClassLoader());
    ModuleLayer.Controller c=layer(loader,new Ref("pig2mod",pig,Set.of("kakiku.pig2mod.xform")));
    module=c.layer().findModule("pig2mod").orElseThrow();
   }
   void define(Path pig,byte[] patchedService)throws Exception{
    // Create a synthetic class with the exact service metadata and extracted public wrapper.
    // The private method is a synthetic identity function, never actual Pig2 code.
    MethodNode body=LateAgentBodyPatchSmoke.methods(LateAgentBodyPatchSmoke.read(patchedService)).get("transform"+OUTER);
    ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS|ClassWriter.COMPUTE_FRAMES);w.visit(V17,ACC_PUBLIC,SERVICE,null,"java/lang/Object",null);
    MethodVisitor v=w.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
    v=w.visitMethod(ACC_PRIVATE,"transform","(Ljava/lang/String;[B)[B",null,null);v.visitCode();v.visitVarInsn(ALOAD,2);v.visitInsn(ARETURN);v.visitMaxs(0,0);v.visitEnd();
    body.accept(w);w.visitEnd();
    Class<?> k=loader.defineFixture(SERVICE.replace('/','.'),w.toByteArray(),source(pig,loader));
    check(k.getModule()==module,"synthetic service class not named fixture module");
    // Reflection from synthetic test only; no change to actual game modules.
    cExport(module,k.getPackageName(),LateInitialControllerSmoke.class.getModule());
    wrapper=k.getConstructor().newInstance();method=k.getMethod("transform",Module.class,ClassLoader.class,String.class,Class.class,ProtectionDomain.class,byte[].class);
   }
   byte[] invoke(Module mod,ClassLoader l,String n,Class<?> redef,ProtectionDomain d,byte[] bytes)throws Exception{
     return (byte[])method.invoke(wrapper,mod,l,n,redef,d,bytes);
   }
 }
 static final Map<Module,ModuleLayer.Controller> controllers=new IdentityHashMap<>();
 static void cExport(Module m,String pkg,Module to)throws Exception{ModuleLayer.Controller c=controllers.get(m);check(c!=null,"fixture controller missing");c.addExports(m,pkg,to);}
 static final class GameFixture {
   final cpw.mods.modlauncher.TransformingClassLoader loader;final Module pig,helper;final ModuleLayer.Controller ctrl;
   GameFixture(Path pigFile,Path helpFile,String loaderName,boolean helperPresent,boolean edges)throws Exception{
    loader=new cpw.mods.modlauncher.TransformingClassLoader(loaderName,ClassLoader.getSystemClassLoader());
    List<Ref> refs=new ArrayList<>();refs.add(new Ref("pig2mod",pigFile,Set.of("kakiku.pig2mod.entity")));
    if(helperPresent)refs.add(new Ref("guardianvillager",helpFile,Set.of(PKG)));
    refs.add(new Ref("minecraft",helpFile,Set.of("net.minecraft.client.server","net.minecraft.world.level.storage")));
    ctrl=layer(loader,refs.toArray(Ref[]::new));pig=ctrl.layer().findModule("pig2mod").orElseThrow();helper=ctrl.layer().findModule("guardianvillager").orElse(null);
    if(edges&&helper!=null){ctrl.addReads(pig,helper);ctrl.addExports(helper,PKG,pig);}
   }
   Class<?> define(String internal,Path file)throws Exception{
    ClassWriter w=new ClassWriter(0);w.visit(V17,ACC_PUBLIC,internal,null,"java/lang/Object",null);w.visitEnd();
    return loader.defineFixture(internal.replace('/','.'),w.toByteArray(),source(file,loader));
   }
 }
 static final class Probe {
  final AtomicInteger removes=new AtomicInteger();final Instrumentation inst;final Object state;final ClassFileTransformer tx;
  Probe(Path pig,Path combined,byte[] patchedService,byte[] patchedEntity)throws Exception{
   inst=(Instrumentation)java.lang.reflect.Proxy.newProxyInstance(LateInitialControllerSmoke.class.getClassLoader(),new Class[]{Instrumentation.class},(p,m,a)->{
    if(m.getName().equals("removeTransformer")){removes.incrementAndGet();return true;}
    throw new AssertionError("unexpected instrumentation method: "+m.getName());
   });
   Class<?> c=Class.forName("svbk.agent.Pig2InitialLoad$State");Constructor<?> ctor=c.getDeclaredConstructor(Instrumentation.class,Path.class,Path.class,String.class,byte[].class,byte[].class,StackWalker.class);ctor.setAccessible(true);
   state=ctor.newInstance(inst,pig,combined,sha(combined),patchedService,patchedEntity,StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE));
   AtomicBoolean registered=(AtomicBoolean)field(c,"registered").get(state);registered.set(true);
   tx=(ClassFileTransformer)field(c,"bootstrap").get(state);
   field(Pig2InitialLoad.class,"state").set(null,state);field(Pig2InitialLoad.class,"initial").set(null,null);
  }
  byte[] boot(ServiceFixture s,String n,Class<?> cls,Path file,byte[] bytes)throws Exception{return tx.transform(s.module,s.loader,n,cls,source(file,s.loader),bytes);}
 }
 static void flags(Path pig,Path combined)throws Exception {
   Path tmp=Files.createTempDirectory("svbk-child-flag-fixture");Path stock=tmp.resolve("pig2_agent.jar");
   Files.write(stock,entry(pig,"assets/pig2mod/libs/pig2_agent.jar"));
   String old=System.getProperty("java.io.tmpdir");System.setProperty("java.io.tmpdir",tmp.toString());
   try{
    Method m=Pig2InitialLoad.class.getDeclaredMethod("hasExactChildOptions",List.class,Path.class,String.class);m.setAccessible(true);
    String hash=sha(combined),own="-javaagent:"+combined+"="+hash,other="-javaagent:"+stock;
    java.util.function.Predicate<List<String>> p=a->{try{return Boolean.TRUE.equals(m.invoke(null,a,combined,hash));}catch(Exception e){return false;}};
    check(p.test(List.of("-Xmx4096M",other,own)),"exact child flags denied");
    check(p.test(List.of(other,own,"-javaagent:C:\\unrelated.jar")),"unrelated flag should remain unpropagated");
    for(List<String> bad:List.of(List.of(other),List.of(own),List.of(other,own,own),List.of(other,other,own),List.of(other+"=x",own),List.of(other,own.substring(0,own.length()-1)),List.of(other,own.replace("1.1.30","1.1.27")),List.of(other,own,"-javaagent:C:\\other\\sinhvienbachkhoa-1.1.25.jar=abc"),List.of("-javaagent:"+tmp.resolve(".").resolve(stock.getFileName()),own)))check(!p.test(bad),"invalid child options accepted");
    byte[] corrupted=Files.readAllBytes(stock);corrupted[0]^=1;Files.write(stock,corrupted);check(!p.test(List.of(other,own)),"tampered stock agent accepted");
   }finally{System.setProperty("java.io.tmpdir",old);}
   System.out.println("PASS exact child option guard incl pinned extracted stock agent, duplicate/conflict/wrong hash/path/option/tamper refused");
 }
 static Object server(GameFixture g,Path combined,Path save,boolean lan)throws Exception{
   String resource="net/minecraft/world/level/storage/LevelResource",server="net/minecraft/client/server/IntegratedServer";
   Class<?> rk,sk;
   try{rk=Class.forName(resource.replace('/','.'),false,g.loader);sk=Class.forName(server.replace('/','.'),false,g.loader);}
   catch(ClassNotFoundException absent){
    ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);w.visit(V17,ACC_PUBLIC,resource,null,"java/lang/Object",null);
    w.visitField(ACC_PUBLIC|ACC_STATIC|ACC_FINAL,"f_78182_","L"+resource+";",null,null).visitEnd();
    MethodVisitor v=w.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
    v=w.visitMethod(ACC_STATIC,"<clinit>","()V",null,null);v.visitCode();v.visitTypeInsn(NEW,resource);v.visitInsn(DUP);v.visitMethodInsn(INVOKESPECIAL,resource,"<init>","()V",false);v.visitFieldInsn(PUTSTATIC,resource,"f_78182_","L"+resource+";");v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();w.visitEnd();
    rk=g.loader.defineFixture(resource.replace('/','.'),w.toByteArray(),source(combined,g.loader));
    w=new ClassWriter(ClassWriter.COMPUTE_MAXS);w.visit(V17,ACC_PUBLIC,server,null,"java/lang/Object",null);
    w.visitField(ACC_PUBLIC,"path","Ljava/nio/file/Path;",null,null).visitEnd();w.visitField(ACC_PUBLIC,"lan","Z",null,null).visitEnd();
    v=w.visitMethod(ACC_PUBLIC,"<init>","(Ljava/nio/file/Path;Z)V",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitMethodInsn(INVOKESPECIAL,"java/lang/Object","<init>","()V",false);v.visitVarInsn(ALOAD,0);v.visitVarInsn(ALOAD,1);v.visitFieldInsn(PUTFIELD,server,"path","Ljava/nio/file/Path;");v.visitVarInsn(ALOAD,0);v.visitVarInsn(ILOAD,2);v.visitFieldInsn(PUTFIELD,server,"lan","Z");v.visitInsn(RETURN);v.visitMaxs(0,0);v.visitEnd();
    v=w.visitMethod(ACC_PUBLIC,"m_6992_","()Z",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitFieldInsn(GETFIELD,server,"lan","Z");v.visitInsn(IRETURN);v.visitMaxs(0,0);v.visitEnd();
    v=w.visitMethod(ACC_PUBLIC,"m_129843_","(L"+resource+";)Ljava/nio/file/Path;",null,null);v.visitCode();v.visitVarInsn(ALOAD,0);v.visitFieldInsn(GETFIELD,server,"path","Ljava/nio/file/Path;");v.visitInsn(ARETURN);v.visitMaxs(0,0);v.visitEnd();w.visitEnd();
    sk=g.loader.defineFixture(server.replace('/','.'),w.toByteArray(),source(combined,g.loader));
    g.ctrl.addExports(sk.getModule(),"net.minecraft.client.server",LateInitialControllerSmoke.class.getModule());g.ctrl.addExports(rk.getModule(),"net.minecraft.world.level.storage",LateInitialControllerSmoke.class.getModule());
   }
   return sk.getConstructor(Path.class,boolean.class).newInstance(save,lan);
 }
 static void manager(Probe p,GameFixture g,Class<?> target,Class<?> hook,Path combined)throws Exception{
   String app=System.getenv("SVBK_INITIAL_MANAGER_APPDATA");if(app==null)return;
   Path profile=Path.of(app).resolve(".minecraft/versions/dcmm"),saves=Files.createDirectories(profile.resolve("saves"));
   Path a=Files.createDirectories(saves.resolve("Local A")),b=Files.createDirectories(saves.resolve("Local B")),outside=Files.createDirectories(profile.resolve("outside"));
   // Exact synthetic test JVM only: supply recorded official agent identity and fake Instrumentation
   // which throws on every operation except prior bootstrap removal. Never call premain.
   field(SvbkLateAgent.class,"instrumentation").set(null,p.inst);
   field(SvbkLateAgent.class,"expectedModSha").set(null,sha(combined));
   field(SvbkLateAgent.class,"verifiedCombinedJar").set(null,combined);
   check(SvbkLateAgent.begin(new Object(),target,hook).equals("PREFLIGHT_REFUSED_NOT_EXACT_INTEGRATED_SERVER"),"dedicated/foreign server accepted");
   Object bad=server(g,combined,outside,false),lan=server(g,combined,a,true);
   check(SvbkLateAgent.begin(bad,target,hook).equals("PREFLIGHT_REFUSED_WRONG_LOCAL_SAVE_PATH"),"outside save accepted");
   check(SvbkLateAgent.begin(lan,target,hook).equals("PREFLIGHT_REFUSED_INTEGRATED_SERVER_PUBLISHED_TO_LAN"),"LAN accepted");
   Object first=server(g,combined,a,false),second=server(g,combined,b,false);
   String ready="INITIAL_STOCK_RETURN_PATCHED_CONSUMER_UNVERIFIED";
   check(SvbkLateAgent.begin(first,target,hook).equals(ready),"exact initial save begin failed: "+SvbkLateAgent.status(first));
   check(SvbkLateAgent.status(first).equals(ready)&&SvbkLateAgent.begin(first,target,hook).equals(ready),"existing session status lost");
   check(SvbkLateAgent.begin(second,target,hook).equals("PREFLIGHT_REFUSED_OTHER_ACTIVE_SERVER"),"overlapping local generation accepted");
   SvbkLateAgent.end(second);check(SvbkLateAgent.status(first).equals(ready),"wrong end cleared active session");
   SvbkLateAgent.end(first);check(SvbkLateAgent.status(first).equals("INITIAL_BODY_DORMANT_SESSION_CLOSED"),"initial end attempted restore or no dormant");
   check(SvbkLateAgent.begin(second,target,hook).equals(ready),"new exact local generation did not reuse immutable initial record");
   SvbkLateAgent.end(second);check(SvbkLateAgent.status(second).equals("INITIAL_BODY_DORMANT_SESSION_CLOSED")&&p.removes.get()==1,"initial close caused extra instrumentation");
   System.out.println("PASS actual manager synthetic valid initial record: exact local saves independently armed consumer UNVERIFIED; foreign/LAN/outside/overlap denied, wrong end inert, dormant close/no retransform, second save reentry");
 }
 static void controllers(Path pig,Path combined)throws Exception {
   byte[] outer=entry(pig,SERVICE+".class"),entity=entry(pig,ENTITY+".class"),patchedOuter=Pig2StockReturnBodyPatcher.patch(outer),patchedEntity=Pig2BodyPatcher.patch(entity,entity,null);
   check(patchedOuter!=null&&patchedEntity!=null,"pinned source patch fixture");
   ServiceFixture good=new ServiceFixture(pig,"LAYER SERVICE"); good.define(pig,patchedOuter);
   ServiceFixture wrongName=new ServiceFixture(pig,"LAYER GAME");ServiceFixture wrongModuleSource=new ServiceFixture(combined,"LAYER SERVICE");
   ServiceFixture different=new ServiceFixture(pig,"LAYER SERVICE");different.define(pig,patchedOuter);
   Probe p=new Probe(pig,combined,patchedOuter,patchedEntity);
   check(p.boot(good,"java/lang/Object",null,pig,outer)==null&&p.removes.get()==0,"unrelated CFT consumed");
   check(p.boot(good,SERVICE,Object.class,pig,outer)==null&&p.removes.get()==0,"redefinition consumed");
   check(p.boot(wrongName,SERVICE,null,pig,outer)==null&&p.removes.get()==0,"wrong service loader consumed");
   byte[] changed=p.boot(good,SERVICE,null,pig,outer);check(changed!=null&&Arrays.equals(changed,patchedOuter)&&changed!=patchedOuter&&p.removes.get()==1,"exact service patch/retire");
   check(p.boot(good,SERVICE,null,pig,outer)==null&&p.removes.get()==1,"duplicate service callback");
   Class<?> ownService=good.wrapper.getClass(),otherService=different.wrapper.getClass();
   ProtectionDomain serviceDomain=source(pig,good.loader);
   check(SvbkLateAgent.patchPig2InitialStockReturn(good.module,good.loader,SERVICE,ownService,serviceDomain,outer)==outer,"direct self callback without exact stack accepted");
   check(good.invoke(good.module,good.loader,SERVICE,otherService,serviceDomain,outer)==outer,"foreign redefined class accepted");
   check(good.invoke(good.module,good.loader,SERVICE,null,serviceDomain,outer)==outer,"initial service accepted through self lane");
   check(different.invoke(different.module,different.loader,SERVICE,otherService,source(pig,different.loader),outer)==outer,"wrong caller service accepted");
   check(good.invoke(good.module,good.loader,SERVICE,ownService,source(combined,good.loader),outer)==outer,"wrong self code domain accepted");
   byte[] badStock=outer.clone();badStock[badStock.length-1]^=1;check(good.invoke(good.module,good.loader,SERVICE,ownService,serviceDomain,badStock)==badStock,"modified stock service body changed");
   check(good.invoke(good.module,good.loader,SERVICE,ownService,serviceDomain,null)==null,"null self stock changed");
   byte[] selfResult=good.invoke(good.module,good.loader,SERVICE,ownService,serviceDomain,outer);
   boolean sameSource=SvbkLateAgent.agentMemberMatches(SvbkLateAgent.class,combined);
   if(sameSource){check(selfResult!=null&&selfResult!=outer&&selfResult!=patchedOuter&&Arrays.equals(selfResult,patchedOuter),"exact own self recovery did not preserve wrapper clone");check(good.invoke(good.module,good.loader,SERVICE,ownService,serviceDomain,outer)==outer,"second self recovery unexpectedly patched");System.out.println("PASS self recovery exact actual caller/own Class/source stock once, duplicate/alias/direct/invalid preserved identical stock");}
   else check(selfResult==outer,"unverified system agent source permitted self branch");
   GameFixture g=new GameFixture(pig,combined,"TRANSFORMER",true,true);
   ProtectionDomain pd=source(pig,g.loader);
   check(SvbkLateAgent.patchPig2InitialStockReturn(g.pig,g.loader,ENTITY,null,pd,entity)==entity,"direct helper without exact stack caller accepted");
   check(different.invoke(g.pig,g.loader,ENTITY,null,pd,entity)==entity,"different same-name service instance accepted");
   check(good.invoke(g.pig,g.loader,"net/other",null,pd,entity)==entity,"unrelated class modified");
   check(good.invoke(g.pig,g.loader,ENTITY,Object.class,pd,entity)==entity,"redefined entity modified");
   check(good.invoke(g.pig,g.loader,ENTITY,null,pd,null)==null,"null stock modified");
   check(good.invoke(g.pig,g.loader,ENTITY,null,source(combined,g.loader),entity)==entity,"wrong target domain accepted");
   byte[] corrupt=entity.clone();corrupt[corrupt.length-1]^=1;check(good.invoke(g.pig,g.loader,ENTITY,null,pd,corrupt)==corrupt,"mutated stock changed");
   GameFixture noEdge=new GameFixture(pig,combined,"TRANSFORMER",true,false);
   check(good.invoke(noEdge.pig,noEdge.loader,ENTITY,null,source(pig,noEdge.loader),entity)==entity,"no module read/export accepted");
   noEdge.ctrl.addReads(noEdge.pig,noEdge.helper);check(good.invoke(noEdge.pig,noEdge.loader,ENTITY,null,source(pig,noEdge.loader),entity)==entity,"missing export accepted");
   GameFixture wrongHelper=new GameFixture(pig,pig,"TRANSFORMER",true,true);
   check(good.invoke(wrongHelper.pig,wrongHelper.loader,ENTITY,null,source(pig,wrongHelper.loader),entity)==entity,"wrong helper module source accepted");
   GameFixture missing=new GameFixture(pig,combined,"TRANSFORMER",false,false);
   check(good.invoke(missing.pig,missing.loader,ENTITY,null,source(pig,missing.loader),entity)==entity,"missing helper accepted");
   GameFixture wrongLoader=new GameFixture(pig,combined,"LAYER GAME",true,true);
   check(good.invoke(wrongLoader.pig,wrongLoader.loader,ENTITY,null,source(pig,wrongLoader.loader),entity)==entity,"wrong game loader accepted");
   byte[] result=good.invoke(g.pig,g.loader,ENTITY,null,pd,entity);
   check(result!=null&&result!=entity&&result!=patchedEntity&&Arrays.equals(result,patchedEntity),"valid exact stock-return did not return verified clone");
   check(good.invoke(g.pig,g.loader,ENTITY,null,pd,entity)==entity,"duplicate target returned patch");
   Class<?> target=g.define(ENTITY,pig),hook=g.define(HOOK,combined);check(Pig2InitialLoad.matchesInitial(target,hook,combined),"record failed actual exact synthetic target/hook identity");
   check(!Pig2InitialLoad.matchesInitial(target,hook,pig)&&!Pig2InitialLoad.matchesInitial(Object.class,hook,combined),"record accepted wrong classes/source");
   Pig2InitialLoad.clearBootstrap();check(Pig2InitialLoad.matchesInitial(target,hook,combined),"clear discarded confirmed initial record");manager(p,g,target,hook,combined);
   Probe wrongSource=new Probe(pig,combined,patchedOuter,patchedEntity);check(wrongSource.boot(good,SERVICE,null,combined,outer)==null&&wrongSource.removes.get()==1,"wrong CFT domain not terminal");
   Probe wrongRef=new Probe(pig,combined,patchedOuter,patchedEntity);check(wrongRef.boot(wrongModuleSource,SERVICE,null,pig,outer)==null&&wrongRef.removes.get()==1,"wrong CFT module source not terminal");
   Probe wrongBytes=new Probe(pig,combined,patchedOuter,patchedEntity);byte[] bad=outer.clone();bad[bad.length-1]^=1;check(wrongBytes.boot(good,SERVICE,null,pig,bad)==null&&wrongBytes.removes.get()==1,"wrong raw CFT bytes not terminal");
   Probe closed=new Probe(pig,combined,patchedOuter,patchedEntity);check(closed.boot(good,SERVICE,null,pig,outer)!=null,"close fixture boot");Pig2InitialLoad.clearBootstrap();check(good.invoke(good.module,good.loader,SERVICE,ownService,serviceDomain,outer)==outer,"closed self lane remains active");
   Probe canceled=new Probe(pig,combined,patchedOuter,patchedEntity);Pig2InitialLoad.clearBootstrap();check(canceled.removes.get()==1&&canceled.boot(good,SERVICE,null,pig,outer)==null,"clear early CFT not inert");
   System.out.println("PASS actual initial controller synthetic SERVICE+GAME layers: exact one-shot service pin, same caller stack/module/loader/source, exact stock identity on every denied path, module read+export before bytes, sole patched clone and exact identity record; no target CFT/retransform/edges from production");
 }
 public static void main(String[] argv)throws Exception{
   Path pig=Path.of(argv[0]).toRealPath(),combined=Path.of(argv[1]).toRealPath();
   check(sha(pig).equals(LateAgentBodyPatchSmoke.JAR_SHA),"original JAR pin");flags(pig,combined);controllers(pig,combined);check(sha(pig).equals(LateAgentBodyPatchSmoke.JAR_SHA),"original JAR changed");
 }
}
