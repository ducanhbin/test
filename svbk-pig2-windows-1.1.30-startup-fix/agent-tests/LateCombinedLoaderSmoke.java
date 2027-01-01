package svbk.agent;
import java.lang.module.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Actual combined archive on a synthetic system+named-module loader, no game/agent initialization. */
public final class LateCombinedLoaderSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
   Path jar=Path.of(args[0]).toRealPath();ClassLoader system=ClassLoader.getSystemClassLoader();
   Class<?> systemAgent=Class.forName("svbk.agent.SvbkLateAgent",false,system);
   Class<?> companion=Class.forName("svbk.agent.AgentCompanion",false,system),patcher=Class.forName("svbk.agent.Pig2BodyPatcher",false,system);
   check(systemAgent.getClassLoader()==system&&!systemAgent.getModule().isNamed(),"agent must be system unnamed copy");
   Method member=systemAgent.getDeclaredMethod("agentMemberMatches",Class.class,Path.class),source=systemAgent.getDeclaredMethod("sourceMatches",Class.class,Path.class);
   member.setAccessible(true);source.setAccessible(true);
   Class<?> relaunch=Class.forName("svbk.agent.Pig2RelaunchPropagation",false,system),relaunchPatch=Class.forName("svbk.agent.Pig2RelaunchBodyPatcher",false,system);Class<?> initial=Class.forName("svbk.agent.Pig2InitialLoad",false,system),stockPatch=Class.forName("svbk.agent.Pig2StockReturnBodyPatcher",false,system);for(Class<?> c:List.of(systemAgent,companion,patcher,relaunch,relaunchPatch,initial,stockPatch))check(Boolean.TRUE.equals(member.invoke(null,c,jar)),"system combined source refused "+c.getName());
   check(Boolean.FALSE.equals(member.invoke(null,systemAgent,jar.getParent().resolve("wrong.jar"))),"wrong source accepted");
   ModuleFinder finder=ModuleFinder.of(jar);Set<ModuleReference> descriptors=finder.findAll();check(descriptors.size()==1,"expected one automatic module");
   ModuleDescriptor md=descriptors.iterator().next().descriptor();check(md.isAutomatic(),"combined archive not automatic module");
   check(md.packages().contains("com.guardianvillager.combat")&&md.packages().contains("svbk.agent"),"mod+agent packages absent from module metadata");
   Configuration config=ModuleLayer.boot().configuration().resolve(finder,ModuleFinder.of(),Set.of(md.name()));
   ModuleLayer layer=ModuleLayer.boot().defineModulesWithOneLoader(config,system);ClassLoader game=layer.findLoader(md.name());
   check(game!=system,"synthetic named module loader reused system");
   Class<?> gameAgent=Class.forName("svbk.agent.SvbkLateAgent",false,game);
   Class<?> gameBridge=Class.forName("com.guardianvillager.combat.LatePig2Bridge",false,game);
   check(gameAgent!=systemAgent&&gameAgent.getClassLoader()==game&&gameAgent.getModule().isNamed(),"game named copy delegated to system");
   check(gameBridge.getClassLoader()==game&&gameBridge.getModule().isNamed()&&gameBridge.getModule()==gameAgent.getModule(),"mod bridge accidentally resolved via system");
   check(Boolean.TRUE.equals(source.invoke(null,gameBridge,jar))&&Boolean.TRUE.equals(source.invoke(null,gameAgent,jar)),"named game copies not exact same jar CodeSource");
   check(Boolean.FALSE.equals(member.invoke(null,gameAgent,jar))&&Boolean.FALSE.equals(member.invoke(null,gameBridge,jar)),"named copy accepted as premain");
   // No premain invoked. Even system copy must report inactive if directly queried.
   check(SvbkLateAgent.status(new Object()).equals("INACTIVE"),"standalone class metadata check activated agent");
   System.out.println("PASS synthetic dual-loader actual archive: automatic module="+md.name()+"; same exact JAR CodeSource, named game bridge distinct from system, game named agent copy refused, no premain/activation");
 }
}