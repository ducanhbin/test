import com.guardianvillager.combat.*;
import java.lang.reflect.*;import java.nio.file.*;import java.util.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
public final class RecoveryQueueSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static UUID u(long n){return new UUID(98,n);}
 static Mob add(ServerLevel l,int id,String type){return add(l,id,u(id),type);}
 static Mob add(ServerLevel l,int id,UUID uuid,String type){Mob m=new Mob(l,id,uuid,type);l.add(m);return m;}
 static void clear(IntegratedServer s){AutoSwordQueue.clear(s);RecoveryLedger.clear(s);QaSwordTypeData.clear(s);QaSwordScope.reset(s);}
 static Field field(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 @SuppressWarnings("unchecked") static void seedOrder(IntegratedServer s,ServerLevel l,List<Mob> list)throws Exception{
   // Exact deterministic queued order using actual private ticket/state constructor and production classification.
   // The real queue tick still validates both indexes, performs one priority move and calls attack.
   Class<?> state=Class.forName("com.guardianvillager.combat.AutoSwordQueue$State"),ticket=Class.forName("com.guardianvillager.combat.AutoSwordQueue$Ticket");
   Constructor<?> sc=state.getDeclaredConstructor(),tc=ticket.getDeclaredConstructor(ServerLevel.class,Entity.class);sc.setAccessible(true);tc.setAccessible(true);
   Object st=sc.newInstance();Map<MinecraftServer,Object> states=(Map<MinecraftServer,Object>)field(AutoSwordQueue.class,"states").get(null);states.put(s,st);
   ArrayDeque<Object> queue=(ArrayDeque<Object>)field(state,"queue").get(st);
   Method refresh=AutoSwordQueue.class.getDeclaredMethod("refreshRecoveryPriority",MinecraftServer.class,state,ServerLevel.class,Entity.class,ticket);refresh.setAccessible(true);
   for(Mob m:list){Object t=tc.newInstance(l,m);refresh.invoke(null,s,st,l,m,t);queue.addLast(t);}
 }
 static boolean ledgerProof(IntegratedServer s,ServerLevel l,Mob old){return RecoveryLedger.noteVerifiedRemoval(s,l,old,old.id,old.uuid,QaSwordScope.typeId(old),"immediate");}
 static void step(IntegratedServer s){int before=AutoSwordAttack.calls;s.tick++;AutoSwordQueue.tick(s);AutoSwordQueue.tick(s);check(AutoSwordAttack.calls-before<=2,"global cap2/duplicate tick");}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile(),path=Files.createDirectories(home.resolve("saves/Recovery Queue A"));QaSwordScope.configure(home);
  IntegratedServer s=new IntegratedServer(path,"local");ServerLevel l=new ServerLevel(s,"overworld");check(QaSwordScope.begin(s),"begin");QaSwordTypeData.init(s);AutoSwordAttack.reset();TargetDiagnostics.notes.clear();
  Mob ordinary1=add(l,1,"test:ordinary1"),ordinary2=add(l,2,"test:ordinary2");
  Mob previous=add(l,3,"test:recover");l.remove(previous);check(ledgerProof(s,l,previous),"seed proof");
  Mob recA=add(l,4,previous.uuid,"test:recover");check(QaSwordTypeData.record(s,"test:banned"),"type cache");
  Mob stale=add(l,5,"test:banned"),recB=add(l,6,"test:banned");
  seedOrder(s,l,List.of(ordinary1,ordinary2,stale,recA,recB));l.remove(stale);Mob replacement=add(l,5,u(55),"test:new-replacement");
  step(s);check(AutoSwordAttack.order.size()==2&&AutoSwordAttack.order.get(0)==recA&&AutoSwordAttack.order.get(1)==ordinary1,"expected one ready promotion then ordinary FIFO, got "+AutoSwordAttack.order);
  check(AutoSwordAttack.staleCalls==0&&!ordinary2.removed&&!recB.removed&&!replacement.removed,"one promotion/stale exactity");Object actualState=((Map<?,?>)field(AutoSwordQueue.class,"states").get(null)).get(s);check(field(actualState.getClass(),"recoveryPromoted").getInt(actualState)==1,"one promotion counter not exactly one on first tick");
  for(int i=0;i<50;i++)step(s);check(ordinary2.removed&&recB.removed&&replacement.removed,"ordinary/remaining candidate progression");
  check(AutoSwordAttack.staleCalls==0&&TargetDiagnostics.notes.stream().anyMatch(x->x.matches(".*recoveryPromoted=[1-9][0-9]*.*")),"missing promotion/stale fixture");
  clear(s);
  // Mixed dimensions, 120+ ordinary and prior banned type; retry cannot monopolize budget.
  IntegratedServer mixed=new IntegratedServer(path,"mixed");List<ServerLevel> levels=new ArrayList<>();for(int d=0;d<3;d++)levels.add(new ServerLevel(mixed,"dim"+d));
  check(QaSwordScope.begin(mixed),"new generation");QaSwordTypeData.init(mixed);AutoSwordAttack.reset();check(QaSwordTypeData.record(mixed,"test:banned"),"cached type");
  List<Mob> mobs=new ArrayList<>();for(int d=0;d<3;d++)for(int i=0;i<45;i++)mobs.add(add(levels.get(d),1000+d*100+i,i%5==4?"test:banned":"test:ordinary_"+d+"_"+i));
  Mob stubborn=mobs.get(4);AutoSwordAttack.permanent.add(stubborn.uuid);
  for(int t=1;t<=600;t++){step(mixed);if(mobs.stream().filter(m->m!=stubborn).allMatch(m->m.removed))break;}
  check(mobs.stream().filter(m->m!=stubborn).allMatch(m->m.removed)&&!stubborn.removed&&AutoSwordAttack.staleCalls==0,"mixed ordinary starved or stale");
  clear(mixed);
  // Death animation recovery before proof must requeue exact object with backoff, not count death.
  IntegratedServer d=new IntegratedServer(Files.createDirectories(home.resolve("saves/Recovery Queue B")),"death");ServerLevel dl=new ServerLevel(d,"overworld");check(QaSwordScope.begin(d),"death begin");QaSwordTypeData.init(d);AutoSwordAttack.reset();TargetDiagnostics.notes.clear();
  Mob pending=add(dl,101,"test:pending");AutoSwordAttack.pending.add(pending.uuid);
  for(int i=0;i<10&&AutoSwordAttack.calls==0;i++)step(d);
  check(pending.dead&&AutoSwordAttack.calls==1,"expected PENDING first attack");
  pending.dead=false;AutoSwordAttack.pending.remove(pending.uuid);int before=d.tick;
  while(d.tick<before+20){step(d);check(AutoSwordAttack.calls==1,"recovered before proof attacked without bounded delay");}
  int reported=-1;for(int i=0;i<15;i++){if(TargetDiagnostics.notes.stream().anyMatch(x->x.contains("entity recovered before verified removal"))){reported=d.tick;break;}step(d);}
  check(reported>=0&&AutoSwordAttack.calls==1&&!pending.removed,"recovery observation missing/false kill");
  check(RecoveryLedger.observeIndexed(d,dl,pending)==RecoveryLedger.Priority.BANNED_TYPE,"unverified recovery falsely recorded same UUID proof");
  for(int i=0;i<9;i++){step(d);check(AutoSwordAttack.calls==1,"retry before backoff elapsed");}
  for(int i=0;i<8&&!pending.removed;i++)step(d);
  check(pending.removed&&AutoSwordAttack.calls==2,"exact recovery retry never completed");
  Mob resurrected=add(dl,102,pending.uuid,"test:pending");check(RecoveryLedger.observeIndexed(d,dl,resurrected)==RecoveryLedger.Priority.SAME_UUID,"successful later removal not ledger proof");
  clear(d);System.out.println("PASS recovery queue deterministic one promotion + ordinary FIFO, stale candidate no attack, 135 across 3 dims cap2, pre-proof exact recovery backed off then real removal proof");
 }
}
