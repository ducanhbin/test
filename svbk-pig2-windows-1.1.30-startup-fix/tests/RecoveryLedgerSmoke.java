import com.guardianvillager.combat.*;
import java.nio.file.*;import java.util.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
public final class RecoveryLedgerSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static UUID u(long n){return new UUID(99,n);}
 static Mob add(ServerLevel l,int id,UUID uuid,String type){Mob e=new Mob(l,id,uuid,type);l.add(e);return e;}
 static boolean proof(MinecraftServer s,ServerLevel l,Entity e,String evidence){return RecoveryLedger.noteVerifiedRemoval(s,l,e,e.id,e.uuid,QaSwordScope.typeId(e),evidence);}
 static RecoveryLedger.Priority observe(MinecraftServer s,ServerLevel l,Entity e){return RecoveryLedger.observeIndexed(s,l,e);}
 static void clear(IntegratedServer s){RecoveryLedger.clear(s);QaSwordTypeData.clear(s);QaSwordScope.reset(s);}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile(),path=Files.createDirectories(home.resolve("saves/Recovery A")),pathB=Files.createDirectories(home.resolve("saves/Recovery B"));QaSwordScope.configure(home);
  IntegratedServer s=new IntegratedServer(path,"localA");ServerLevel l=new ServerLevel(s,"overworld");check(QaSwordScope.begin(s),"begin A");QaSwordTypeData.init(s);
  Mob old=add(l,1,u(1),"test:proof");check(!proof(s,l,old,"immediate"),"indexed/alive target proof accepted");
  l.remove(old);check(!RecoveryLedger.noteVerifiedRemoval(s,l,old,2,old.uuid,"test:proof","immediate"),"wrong ID proof");
  check(!RecoveryLedger.noteVerifiedRemoval(s,l,old,old.id,u(999),"test:proof","immediate"),"wrong UUID proof");
  check(!RecoveryLedger.noteVerifiedRemoval(s,l,old,old.id,old.uuid,"test:other","immediate"),"wrong type proof");
  check(!proof(s,l,old,"unknown"),"arbitrary evidence accepted");
  l.uuidOverride.put(old.uuid,old);check(!proof(s,l,old,"immediate"),"partial UUID index accepted");l.uuidOverride.clear();
  check(proof(s,l,old,"immediate")&&proof(s,l,old,"immediate"),"verified exact proof/dedup");
  Mob wrong=add(l,2,u(2),"test:wrong");l.remove(wrong);wrong.removalReason=Entity.RemovalReason.UNLOADED_TO_CHUNK;check(!proof(s,l,wrong,"scoped"),"unload reason proof accepted");
  Mob discarded=add(l,3,u(3),"test:discard");l.remove(discarded);discarded.removalReason=Entity.RemovalReason.DISCARDED;check(!proof(s,l,discarded,"delayed")&&proof(s,l,discarded,"scoped"),"scoped discard/delayed wrong reason");
  Mob delayed=add(l,4,u(4),"test:delayed");l.remove(delayed);check(proof(s,l,delayed,"delayed"),"exact delayed proof");
  Player player=new Player(l,5,u(5));l.add(player);l.remove(player);check(!proof(s,l,player,"immediate"),"player proof accepted");
  ServerLevel detached=new ServerLevel(s,"detached");Mob absent=add(detached,8,u(8),"test:detached");detached.remove(absent);s.levels.remove(detached);check(!proof(s,detached,absent,"immediate"),"detached KILLED level accepted");
  Mob alias=add(l,6,u(1),"test:other");check(observe(s,l,alias)==RecoveryLedger.Priority.NONE,"same UUID different type treated as proof");l.remove(alias);
  Mob returning=add(l,7,u(1),"test:proof");check(observe(s,l,returning)==RecoveryLedger.Priority.SAME_UUID&&observe(s,l,returning)==RecoveryLedger.Priority.SAME_UUID,"exact same UUID/type not detected/dedup");
  l.uuidOverride.put(returning.uuid,old);check(observe(s,l,returning)==RecoveryLedger.Priority.NONE,"split/replaced lookup accepted");l.uuidOverride.clear();
  check(QaSwordTypeData.record(s,"test:proof")&&QaSwordTypeData.record(s,"test:banned"),"type cache setup");
  Mob different=add(l,9,u(9),"test:proof"),banned=add(l,10,u(10),"test:banned");
  check(observe(s,l,different)==RecoveryLedger.Priority.BANNED_TYPE&&observe(s,l,banned)==RecoveryLedger.Priority.BANNED_TYPE,"banned-type candidates");
  Mob excludedDetached=add(detached,11,u(11),"test:banned");check(observe(s,detached,excludedDetached)==RecoveryLedger.Priority.NONE,"detached indexed candidate");
  Mob unindexed=new Mob(l,12,u(1),"test:proof");RecoveryLedger.noteAdmission(s,l,unindexed,"test:proof","forge",false,true);RecoveryLedger.noteAdmission(s,l,unindexed,"test:proof","mixin",true,false);
  RecoveryLedger.noteAdmission(s,l,banned,"test:banned","forge",true,false);RecoveryLedger.noteAdmission(s,l,banned,"test:wrong","forge",false,true);RecoveryLedger.noteAdmission(s,l,banned,"test:banned","other",false,true);
  IntegratedServer foreign=new IntegratedServer(pathB,"other");check(RecoveryLedger.takeSummary(foreign)==null,"foreign accessed summary");RecoveryLedger.clear(foreign);
  String summary=RecoveryLedger.takeSummary(s);check(summary.contains("verifiedRemoval(immediate/delayed/scoped)=1/1/1")&&summary.contains("sameUuidTypeIndexed=1")&&summary.contains("bannedTypeIndexedCandidate=2")&&summary.contains("bannedCandidateWithPriorTypeProof=1"),"incorrect proof correlation "+summary);
  check(summary.contains("sameUuidAdmissionAttempts(blocked/deferred)=[forgeFresh=1/0,forgeDisk=0/0,mixinFresh=0/0,mixinDisk=0/1]")&&summary.contains("bannedTypeAdmissionAttempts(blocked/deferred)=[forgeFresh=0/0,forgeDisk=0/1"),"admission counters mismatch "+summary);
  check(RecoveryLedger.takeSummary(s)==null&&observe(s,l,returning)==RecoveryLedger.Priority.SAME_UUID&&RecoveryLedger.takeSummary(s)==null,"summary reset lost proof/dedup");
  // Bounded telemetry and records: more unique entries than maximum, never uncapped.
  for(int i=0;i<530;i++){Mob m=add(l,1000+i,u(1000+i),"test:proof_"+i);l.remove(m);check(proof(s,l,m,"immediate"),"cap fixture proof");}
  check(QaSwordTypeData.record(s,"test:capcandidate"),"cap candidate type");
  List<Mob> seen=new ArrayList<>();for(int i=0;i<530;i++){Mob m=add(l,2000+i,u(2000+i),"test:capcandidate");seen.add(m);check(observe(s,l,m)==RecoveryLedger.Priority.BANNED_TYPE,"cap fixture indexed candidate");}
  summary=RecoveryLedger.takeSummary(s);check(summary.contains("retained(uuid/type/weakIdentity)=512/256/512")&&summary.contains("evicted(uuid/type/weakIdentity)="),"caps not enforced "+summary);
  s.published=true;check(observe(s,l,banned)==RecoveryLedger.Priority.NONE&&!proof(s,l,old,"immediate"),"LAN proof/index active");clear(s);
  IntegratedServer next=new IntegratedServer(pathB,"localB");ServerLevel n=new ServerLevel(next,"overworld");check(QaSwordScope.begin(next),"begin B");QaSwordTypeData.init(next);Mob fresh=add(n,1,u(1),"test:proof");check(observe(next,n,fresh)==RecoveryLedger.Priority.NONE&&RecoveryLedger.takeSummary(next)==null,"ledger/type proof carried to other save");
  clear(next);System.out.println("PASS RecoveryLedger exact proof/dedup, partial/replaced/unload/detached/player/path rejection, same UUID+type vs banned-only candidate, admission aggregate, caps 512/256/512, LAN and other-save isolation");
 }
}
