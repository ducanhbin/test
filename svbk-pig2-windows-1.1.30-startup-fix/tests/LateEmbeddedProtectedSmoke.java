import java.nio.file.*;import java.util.*;
import com.guardianvillager.combat.*;
import kakiku.pig2mod.entity.Pig2;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
/** Actual ticket coordinator and inherited fallback, no production game object loaded. */
public final class LateEmbeddedProtectedSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static UUID u(long n){return new UUID(86,n);}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile(),path=Files.createDirectories(home.resolve("saves/Embedded Local Fixture")),out=Files.createDirectories(home.resolve("outside-protected"));
  IntegratedServer s=new IntegratedServer(path,"Arbitrary local");ServerLevel l=new ServerLevel(s,"overworld");
  QaSwordScope.configure(home);check(QaSwordScope.begin(s),"local session");QaSwordTypeData.init(s);
  Pig2 p=new Pig2(l,1,u(1));l.add(p);LatePig2Bridge.active=false;TargetDiagnostics.notes.clear();
  check(ScopedPig2End.contact(p)&&p.mutations==0&&!ScopedPig2End.waitingOrBlocked(p),"inactive local protected contact suppresses legacy raw branch");
  ScopedPig2End.arm(p);GenericRemovalFallback.remove(p);
  check(p.mutations==0&&!ScopedPig2End.waitingOrBlocked(p)&&VanillaStorageEvictor.calls==0&&TargetDiagnostics.notes.stream().noneMatch(x->x.contains("generic removal fallback failed")),"inactive protected fallback no ticket/private route");
  IntegratedServer other=new IntegratedServer(out,"Outside");ServerLevel otherL=new ServerLevel(other,"overworld");Pig2 outside=new Pig2(otherL,2,u(2));otherL.add(outside);
  check(ScopedPig2End.contact(outside)&&outside.mutations==0&&!ScopedPig2End.waitingOrBlocked(outside),"outside local protected contact skips raw branch");
  MinecraftServer dedicated=new MinecraftServer(path,"Dedicated");ServerLevel dedicatedL=new ServerLevel(dedicated,"overworld");Pig2 foreign=new Pig2(dedicatedL,3,u(3));dedicatedL.add(foreign);
  check(ScopedPig2End.contact(foreign)&&foreign.mutations==0&&!ScopedPig2End.waitingOrBlocked(foreign),"dedicated protected contact skips raw branch");
  Mob normal=new Mob(l,4,u(4),"test:ordinary");l.add(normal);check(!ScopedPig2End.contact(normal),"ordinary contact route unchanged");
  LatePig2Bridge.active=true;check(ScopedPig2End.contact(p)&&p.discardCalls==1&&ScopedPig2End.waitingOrBlocked(p),"official active bridge arms only exact local target");
  check(ScopedPig2End.contact(p)&&p.discardCalls==1,"queued target no repeat stock discard");GenericRemovalFallback.remove(p);check(VanillaStorageEvictor.calls==0&&ScopedPig2End.waitingOrBlocked(p),"even active protected fallback stays ticket-only");
  check(!ScopedPig2End.suppressRecovery(p),"pending ticket suppressed recovery before claim");
  check(ScopedPig2End.claimLateServer(p)&&!ScopedPig2End.suppressRecovery(p),"unready claim suppressed recovery");
  ScopedPig2End.ready(p);check(ScopedPig2End.suppressRecovery(p)&&ScopedPig2End.suppressRecovery(p),"exact claimed ready ticket not suppressing");
  check(TargetDiagnostics.notes.stream().filter(x->x.contains("RECOVERY_NOOP_MYREVIVE")).count()==1,"no-op telemetry spam or missing");
  Pig2 unrelated=new Pig2(l,17,u(17));l.add(unrelated);check(!ScopedPig2End.suppressRecovery(unrelated)&&!ScopedPig2End.suppressRecovery(outside)&&!ScopedPig2End.suppressRecovery(foreign),"unselected/outside/dedicated no-op");
  l.uuidOverride.put(p.uuid,unrelated);check(!ScopedPig2End.suppressRecovery(p),"alias index suppresses recovery");l.uuidOverride.clear();
  l.index.remove(p.id);l.uuidOverride.put(p.uuid,p);check(!ScopedPig2End.suppressRecovery(p),"partial indexed state suppresses recovery");l.uuidOverride.clear();l.add(p);
  LatePig2Bridge.active=false;check(!ScopedPig2End.suppressRecovery(p),"inactive bridge recovery suppressed");LatePig2Bridge.active=true;
  l.remove(p);check(ScopedPig2End.suppressRecovery(p),"exact both-absent removed selected object refused");
  check(!ScopedPig2End.completeServer(p),"exact completed target incorrectly requested retry");
  String evidence=RecoveryLedger.takeSummary(s);check(evidence!=null&&evidence.contains("verifiedRemoval(immediate/delayed/scoped)=0/0/1"),"exact scoped proof absent: "+evidence);
  Pig2 resurrected=new Pig2(l,18,p.uuid);l.add(resurrected);check(!ScopedPig2End.suppressRecovery(resurrected)&&!ScopedPig2End.suppressRecovery(p),"new object with same UUID reused old ticket");check(RecoveryLedger.observeIndexed(s,l,resurrected)==RecoveryLedger.Priority.SAME_UUID,"scoped proof recurrence not recognized");
  Pig2 rollback=new Pig2(l,20,u(20));l.add(rollback);ScopedPig2End.arm(rollback);s.tick++;check(ScopedPig2End.claimLateServer(rollback),"rollback claim");ScopedPig2End.ready(rollback);check(ScopedPig2End.suppressRecovery(rollback)&&ScopedPig2End.completeServer(rollback)&&!ScopedPig2End.suppressRecovery(rollback),"rollback still suppresses");
  Pig2 terminal=new Pig2(l,21,u(21));l.add(terminal);ScopedPig2End.arm(terminal);s.tick++;check(ScopedPig2End.claimLateServer(terminal),"terminal claim");ScopedPig2End.ready(terminal);ScopedPig2End.inconclusive(terminal,"fixture partial");check(!ScopedPig2End.suppressRecovery(terminal),"terminal inconclusive still suppresses");
  Pig2 lan=new Pig2(l,22,u(22));l.add(lan);ScopedPig2End.arm(lan);s.tick++;check(ScopedPig2End.claimLateServer(lan),"LAN claim");ScopedPig2End.ready(lan);s.published=true;check(!ScopedPig2End.suppressRecovery(lan),"LAN revocation still suppresses");
  ScopedPig2End.clearForServer(s);check(!ScopedPig2End.waitingOrBlocked(p)&&!ScopedPig2End.suppressRecovery(lan),"teardown clears exact ticket");RecoveryLedger.clear(s);QaSwordTypeData.clear(s);QaSwordScope.reset(s);
  System.out.println("PASS actual protected ticket/contact/fallback: dormant embedded agent no ticket/raw, outside/dedicated fail closed, normal mob route unchanged, official-active exact ticket only");
 }
}