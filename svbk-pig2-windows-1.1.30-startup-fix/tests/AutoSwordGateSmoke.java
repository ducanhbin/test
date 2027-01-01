import com.guardianvillager.combat.*;
import java.nio.file.*;import java.util.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.*;
public final class AutoSwordGateSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}static UUID u(long n){return new UUID(56,n);}
 static boolean post(Entity e,ServerLevel level,boolean disk){EntityJoinLevelEvent event=new EntityJoinLevelEvent(e,level,disk);MinecraftForge.EVENT_BUS.post(event);return event.isCanceled();}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile(), qaPath=Files.createDirectories(home.resolve("saves/Ordinary Local Save")), mainPath=Files.createDirectories(home.resolve("outside-main-not-save"));
  QaSwordGate.register(home);
  IntegratedServer qa=new IntegratedServer(qaPath,"My arbitrary display name");ServerLevel l=new ServerLevel(qa,"overworld");
  IntegratedServer main=new IntegratedServer(mainPath,"My arbitrary display name");ServerLevel ml=new ServerLevel(main,"overworld");
  Mob mob=new Mob(l,1,u(1),"test:banned"), shared=new Mob(ml,1,u(1),"test:banned");
  check(!post(mob,l,false)&&!QaSwordGate.shouldBlock(mob),"before lifecycle no suppression");QaSwordGate.onAiTick(l);check(AutoSwordAttack.calls==0,"unarmed AI fallback inactive");
  MinecraftForge.EVENT_BUS.post(new ServerStartingEvent(qa));check(!post(mob,l,false),"starting before data ready no suppression");
  MinecraftForge.EVENT_BUS.post(new ServerStartedEvent(qa));check(QaSwordTypeData.record(qa,"test:banned"),"ready scoped type");
  check(post(mob,l,false)&&post(mob,l,true)&&QaSwordGate.shouldBlock(mob,true),"only recorded Mob suppressed via Forge+Mixin bridge (fresh+disk)");kakiku.pig2mod.entity.Pig2 protectedPig=new kakiku.pig2mod.entity.Pig2(l,20,u(20));check(QaSwordTypeData.record(qa,"pig2mod:pig2"),"recorded protected Pig2 type");check(!post(protectedPig,l,false)&&!post(protectedPig,l,true)&&!QaSwordGate.shouldBlock(protectedPig,false)&&!QaSwordGate.shouldBlock(protectedPig,true),"exact Pig2 admission must fail open for indexed processing, avoiding unindexed ghost");
  check(!post(shared,ml,false)&&!QaSwordGate.shouldBlock(shared),"other world cannot suppress same type/identity");
  check(!post(new Entity(l,2,u(2),"test:banned"),l,true),"nonmob on same key excluded");
  check(!post(new TamableAnimal(l,3,u(3),"test:banned",u(77)),l,false),"owned mob on same key excluded");
  MinecraftForge.EVENT_BUS.post(new ServerStoppingEvent(main));check(post(mob,l,false),"late wrong-server stop does not clear active gate");
  Mob fresh=new Mob(l,4,u(4),"test:ordinary");l.add(fresh);
  AutoSwordAttack.reset();qa.tick=1;MinecraftForge.EVENT_BUS.post(new TickEvent.ServerTickEvent(qa,TickEvent.Phase.START));check(AutoSwordAttack.calls==0,"START no attacks");
  MinecraftForge.EVENT_BUS.post(new TickEvent.ServerTickEvent(qa,TickEvent.Phase.END));qa.tick=2;MinecraftForge.EVENT_BUS.post(new TickEvent.ServerTickEvent(qa,TickEvent.Phase.END));QaSwordGate.onAiTick(l);check(AutoSwordAttack.calls==1,"END drives queue; AI tick same server tick dedup");l.add(protectedPig);for(int tick=3;tick<=6;tick++){qa.tick=tick;MinecraftForge.EVENT_BUS.post(new TickEvent.ServerTickEvent(qa,TickEvent.Phase.END));}check(AutoSwordAttack.attempts.containsKey(protectedPig.uuid),"admitted protected Pig2 becomes indexed queue target (synthetic attack)");
  MinecraftForge.EVENT_BUS.post(new ServerStoppingEvent(qa));check(!post(mob,l,false)&&!QaSwordGate.shouldBlock(mob)&&!QaSwordTypeData.isBannedCached(qa,"test:banned")&&ScopedPig2End.clears==1,"stop closes all routes and clears Pig2 tickets");check(TargetDiagnostics.notes.stream().anyMatch(x->x.contains("protectedDeferredToIndexedQueue=")&&x.contains("pig2mod:pig2")),"protected deferred route reported distinctly");
  // A new direct local save is authorized, but no spawn policy transfers from first save.
  Path nextPath=Files.createDirectories(home.resolve("saves/Another Local Save"));
  IntegratedServer next=new IntegratedServer(nextPath,"My arbitrary display name");ServerLevel nextL=new ServerLevel(next,"overworld");
  Mob nextMob=new Mob(nextL,10,u(10),"test:banned");
  MinecraftForge.EVENT_BUS.post(new ServerStartingEvent(next));MinecraftForge.EVENT_BUS.post(new ServerStartedEvent(next));
  check(QaSwordTypeData.isReady(next)&&!post(nextMob,nextL,false)&&!QaSwordGate.shouldBlock(nextMob),"new save does not inherit previous type ban");
  check(QaSwordTypeData.record(next,"test:banned")&&post(nextMob,nextL,false),"new save independently records type");
  MinecraftForge.EVENT_BUS.post(new ServerStoppedEvent(qa));check(post(nextMob,nextL,false),"late old stop preserves new exact session");
  int beforeClears=ScopedPig2End.clears;next.published=true;
  check(!post(nextMob,nextL,false)&&!QaSwordGate.shouldBlock(nextMob),"publishing LAN revokes admission immediately");
  next.tick=99;MinecraftForge.EVENT_BUS.post(new TickEvent.ServerTickEvent(next,TickEvent.Phase.END));check(ScopedPig2End.clears==beforeClears+1,"next END closes published generation");
  next.published=false;check(!QaSwordScope.isQaServer(next)&&!post(nextMob,nextL,false),"LAN close does not silently rearm");
  System.out.println("PASS actual QaSwordGate: lifecycle readiness, event and no-event admission, loaded-from-disk, other server/gen, excluded owned/nonmob, START/END teardown, separate saves, immediate LAN revocation");
 }
}