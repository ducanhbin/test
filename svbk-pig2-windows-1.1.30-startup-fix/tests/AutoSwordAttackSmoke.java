import com.guardianvillager.combat.*;
import com.guardianvillager.combat.AutoSwordAttack.Outcome;
import java.nio.file.*;import java.util.*;
import kakiku.pig2mod.entity.Pig2;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
public final class AutoSwordAttackSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}static UUID u(long n){return new UUID(99,n);}
 static Mob add(ServerLevel l,int n){Mob m=new Mob(l,n,u(n),"test:mob");l.add(m);return m;}
 public static void main(String[] args)throws Exception{
  Path home=LateLocalTestPaths.profile();Path path=Files.createDirectories(home.resolve("saves/Ordinary Local Save"));Path other=Files.createDirectories(home.resolve("outside-not-local"));
  QaSwordScope.configure(home);IntegratedServer qa=new IntegratedServer(path,"My arbitrary display name");ServerLevel l=new ServerLevel(qa,"overworld");check(QaSwordScope.begin(qa),"QA session");
  IntegratedServer main=new IntegratedServer(other,"My arbitrary display name");ServerLevel ml=new ServerLevel(main,"overworld");
  Mob nonQa=add(ml,1);check(AutoSwordAttack.attack(ml,nonQa)==Outcome.STALE&&nonQa.mutations==0,"non-QA no mutation");
  Player player=new Player(l,2,u(2));l.add(player);check(AutoSwordAttack.attack(l,player)==Outcome.STALE&&player.mutations==0,"player no mutation");
  Mob old=add(l,3);Mob replacement=new Mob(l,3,u(3),"test:mob");l.add(replacement);
  check(AutoSwordAttack.attack(l,old)==Outcome.STALE&&old.mutations==0&&replacement.mutations==0,"ID+UUID reused object never attacked");
  Mob hurtSwap=add(l,4);Mob swap=new Mob(l,4,u(4),"test:mob");hurtSwap.afterHurt=()->l.add(swap);
  int fallbackBefore=GenericRemovalFallback.calls;
  check(AutoSwordAttack.attack(l,hurtSwap)==Outcome.STALE&&hurtSwap.mutations==1&&swap.mutations==0&&GenericRemovalFallback.calls==fallbackBefore,"replacement during hurt stops later stages");
  Mob ordinary=add(l,5);ordinary.removeOnHurt=true;
  check(AutoSwordAttack.attack(l,ordinary)==Outcome.REMOVED&&ordinary.mutations==1&&l.m_6815_(5)==null,"normal hurt remove");
  Mob dead=add(l,6);dead.dieOnHurt=true;
  check(AutoSwordAttack.attack(l,dead)==Outcome.PENDING&&dead.mutations==1&&l.m_6815_(6)==dead,"death animation not false removal");
  Mob fallback=add(l,7);fallback.fallbackRemove=true;
  check(AutoSwordAttack.attack(l,fallback)==Outcome.REMOVED&&GenericRemovalFallback.calls==fallbackBefore+1,"existing exact fallback last");
  Pig2 pig=new Pig2(l,8,u(8));l.add(pig);
    LatePig2Bridge.active=false;check(AutoSwordAttack.attack(l,pig)==Outcome.RETRY&&ScopedPig2End.arms==0&&ScopedPig2Callback.calls==0&&pig.hurtCalls==1&&pig.discardCalls==1&&GenericRemovalFallback.calls==fallbackBefore+1,"dormant embedded agent protected ordinary refusal is RETRY, no ticket/raw");
  check(TargetDiagnostics.notes.stream().anyMatch(x->x.contains("protected:forge-only-ordinary-refused")),"explicit protected-unavailable trace missing");
  Pig2 stalePig=new Pig2(l,9,u(9));l.add(stalePig);Pig2 pigReplace=new Pig2(l,9,u(9));stalePig.afterHurt=()->l.add(pigReplace);check(AutoSwordAttack.attack(l,stalePig)==Outcome.STALE&&stalePig.hurtCalls==1&&stalePig.discardCalls==0&&pigReplace.mutations==0&&ScopedPig2End.arms==0,"Pig2 replacement after hurt stops discard and ticket");
  LatePig2Bridge.active=true;Pig2 official=new Pig2(l,10,u(10));l.add(official);check(AutoSwordAttack.attack(l,official)==Outcome.PENDING&&ScopedPig2End.arms==1&&official.hurtCalls==1&&official.discardCalls==1,"official active bridge retains exact ticket route");
  ScopedPig2End.waiting=true;Pig2 existing=new Pig2(l,11,u(11));l.add(existing);check(AutoSwordAttack.attack(l,existing)==Outcome.PENDING&&existing.mutations==0&&ScopedPig2End.arms==1,"active existing ticket not repeated");
  LatePig2Bridge.active=false;check(AutoSwordAttack.attack(l,existing)==Outcome.RETRY&&existing.hurtCalls==1&&existing.discardCalls==1&&ScopedPig2End.arms==1,"inactive bridge ignores stale waiting flag");
  System.out.println("PASS actual AutoSwordAttack: non-QA/player/stale untouched, ID+UUID replacement between stages, ordinary removal, indexed death PENDING, exact fallback and Pig2 route");
 }
}