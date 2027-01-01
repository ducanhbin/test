import com.guardianvillager.combat.*;
import java.nio.file.*;import java.util.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;

/** Exercises actual queue/scope/type policy with game-shaped doubles. Not actual Minecraft. */
public final class AutoSwordQueueSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static UUID u(long n){return new UUID(123,n);}
 static Mob add(ServerLevel l,int i,String type){Mob e=new Mob(l,i,u(i),type);l.add(e);return e;}
 static long visited(MinecraftServer s){return s.levels.stream().mapToLong(l->l.visited).sum();}
 static void tick(MinecraftServer s){AutoSwordQueue.tick(s);}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile();Path qa=Files.createDirectories(home.resolve("saves/Ordinary Local Save"));
  Path wrong=Files.createDirectories(home.resolve("outside-not-local"));
  QaSwordScope.configure(home);AutoSwordAttack.reset();
  IntegratedServer bogus=new IntegratedServer(wrong,"My arbitrary display name");ServerLevel bad=new ServerLevel(bogus,"overworld");add(bad,1,"test:ordinary");
  check(!QaSwordScope.begin(bogus),"same-name wrong path rejected");tick(bogus);check(AutoSwordAttack.calls==0,"no wrong world attack");
  MinecraftServer remote=new MinecraftServer(qa,"My arbitrary display name");new ServerLevel(remote,"overworld");
  check(!QaSwordScope.begin(remote),"non-integrated server rejected");
  IntegratedServer server=new IntegratedServer(qa,"My arbitrary display name");check(QaSwordScope.begin(server),"QA begins");
  List<ServerLevel> levels=new ArrayList<>();for(String dimension:List.of("overworld","nether","end"))levels.add(new ServerLevel(server,dimension));
  // Reinitialize after levels exist (stub mirrors actual worlds existing at lifecycle ready).
  QaSwordTypeData.init(server);
  List<Mob> ordinary=new ArrayList<>();
  for(int d=0;d<3;d++)for(int i=0;i<40;i++)ordinary.add(add(levels.get(d),1000+d*100+i,"test:mob_"+d+"_"+i));
  Mob stubborn=ordinary.get(0);AutoSwordAttack.permanent.add(stubborn.uuid);
  for(int d=0;d<3;d++){
   ServerLevel l=levels.get(d);int k=4000+d*100;
   l.add(new Player(l,k,u(k)));l.add(new Marker(l,k+1,u(k+1)));l.add(new Entity(l,k+2,u(k+2),"minecraft:item"));
   l.add(new Mob(l,k+3,u(k+3),"guardianvillager:projection"));
   l.add(new TamableAnimal(l,k+4,u(k+4),"minecraft:wolf",u(999)));
  }
  long maxDiscovery=0;int maxAttack=0;
  for(int t=1;t<=500;t++){
   server.tick=t;long before=visited(server);int calls=AutoSwordAttack.calls;tick(server);tick(server); // duplicate END must not double budget
   long count=visited(server)-before;maxDiscovery=Math.max(count,maxDiscovery);maxAttack=Math.max(maxAttack,AutoSwordAttack.calls-calls);
   check(AutoSwordAttack.calls-calls<=2,"global attack cap at tick "+t);
   check(count<=128,"discovery bounded per tick, visited="+count);
   if(ordinary.stream().filter(e->e!=stubborn).allMatch(e->e.removed)&&t>30)break;
  }
  for(Mob e:ordinary)if(e!=stubborn)check(e.removed,"ordinary target starved: "+e.id);
  check(!stubborn.removed&&AutoSwordAttack.attempts.getOrDefault(stubborn.uuid,0)>0,"permanent retry remains while ordinary progress");
  for(int d=0;d<3;d++)for(int i=0;i<5;i++){int k=4000+d*100+i;check(levels.get(d).m_6815_(k)!=null&&!AutoSwordAttack.attempts.containsKey(u(k)),"excluded entity touched: "+k);}
  check(AutoSwordAttack.staleCalls==0,"queue passed stale object to removal");
  // Candidate replacement: repeatedly queue > attack budget, replace still-live targets before catch-up.
  List<Mob> batch=new ArrayList<>();for(int i=0;i<44;i++)batch.add(add(levels.get(i%3),5000+i,"test:reuse"));
  server.tick++;tick(server);Mob old=batch.stream().filter(e->!e.removed).findFirst().orElseThrow();
  ServerLevel ol=old.level;ol.index.remove(old.id);old.removed=true;Mob replacement=new Mob(ol,old.id,old.uuid,"test:replacement");ol.add(replacement);
  for(int i=0;i<120;i++){server.tick++;tick(server);}
  check(AutoSwordAttack.staleCalls==0,"old object dispatched after identity reuse");
  check(ol.m_6815_(old.id)!=old,"old object still indexed");
  AutoSwordQueue.clear(server);QaSwordTypeData.clear(server);QaSwordScope.reset(server);
  int calls=AutoSwordAttack.calls;server.tick++;tick(server);check(AutoSwordAttack.calls==calls,"session clear blocks continuation");
  // Exercise live fail-fast iteration separately: mutations between ticks must not strand later dimensions.
  IntegratedServer live=new IntegratedServer(qa,"My arbitrary display name");check(QaSwordScope.begin(live),"new QA generation");List<Mob> liveMobs=new ArrayList<>();for(int d=0;d<3;d++){ServerLevel lv=new ServerLevel(live,"live"+d);lv.liveIterators=true;for(int i=0;i<150;i++){int id=8000+d*200+i;lv.add(new Marker(lv,id,u(id)));}for(int i=0;i<44;i++)liveMobs.add(add(lv,10000+d*100+i,"test:live"));}QaSwordTypeData.init(live);AutoSwordAttack.reset();for(int t=1;t<=1000;t++){live.tick=t;int beforeCalls=AutoSwordAttack.calls;tick(live);check(AutoSwordAttack.calls-beforeCalls<=2,"live iterator cap");if(liveMobs.stream().allMatch(e->e.removed))break;}check(liveMobs.stream().allMatch(e->e.removed),"live fail-fast iteration starved later mobs");AutoSwordQueue.clear(live);QaSwordTypeData.clear(live);QaSwordScope.reset(live);
  System.out.println("PASS actual queue: 3 dims x40, max attacks/tick="+maxAttack+", max lazy discovery/tick="+maxDiscovery+", permanent retry, excluded types, ID/UUID reuse, duplicate tick, QA path, live fail-fast cursor recovery");
 }
}