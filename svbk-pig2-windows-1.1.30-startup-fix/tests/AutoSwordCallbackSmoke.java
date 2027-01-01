import com.guardianvillager.combat.*;
import java.util.UUID;
import kakiku.pig2mod.entity.Pig2;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityInLevelCallback;
public final class AutoSwordCallbackSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static boolean liveExact(Pig2 p){return Pig2.LIVE.stream().anyMatch(x->x==p);}
 static boolean unmutated(Pig2 p){return p.f_146795_==null&&p.f_146801_==EntityInLevelCallback.f_156799_&&!p.ending&&p.backup.calls==0;}
 static boolean unchanged(Pig2 p){return p.level.m_6815_(p.id)==p&&p.level.m_8791_(p.uuid)==p&&unmutated(p)&&liveExact(p);}
 public static void main(String[] args){
  ServerLevel l=new ServerLevel();Pig2 p=new Pig2(l,1),peer=new Pig2(l,2);check(ScopedPig2Callback.tryEnd(p),"stock callback success");check(l.m_6815_(1)==null&&l.m_8791_(p.uuid)==null&&p.ending&&!liveExact(p)&&ScopedPig2End.success==1,"selected complete");check(unchanged(peer),"peer untouched");
  Pig2 pre=new Pig2(l,3);pre.lieEnding=true;check(!ScopedPig2Callback.tryEnd(pre)&&unchanged(pre)&&ScopedPig2End.abort==1,"pre-callback ending verification failure rolls back");
  Pig2 noop=new Pig2(l,4);noop.backup.mode=1;check(!ScopedPig2Callback.tryEnd(noop)&&noop.backup.calls==1&&noop.ending&&!liveExact(noop)&&ScopedPig2End.inconclusive==1,"no-op callback terminal; no rollback after potential side effects");
  Pig2 rejected=new Pig2(l,5);rejected.backup.mode=3;check(!ScopedPig2Callback.tryEnd(rejected)&&rejected.backup.calls==1&&rejected.ending&&!liveExact(rejected)&&ScopedPig2End.inconclusive==2,"exception callback terminal; no unsafe rollback");
  Pig2 partial=new Pig2(l,6);partial.backup.mode=2;check(!ScopedPig2Callback.tryEnd(partial)&&l.m_6815_(6)==null&&l.m_8791_(partial.uuid)==partial&&ScopedPig2End.inconclusive==3,"partial no unsafe restore");
  Pig2 uncertain=new Pig2(l,7);uncertain.backup.mode=1;l.trackingUnavailable=true;check(!ScopedPig2Callback.tryEnd(uncertain)&&unchanged(uncertain)&&ScopedPig2End.inconclusive==3,"missing tracker rejects preflight before any writes");
  l.trackingUnavailable=false;
  Pig2 stale=new Pig2(l,8);Pig2.LIVE.removeIf(x->x==stale);Pig2 replacement=new Pig2(l,8);check(!ScopedPig2Callback.tryEnd(stale)&&unmutated(stale),"stale object no callback/writes");
  ServerLevel nonqa=new ServerLevel();nonqa.qa=false;Pig2 outside=new Pig2(nonqa,90);check(!ScopedPig2Callback.tryEnd(outside)&&unchanged(outside),"non-QA no callback/writes");
  // Same entity ID in another dimension; HashSet.contains reports true for wrong object.
  ServerLevel other=new ServerLevel();Pig2 existing=new Pig2(l,10),equalIdAlias=new Pig2(other,10,UUID.randomUUID());
  check(Pig2.LIVE.contains(equalIdAlias)&&!liveExact(equalIdAlias),"fixture must model numeric-ID equals");
  int abortBefore=ScopedPig2End.abort;
  check(!ScopedPig2Callback.tryEnd(equalIdAlias)&&unmutated(equalIdAlias)&&unchanged(existing)&&ScopedPig2End.abort>abortBefore,"equal-ID alias preflight refuses without touching actual membership");
  // Exact selected object exists in set but another live object shares its UUID (e.g. cross-level replacement).
  UUID shared=UUID.randomUUID();Pig2 a=new Pig2(l,11,shared),b=new Pig2(other,12,shared);
  check(liveExact(a)&&liveExact(b),"fixture has both exact live members");
  check(!ScopedPig2Callback.tryEnd(a)&&unchanged(a)&&unchanged(b),"same UUID different object alias refuses before writes");
  Pig2 wrongTracked=new Pig2(l,13);l.chunk.f_8325_.f_140150_.put(13,new ServerLevel.Tracked(peer));check(!ScopedPig2Callback.tryEnd(wrongTracked)&&unchanged(wrongTracked),"tracker same ID wrong object rejected preflight");Pig2 wrongTick=new Pig2(l,14);l.f_143243_.f_156903_.put(14,peer);check(!ScopedPig2Callback.tryEnd(wrongTick)&&unchanged(wrongTick),"tick same ID wrong object rejected preflight");check(unchanged(peer)&&unchanged(replacement),"peer/replacement still untouched");Pig2 client=new Pig2(other,15);ScopedPig2Callback.clientEnd(client,kakiku.pig2mod.entity.Pig2.RemovalReason.DISCARDED);check(!client.ending,"client with no exact ticket untouched");ScopedPig2End.clientApproved=true;ScopedPig2Callback.clientEnd(client,kakiku.pig2mod.entity.Pig2.RemovalReason.DISCARDED);check(client.ending&&client.f_146795_==null&&unchanged(peer),"matched client changes only exact ending flag");
  System.out.println("PASS actual ScopedPig2Callback: exact success, pre-callback rollback, terminal after callback, equal-ID and UUID alias rejection, stale/other-world untouched; reflection fixture only");
 }
}