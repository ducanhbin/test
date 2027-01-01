package svbk.agent;
import java.io.*;
import java.lang.reflect.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;
import org.objectweb.asm.*;

/** Synthetic parameter/transformer gating and pure companion checks only. Never calls premain/startVerified. */
public final class LateAgentGuardSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static String sha(byte[] b)throws Exception{return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static void rejectArchive(byte[] b,String sha,String why)throws Exception{try{AgentCompanion.verifyArchive(b,sha);throw new AssertionError(why);}catch(IOException expected){}}
 static byte[] tamper(byte[] archive,String match,boolean omit)throws IOException{
   ByteArrayOutputStream buffer=new ByteArrayOutputStream();
   try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(archive));ZipOutputStream out=new ZipOutputStream(buffer)){
    for(ZipEntry e;(e=in.getNextEntry())!=null;){byte[] data=in.readAllBytes();if(e.getName().equals(match)){if(omit)continue;data[0]^=1;}ZipEntry next=new ZipEntry(e.getName());out.putNextEntry(next);out.write(data);out.closeEntry();}
   }return buffer.toByteArray();
 }
 static final class FixtureLoader extends ClassLoader {
   FixtureLoader(){super(LateAgentGuardSmoke.class.getClassLoader());}
   Class<?> dummy(){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"kakiku/pig2mod/entity/Pig2",null,"java/lang/Object",null);w.visitEnd();byte[] b=w.toByteArray();return defineClass("kakiku.pig2mod.entity.Pig2",b,0,b.length);}
 }
 static byte[] call(Method m,Object t,Module module,ClassLoader loader,String name,Class<?> cls,byte[] b)throws Exception{
   return (byte[])m.invoke(t,module,loader,name,cls,null,b);
 }
 static void transformer(byte[] original)throws Exception{
   FixtureLoader loader=new FixtureLoader();Class<?> target=loader.dummy();Module module=target.getModule();
   Class<?> t=Class.forName("svbk.agent.SvbkLateAgent$ExactTransformer");
   Constructor<?> ctor=t.getDeclaredConstructor(Class.class,ClassLoader.class,Module.class,byte[].class);ctor.setAccessible(true);
   Object transformer=ctor.newInstance(target,loader,module,original);
   Method arm=t.getDeclaredMethod("arm"),disarm=t.getDeclaredMethod("disarm");arm.setAccessible(true);disarm.setAccessible(true);
   Method tx=t.getDeclaredMethod("transform",Module.class,ClassLoader.class,String.class,Class.class,ProtectionDomain.class,byte[].class);tx.setAccessible(true);
   String name="kakiku/pig2mod/entity/Pig2";
   check(call(tx,transformer,module,loader,name,target,original)==null,"unarmed transformer changed input");
   arm.invoke(transformer);
   check(call(tx,transformer,module,loader,"test/Other",target,original)==null,"wrong name");
   check(call(tx,transformer,module,loader,name,Object.class,original)==null,"wrong exact class");
   check(call(tx,transformer,module,null,name,target,original)==null,"wrong loader");
   check(call(tx,transformer,Object.class.getModule(),loader,name,target,original)==null,"wrong module");
   AtomicReference<Object> other=new AtomicReference<>();Thread th=new Thread(()->{try{other.set(call(tx,transformer,module,loader,name,target,original));}catch(Exception e){other.set(e);}});th.start();th.join();
   check(other.get()==null,"off-thread callback accepted");
   byte[] patched=call(tx,transformer,module,loader,name,target,original);
   check(patched!=null&&!Arrays.equals(original,patched),"correct one-shot callback failed");
   check(call(tx,transformer,module,loader,name,target,original)==null,"second callback allowed");
   disarm.invoke(transformer);check(call(tx,transformer,module,loader,name,target,original)==null,"disarm ineffective");
   arm.invoke(transformer);check(call(tx,transformer,module,loader,name,target,patched)==null,"already patched target returned twice");check(call(tx,transformer,module,loader,name,target,original)==null,"failed attempt unexpectedly retried");disarm.invoke(transformer);
   Object server=new Object();check(SvbkLateAgent.begin(server,target,LateAgentGuardSmoke.class).equals("PREFLIGHT_REFUSED_NO_PREMAIN"),"unarmed lifecycle accepted");
   check(SvbkLateAgent.status(server).equals("PREFLIGHT_REFUSED_NO_PREMAIN"),"failure status lost");
   SvbkLateAgent.end(new Object());check(SvbkLateAgent.status(server).equals("PREFLIGHT_REFUSED_NO_PREMAIN"),"wrong server end changed state");
   System.out.println("PASS synthetic exact transformer gate: unarmed, wrong class/name/module/loader/thread, one attempt, disarm, wrong lifecycle; actual class bytes never defined");
 }
 static void companion(byte[] archive)throws Exception{
   String hash=sha(archive);Map<String,byte[]> a=AgentCompanion.verifyArchive(archive,hash);
   check(a.keySet().equals(Set.of("SVBK-Overlay-Windows-x64.exe","svbk-assets.bin","attack_dance.wav")),"unexpected pinned assets");
   rejectArchive(archive,"0".repeat(64),"wrong full SHA accepted");
   byte[] wrong=tamper(archive,"native/overlay/attack_dance.wav",false);rejectArchive(wrong,sha(wrong),"modified pinned asset accepted even with updated full SHA");
   byte[] absent=tamper(archive,"native/overlay/svbk.hybrion",true);rejectArchive(absent,sha(absent),"missing catalog accepted");
   Path profile=Files.createTempDirectory("svbk-agent-profile-").toRealPath();
   String p=profile.toString(),valid="net.minecraft.client.main.Main --version dcmm --gameDir \""+p+"\"";
   check(AgentCompanion.profileArgumentsMatch(valid,profile),"valid exact profile command refused");
   check(!AgentCompanion.profileArgumentsMatch(valid+" --version dcmm",profile),"duplicate version accepted");
   check(!AgentCompanion.profileArgumentsMatch(valid+" --gameDir \""+p+"\"",profile),"duplicate game dir accepted");
   check(!AgentCompanion.profileArgumentsMatch(valid.replace("--version dcmm","--version other"),profile),"wrong version accepted");
   check(!AgentCompanion.profileArgumentsMatch("main --version dcmm --gameDir .",profile),"relative game dir accepted");
   byte[] packet=AgentCompanion.inactivePacket(12345,987654321);ByteBuffer b=ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
   check(packet.length==80&&b.getInt(0)==0x4b425653&&b.getInt(4)==2&&b.getLong(8)!=0&&b.getLong(8)==b.getLong(72)&&b.getInt(16)==0&&b.getInt(20)==0&&b.getLong(24)==12345&&b.getLong(32)==987654321,"invalid inactive protocol");
      try{AgentCompanion.inactivePacket(0,1);throw new AssertionError("PID zero accepted");}catch(IllegalArgumentException expected){}
   long now=System.currentTimeMillis();byte[] parent=AgentCompanion.inactivePacket(555,now);check(AgentCompanion.inactiveParentPacket(parent,555,now),"fresh exact inactive parent packet refused");
   check(!AgentCompanion.inactiveParentPacket(parent,556,now),"other owner packet accepted");
   check(!AgentCompanion.inactiveParentPacket(parent,555,now+300001),"stale parent accepted");
   check(!AgentCompanion.inactiveParentPacket(parent,555,now-1001),"future parent accepted");
   byte[] active=parent.clone();ByteBuffer.wrap(active).order(ByteOrder.LITTLE_ENDIAN).putInt(16,1);check(!AgentCompanion.inactiveParentPacket(active,555,now),"active parent overwrite accepted");
   byte[] broken=parent.clone();ByteBuffer.wrap(broken).order(ByteOrder.LITTLE_ENDIAN).putLong(72,-1);check(!AgentCompanion.inactiveParentPacket(broken,555,now),"partial packet accepted");
   System.out.println("PASS pure companion verification: exact profile command, duplicate/wrong/relative refusal, full and pinned asset hashes, missing catalogue, inactive packet. No launch.");
 }
 static final class LocalFixture {public boolean published;public boolean m_6992_(){return published;}}
 static void rejectReflection(Method m,Object argument,String why)throws Exception{try{m.invoke(null,argument);throw new AssertionError(why);}catch(InvocationTargetException expected){}}
 static void localPathGuard()throws Exception{
   String rootPath=System.getenv("SVBK_AGENT_TEST_ROOT"),linkPath=System.getenv("SVBK_AGENT_TEST_LINK");
   check(rootPath!=null&&linkPath!=null,"path fixture environment absent");
   Path root=Path.of(rootPath).toRealPath(),link=Path.of(linkPath);
   Method canonical=SvbkLateAgent.class.getDeclaredMethod("canonicalDirectory",Path.class);canonical.setAccessible(true);
   Method saveCanonical=SvbkLateAgent.class.getDeclaredMethod("canonicalDirectory",Path.class,boolean.class);saveCanonical.setAccessible(true);check(canonical.invoke(null,root).equals(root)&&saveCanonical.invoke(null,root.resolve("."),true).equals(root),"direct path/benign save ROOT trailing dot");rejectReflection(canonical,root.resolve("."),"profile trailing dot accepted");Path child=Files.createDirectories(root.resolve("child"));try{saveCanonical.invoke(null,root.resolve(".").resolve("child"),true);throw new AssertionError("interior dot accepted");}catch(InvocationTargetException expected){}
   rejectReflection(canonical,root.resolve("..").resolve(root.getFileName()),"lexical .. alias accepted");
   rejectReflection(canonical,Path.of("."),"relative canonical directory accepted");
   rejectReflection(canonical,root.resolve("missing"),"missing directory accepted");
   check(Files.isDirectory(link)&&!link.toRealPath().equals(link),"junction fixture must redirect");
   rejectReflection(canonical,link,"redirected junction accepted");
   Method guard=SvbkLateAgent.class.getDeclaredMethod("requireLocalSingleplayer",Object.class);guard.setAccessible(true);
   LocalFixture server=new LocalFixture();guard.invoke(null,server);server.published=true;
   rejectReflection(guard,server,"published local server accepted");rejectReflection(guard,new Object(),"missing isPublished API accepted");
   System.out.println("PASS shaded agent local path/LAN predicate: direct/root dot, relative/lexical alias/missing/junction rejected, published or missing API refused");
 }
 public static void main(String[] args)throws Exception{
   check(args.length==2,"usage: LateAgentGuardSmoke original-Pig2.jar candidate-SVBK.jar");
   byte[] original;try(ZipFile z=new ZipFile(args[0])){try(InputStream in=z.getInputStream(z.getEntry("kakiku/pig2mod/entity/Pig2.class"))){original=in.readAllBytes();}}
   transformer(original);localPathGuard();companion(Files.readAllBytes(Path.of(args[1])));
 }
}