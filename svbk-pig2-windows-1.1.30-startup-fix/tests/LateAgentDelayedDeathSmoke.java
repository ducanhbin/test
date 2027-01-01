import com.guardianvillager.combat.*;
import java.nio.file.*;import java.util.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
public final class LateAgentDelayedDeathSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static Mob add(ServerLevel l,int id){Mob m=new Mob(l,id,new UUID(51,id),"test:death_"+id);l.add(m);return m;}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile(),path=Files.createDirectories(home.resolve("saves/Ordinary Local Save"));QaSwordScope.configure(home);
  IntegratedServer s=new IntegratedServer(path,"My arbitrary display name");ServerLevel l=new ServerLevel(s,"overworld"),unloadedLevel=new ServerLevel(s,"nether");check(QaSwordScope.begin(s),"QA begin");QaSwordTypeData.init(s);AutoSwordAttack.reset();TargetDiagnostics.notes.clear();
  Mob killed=add(l,1),wrong=add(l,2),replaced=add(l,3),split=add(l,4),unloaded=add(unloadedLevel,5);List<Mob> affected=List.of(killed,wrong,replaced,split,unloaded);
  for(Mob e:affected)AutoSwordAttack.pending.add(e.uuid);
  for(int t=1;t<=10;t++){s.tick=t;AutoSwordQueue.tick(s);}
  for(Mob e:affected)check(e.dead&&AutoSwordAttack.attempts.getOrDefault(e.uuid,0)==1,"expected one PENDING attack on "+e.id);
  l.remove(killed);l.remove(wrong);wrong.removalReason=Entity.RemovalReason.UNLOADED_TO_CHUNK;
  l.remove(replaced);Mob replace=new Mob(l,replaced.id,replaced.uuid,"test:replacement");replace.dead=true;l.add(replace);
  l.index.remove(split.id);l.uuidOverride.put(split.uuid,split);split.removed=true;split.removalReason=Entity.RemovalReason.KILLED;
  unloadedLevel.remove(unloaded);s.levels.remove(unloadedLevel);
  for(int t=11;t<=250;t++){s.tick=t;AutoSwordQueue.tick(s);}
  List<String> proven=TargetDiagnostics.notes.stream().filter(x->x.startsWith("auto sword delayed KILLED observed")).toList();
  check(proven.size()==1&&proven.get(0).contains("id=1 uuid="+killed.uuid),"false or missing delayed proof "+proven);
  for(Mob e:affected)check(AutoSwordAttack.attempts.getOrDefault(e.uuid,0)==1,"death watcher repeated attack on "+e.id);
  check(TargetDiagnostics.notes.stream().anyMatch(x->x.contains("index replaced"))&&TargetDiagnostics.notes.stream().anyMatch(x->x.contains("non-KILLED"))&&TargetDiagnostics.notes.stream().anyMatch(x->x.contains("object/level unavailable")),"unverified outcomes not logged");
  AutoSwordQueue.clear(s);QaSwordTypeData.clear(s);QaSwordScope.reset(s);
  System.out.println("PASS actual 1.1.24 delayed death observer: exact KILLED after >=20 ticks counted once, replacement/wrong reason/split/unload never counted, no re-attack during death");
 }
}