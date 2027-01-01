package svbk.agent;
import java.nio.file.*;
import java.util.*;
import java.security.*;
/** Pure startup argument/service-definition policy tests. No premain, instrumentation, process launch or game classes. */
public final class LateRelaunchGuardSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static String select(List<String> args,Path jar,String hash,String marker)throws Exception{return Pig2RelaunchPropagation.selectAuthorizedAgentArgument(args,jar,hash,marker);}
 static void reject(List<String> args,Path jar,String hash,String marker,String label)throws Exception{check(select(args,jar,hash,marker)==null,label);}
 public static void main(String[] args)throws Exception{
  Path temp=Files.createTempDirectory("svbk-relaunch-guard").toRealPath();
  Path dir=Files.createDirectories(temp.resolve(".minecraft/versions/dcmm/mods"));
  Path jar=dir.resolve("sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar");Files.write(jar,new byte[]{1,2,3});jar=jar.toRealPath();
  String hash=HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(new byte[]{1,2,3}));
  String exact="-javaagent:"+jar+"="+hash,other="-javaagent:C:\\test\\unrelated.jar=other",pig="-javaagent:C:\\test\\pig2_agent.jar";
  check(exact.equals(select(List.of("-Xmx4G",exact,"-Dtest=keep"),jar,hash,null)),"one exact authorized predecessor arg");
  check(exact.equals(select(List.of(exact),jar,hash,"false")),"explicit false relaunch marker");
  check(exact.equals(select(List.of(other,exact),jar,hash,null)),"unrelated agent not copied; only exact authorized arg selected");
  reject(List.of(other),jar,hash,null,"unrelated agent alone propagated");
  reject(List.of(exact,exact),jar,hash,null,"duplicate arg");
  reject(List.of(exact,exact.replace(hash,"F".repeat(64))),jar,hash,null,"conflicting duplicate hash");
  reject(List.of(exact.replace(hash,"F".repeat(64))),jar,hash,null,"wrong expected hash");
  reject(List.of(exact.replace("dcmm","other")),jar,hash,null,"wrong profile path");
  reject(List.of(exact,exact.replace("dcmm","other")),jar,hash,null,"conflicting same basename other profile");
  reject(List.of(exact.substring(0,exact.length()-1)),jar,hash,null,"truncated hash");
  reject(List.of(exact,pig),jar,hash,null,"already Pig2-agent child must not forward");
  reject(List.of(exact),jar,hash,"true","one-hop true marker");
  reject(List.of(exact),jar,hash,"unexpected","unknown marker fail closed");
  reject(List.of(exact),jar,hash,"","empty marker fail closed");
  reject(List.of(),jar,hash,null,"no authorized agent");
  String target="kakiku/pig2mod/xform/MyCheckB",loader="cpw.mods.cl.ModuleClassLoader",name="LAYER SERVICE",module="pig2mod";
  check(Pig2RelaunchPropagation.isServiceDefinition(target,false,module,loader,name),"exact service definition allowed");
  check(!Pig2RelaunchPropagation.isServiceDefinition(target,true,module,loader,name),"redefined class rejected");
  check(!Pig2RelaunchPropagation.isServiceDefinition("java/lang/ProcessBuilder",false,module,loader,name),"JDK/global target rejected");
  check(!Pig2RelaunchPropagation.isServiceDefinition(target,false,"guardianvillager",loader,name),"wrong module");
  check(!Pig2RelaunchPropagation.isServiceDefinition(target,false,module,"java.net.URLClassLoader",name),"wrong loader class");
  check(!Pig2RelaunchPropagation.isServiceDefinition(target,false,module,loader,"LAYER GAME"),"wrong loader name");
  check(!Pig2RelaunchPropagation.isServiceDefinition(null,false,module,loader,name),"null class rejected");
  Path profile=dir.getParent();
  String command="cpw.mods.bootstraplauncher.BootstrapLauncher --version dcmm --gameDir \""+profile+"\"";
  check(AgentCompanion.profileArgumentsMatch(command,profile),"exact dcmm profile command");
  check(!AgentCompanion.profileArgumentsMatch(command+" --version other",profile),"duplicate version rejected");
  check(!AgentCompanion.profileArgumentsMatch(command.replace("--version dcmm","--version other"),profile),"wrong profile version rejected");
  check(!AgentCompanion.profileArgumentsMatch(command+" --gameDir \""+temp+"\"",profile),"duplicate gameDir rejected");
  System.out.println("PASS pure relaunch guard: one exact approved token, ordered/no extra flags selected, duplicate/conflict/hash/path/child marker/Pig2-agent child rejected, exact service class/loader/module only, dcmm gamescope exact");
 }
}