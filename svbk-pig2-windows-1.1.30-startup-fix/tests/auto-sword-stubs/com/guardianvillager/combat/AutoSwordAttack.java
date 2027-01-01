package com.guardianvillager.combat;
import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
/** Test double: exercises actual queue decisions, not game removal. */
public final class AutoSwordAttack {
 public enum Outcome {REMOVED,PENDING,RETRY,STALE}
 public static final Map<UUID,Integer> attempts=new HashMap<>();
 public static final Set<UUID> permanent=new HashSet<>(),pending=new HashSet<>();
 public static int calls, staleCalls;
 public static final List<Entity> order=new ArrayList<>();
 public static void reset(){attempts.clear();permanent.clear();pending.clear();order.clear();calls=0;staleCalls=0;}
 public static Outcome attack(ServerLevel l,Entity e){
  calls++;
  if(e.level!=l||e.removed||l.m_6815_(e.id)!=e||l.m_8791_(e.uuid)!=e){staleCalls++;return Outcome.STALE;}
  order.add(e);attempts.merge(e.uuid,1,Integer::sum);
  if(permanent.contains(e.uuid))return Outcome.RETRY;
  if(pending.contains(e.uuid)){if(e instanceof net.minecraft.world.entity.LivingEntity living)living.dead=true;return Outcome.PENDING;}
  l.remove(e);return Outcome.REMOVED;
 }
}