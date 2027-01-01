import com.guardianvillager.combat.*;
import kakiku.pig2mod.entity.Pig2;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.*;
public final class LateAgentHookSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static boolean exact(Pig2 p){return Pig2.LIVE.stream().anyMatch(x->x==p);}
 static boolean untouched(Pig2 p){return p.f_146795_==null&&p.f_146801_==EntityInLevelCallback.f_156799_&&!p.ending&&p.backup.calls==0;}
 static boolean claim(Pig2 p){return LatePig2Hook.claimAndPrepare(p,p.ending,Pig2.LIVE,p.backup,false);}
 static void stock(Pig2 p,int mode){p.ending=true;LatePig2Hook.ready(p);p.f_146795_=Entity.RemovalReason.DISCARDED;p.backup.mode=mode;p.backup.m_142472_(Entity.RemovalReason.DISCARDED);}
 public static void main(String[] args){
  ServerLevel l=new ServerLevel();Pig2 target=new Pig2(l,1),peer=new Pig2(l,2);check(claim(target)&&!exact(target)&&exact(peer)&&untouched(peer)&&untouched(target),"only exact membership removed at claim");
  stock(target,0);LatePig2Hook.finish(target,null);check(ScopedPig2End.success==1&&l.m_6815_(1)==null&&l.m_8791_(target.uuid)==null&&exact(peer),"success proof exact both absent and removed");
  Pig2 partial=new Pig2(l,3);check(claim(partial),"partial fixture claimed");stock(partial,2);LatePig2Hook.finish(partial,null);check(ScopedPig2End.inconclusive==1&&!exact(partial)&&l.m_8791_(partial.uuid)==partial,"partial callback terminal no rollback");
  Pig2 thrown=new Pig2(l,4);check(claim(thrown),"throw fixture claimed");try{stock(thrown,3);throw new AssertionError("fixture failed to throw");}catch(IllegalStateException err){LatePig2Hook.finish(thrown,err);}check(ScopedPig2End.inconclusive==2&&ScopedPig2End.failed==1&&!exact(thrown),"callback failure terminal");
  Pig2 unarmed=new Pig2(l,5);ScopedPig2End.allowed=false;check(!claim(unarmed)&&untouched(unarmed)&&exact(unarmed),"no ticket no change");ScopedPig2End.allowed=true;
  Pig2 foreign=new Pig2(l,6);l.qa=false;check(!claim(foreign)&&untouched(foreign)&&exact(foreign),"wrong QA no change");l.qa=true;l.server.active=false;check(!claim(foreign)&&untouched(foreign)&&exact(foreign),"inactive bridge no change");l.server.active=true;
  Pig2 malformed=new Pig2(l,7);check(!LatePig2Hook.claimAndPrepare(malformed,false,new HashSet<>(Pig2.LIVE),malformed.backup,false)&&exact(malformed),"unknown set rejected");
  ServerLevel other=new ServerLevel();Pig2 actual=new Pig2(l,8),aliasId=new Pig2(other,8,new UUID(2,8));check(!exact(aliasId)&&Pig2.LIVE.contains(aliasId),"fixture numeric-ID equality");check(!claim(aliasId)&&untouched(aliasId)&&exact(actual)&&untouched(actual),"equal ID alias rejected");
  UUID shared=new UUID(91,9);Pig2 a=new Pig2(l,9,shared),b=new Pig2(other,10,shared);check(!claim(a)&&exact(a)&&exact(b)&&untouched(a)&&untouched(b),"UUID alias rejected");
  Pig2 wrongTracker=new Pig2(l,11);l.chunk.f_8325_.f_140150_.put(11,new ServerLevel.Tracked(peer));check(!claim(wrongTracker)&&exact(wrongTracker)&&untouched(wrongTracker),"wrong tracker refused prior commit");
  Pig2 client=new Pig2(other,12);client.side=new ClientLevel();Minecraft.active=l.server;ScopedPig2End.clientApproved=false;check(!LatePig2Hook.claimClient(client,Entity.RemovalReason.DISCARDED),"no client ticket");ScopedPig2End.clientApproved=true;check(LatePig2Hook.claimClient(client,Entity.RemovalReason.DISCARDED),"matched client ticket");LatePig2Hook.verifyClient(client);check(ScopedPig2End.verified==1,"exact client observation");l.server.active=false;check(!LatePig2Hook.claimClient(client,Entity.RemovalReason.DISCARDED),"closed client session rejected");
  l.server.active=true;ScopedPig2End.recoveryApproved=true;check(LatePig2Hook.suppressRecovery(peer)&&ScopedPig2End.recoveryChecks==1,"exact running server hook delegate");ScopedPig2End.recoveryApproved=false;check(!LatePig2Hook.suppressRecovery(peer),"unapproved ticket true");ScopedPig2End.recoveryApproved=true;l.server.active=false;check(!LatePig2Hook.suppressRecovery(peer)&&!LatePig2Hook.suppressRecovery(client)&&ScopedPig2End.recoveryChecks==2,"inactive/client hooks reached delegate");check(untouched(peer)&&exact(peer),"unselected peer unchanged");
  System.out.println("PASS actual LatePig2Hook + preflight: exact membership commit, success proof, partial/throw terminal, ticket/QA/bridge/unknown-set/ID+UUID alias/tracker rejection, exact client gate; synthetic only");
 }
}