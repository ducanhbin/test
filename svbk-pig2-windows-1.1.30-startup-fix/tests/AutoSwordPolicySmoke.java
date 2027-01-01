import com.guardianvillager.combat.*;
import java.nio.file.*;import java.util.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
public final class AutoSwordPolicySmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static UUID u(long n){return new UUID(17,n);}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile();Path path=Files.createDirectories(home.resolve("saves/Ordinary Local Save"));Path other=Files.createDirectories(home.resolve("outside-main-not-save"));
  QaSwordScope.configure(home);
  IntegratedServer qa=new IntegratedServer(path,"My arbitrary display name");ServerLevel l=new ServerLevel(qa,"overworld");
  IntegratedServer main=new IntegratedServer(other,"My arbitrary display name");ServerLevel mainL=new ServerLevel(main,"overworld");
  check(!QaSwordScope.isQaServer(qa),"no lazy arm");check(!QaSwordScope.begin(main),"wrong path");
  check(QaSwordScope.begin(qa)&&QaSwordScope.isQaServer(qa)&&!QaSwordScope.isQaServer(main),"exact generation");
  check(QaSwordScope.eligible(new Mob(l,1,u(1),"minecraft:zombie")),"ordinary Mob admitted");
  check(!QaSwordScope.eligible(new Player(l,2,u(2))),"Player excluded");
  check(!QaSwordScope.eligible(new Marker(l,3,u(3))),"Marker excluded");
  check(!QaSwordScope.eligible(new Entity(l,4,u(4),"minecraft:item")),"nonmob excluded");
  check(!QaSwordScope.eligible(new Mob(l,5,u(5),"guardianvillager:projection")),"own namespace");
  check(!QaSwordScope.eligible(new TamableAnimal(l,6,u(6),"minecraft:wolf",u(99))),"owned pet excluded");
  check(!QaSwordTypeData.isReady(qa),"not ready before init");QaSwordTypeData.init(qa);check(QaSwordTypeData.isReady(qa)&&!QaSwordTypeData.isReady(main),"readiness scoped to one server");check(l.storage.accessCount==1,"single SavedData get");
  check(!QaSwordTypeData.record(main,"minecraft:zombie"),"wrong world cannot record");check(mainL.storage.accessCount==0,"wrong world data untouched");
  check(!QaSwordTypeData.record(qa,"NOT VALID"),"malformed type rejected");check(!QaSwordTypeData.record(qa,"minecraft:player")&&!QaSwordTypeData.record(qa,"minecraft:marker"),"player and marker never persist");
  check(QaSwordTypeData.record(qa,"minecraft:zombie")&&QaSwordTypeData.isBannedCached(qa,"minecraft:zombie"),"record/query");
  check(QaSwordTypeData.record(qa,"minecraft:zombie")&&QaSwordTypeData.size(qa)==1,"idempotent record");
  check(l.storage.cache.values().iterator().next().dirtyCount==1,"mark dirty only once");
  QaSwordScope.reset(main);QaSwordTypeData.clear(main);check(QaSwordScope.isQaServer(qa)&&QaSwordTypeData.isBannedCached(qa,"minecraft:zombie"),"wrong server cannot clear active session");
  DimensionDataStorage persisted=l.storage.reopen();QaSwordTypeData.clear(qa);QaSwordScope.reset(qa);
  check(!QaSwordTypeData.isReady(qa)&&!QaSwordTypeData.isBannedCached(qa,"minecraft:zombie")&&!QaSwordScope.isQaServer(qa),"teardown clears runtime");
  IntegratedServer reentry=new IntegratedServer(path,"My arbitrary display name");new ServerLevel(reentry,"overworld",persisted);
  check(QaSwordScope.begin(reentry),"reenter QA");QaSwordTypeData.init(reentry);
  check(QaSwordTypeData.isBannedCached(reentry,"minecraft:zombie")&&!QaSwordTypeData.isBannedCached(qa,"minecraft:zombie"),"persistence belongs to same save but new exact session");
  check(!QaSwordTypeData.isBannedCached(main,"minecraft:zombie"),"no escaped cache");for(int i=1;i<2048;i++)check(QaSwordTypeData.record(reentry,"test:key_"+i),"type bound below cap");check(QaSwordTypeData.size(reentry)==2048&&!QaSwordTypeData.record(reentry,"test:excess"),"type cap enforced");
    // Different direct local save with the same display label must get only its own SavedData.
  DimensionDataStorage firstAgain=persisted.reopen();
  QaSwordTypeData.clear(reentry);QaSwordScope.reset(reentry);
  Path secondPath=Files.createDirectories(home.resolve("saves/Distinct Local Save"));
  IntegratedServer secondSave=new IntegratedServer(secondPath,"My arbitrary display name");ServerLevel secondL=new ServerLevel(secondSave,"overworld");
  check(QaSwordScope.begin(secondSave),"second direct save accepted");QaSwordTypeData.init(secondSave);
  check(QaSwordTypeData.isReady(secondSave)&&QaSwordTypeData.size(secondSave)==0&&!QaSwordTypeData.isBannedCached(secondSave,"minecraft:zombie"),"first save type policy did not leak");
  check(QaSwordTypeData.record(secondSave,"test:second")&&!QaSwordTypeData.isBannedCached(reentry,"test:second"),"new policy scoped exact new server");
  DimensionDataStorage secondPersist=secondL.storage.reopen();QaSwordTypeData.clear(secondSave);QaSwordScope.reset(secondSave);
  IntegratedServer back=new IntegratedServer(path,"Renamed display");new ServerLevel(back,"overworld",firstAgain);check(QaSwordScope.begin(back),"return first save with arbitrary display");QaSwordTypeData.init(back);
  check(QaSwordTypeData.isBannedCached(back,"minecraft:zombie")&&!QaSwordTypeData.isBannedCached(back,"test:second"),"first save restored only own type data");
  QaSwordTypeData.clear(back);QaSwordScope.reset(back);
  IntegratedServer secondBack=new IntegratedServer(secondPath,"Renamed other display");new ServerLevel(secondBack,"overworld",secondPersist);check(QaSwordScope.begin(secondBack),"return second save");QaSwordTypeData.init(secondBack);
  check(QaSwordTypeData.size(secondBack)==1&&QaSwordTypeData.isBannedCached(secondBack,"test:second")&&!QaSwordTypeData.isBannedCached(secondBack,"minecraft:zombie"),"second save restored only own type data");
  System.out.println("PASS actual Scope + TypeData: path/generation, excludes, persisted NBT, idempotence, dirty once, session clear/reentry, two distinct saves no type carryover");
 }
}