package com.guardianvillager.combat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Bounded rotating FIFO of already-selected targets. No entity/world writes here. Integrated QA only. */
public final class ScopedPig2End {
    private static final String PIG2="kakiku.pig2mod.entity.Pig2";
    private static final int MAX_ACTIVE=32, PER_TICK=2;
    private static final long STALE=30_000_000_000L, CLIENT_WAIT=5_000_000_000L;
    private static final Map<UUID,Ticket> tickets=new LinkedHashMap<>();
    private static final Map<UUID,WeakReference<Object>> blocked=new LinkedHashMap<>();
    private static final Map<Object,Long> scheduled=new WeakHashMap<>();
    private static final Map<Object,Long> postBudget=new WeakHashMap<>();
    private static final ArrayList<PostCheck> posts=new ArrayList<>();
    private static final Class<?>[] NONE={};
    private static boolean warned;
    private static long lastOverflow;
    private ScopedPig2End(){}
    private static final class Ticket {
        final WeakReference<Object> target,level;
        final int id; final UUID uuid;
        final long firstSeen=System.nanoTime();long lastSeen=firstSeen,eligibleTick=Long.MIN_VALUE,notBefore,readyAt;
        int failures;
        WeakReference<Object> clientTarget=new WeakReference<>(null);boolean claimed,ready,clientClaimed,clientVerified,serverFinished;
        boolean terminalInconclusive,recoveryNoopLogged;
        Ticket(Object e,Object l,int i,UUID u){target=new WeakReference<>(e);level=new WeakReference<>(l);id=i;uuid=u;}
    }
    public static boolean applies(Object entity){return entity!=null&&PIG2.equals(entity.getClass().getName());}
    private static boolean kind(Object value,String name){if(value==null)return false;for(Class<?> c=value.getClass();c!=null;c=c.getSuperclass())if(c.getName().equals(name))return true;return false;}
    private static Object call(Object owner,String name,Class<?>[] types,Object... args)throws ReflectiveOperationException{Method m=owner.getClass().getMethod(name,types);return m.invoke(owner,args);}
    private static int id(Object e)throws ReflectiveOperationException{return (Integer)call(e,"m_19879_",NONE);}
    private static UUID uuid(Object e)throws ReflectiveOperationException{return (UUID)call(e,"m_20148_",NONE);}
    private static Object level(Object e)throws ReflectiveOperationException{return call(e,"m_9236_",NONE);}
    private static boolean qa(Object l)throws ReflectiveOperationException{
        if(!kind(l,"net.minecraft.server.level.ServerLevel"))return false;
        Object server=call(l,"m_7654_",NONE);
        return QaSwordScope.isQaServer(server);
    }
    public static boolean enabled(Object e){if(!applies(e))return false;try{return qa(level(e));}catch(Throwable ex){warning(ex);return false;}}
    private static Object byId(Object l,int i)throws ReflectiveOperationException{return call(l,"m_6815_",new Class<?>[]{int.class},i);}
    private static Object byUuid(Object l,UUID u)throws ReflectiveOperationException{return call(l,"m_8791_",new Class<?>[]{UUID.class},u);}
    private static void cleanup(){
        long now=System.nanoTime();blocked.values().removeIf(ref->ref.get()==null);
        tickets.values().removeIf(t->t.level.get()==null||(!t.claimed&&t.target.get()==null)||(t.serverFinished&&(t.clientVerified||now-t.readyAt>=CLIENT_WAIT))||(!t.claimed&&now-t.lastSeen>=STALE));
    }
    private static void warning(Throwable e){if(e instanceof VirtualMachineError fatal)throw fatal;if(!warned){warned=true;TargetDiagnostics.note("scoped end unavailable: "+e);}}
    private static void retry(Ticket t,String why){
        t.claimed=false;t.ready=false;t.clientClaimed=false;t.clientVerified=false;t.clientTarget.clear();t.serverFinished=false;t.terminalInconclusive=false;t.recoveryNoopLogged=false;t.eligibleTick=Long.MIN_VALUE;t.failures++;
        // 0.5, 1, 2, 4, 8 seconds capped; keep the still-selected target rather than spinning.
        t.notBefore=System.nanoTime()+(500_000_000L<<Math.min(t.failures-1,4));
        tickets.remove(t.uuid);tickets.put(t.uuid,t);
        if(t.failures<=3||t.failures%10==0)TargetDiagnostics.note("scoped end deferred id="+t.id+" uuid="+t.uuid+" failures="+t.failures+" reason="+why);
    }
    /** Normal contact selector already admitted this target. Try stock discard, not old extreme-position trick. */
    public static boolean contact(Object e){
        if(!applies(e))return false;
        if(!enabled(e))return true; // never send protected Pig2 into the legacy raw-position path outside scope
        // No raw-position or direct-storage fallback for a protected target. With no
        // officially initialized bridge, the bounded ordinary auto-sword queue owns retries.
        try { if(!LatePig2Bridge.isActive(call(level(e),"m_7654_",NONE))) return true; }
        catch(Throwable ex){warning(ex);return true;}
        if(waiting(e)){arm(e);return true;}
        try{call(e,"m_146870_",NONE);}catch(Throwable ex){warning(ex);}
        arm(e);
        return true;
    }
    private static synchronized boolean waiting(Object e){try{return exactServer(e)!=null;}catch(Throwable ex){warning(ex);return false;}}
    /** Called only by existing ordinary selected-target attack after damage/discard refused. */
    public static synchronized void arm(Object e){
        if(!applies(e))return;
        cleanup();
        try{
            Object l=level(e);if(!qa(l)||!LatePig2Bridge.isActive(call(l,"m_7654_",NONE)))return;
            int i=id(e);UUID u=uuid(e);
            if(u==null||i<0||byId(l,i)!=e||byUuid(l,u)!=e)return;
            WeakReference<Object> blockedRef=blocked.get(u);if(blockedRef!=null){if(blockedRef.get()==e)return;blocked.remove(u);}
            Ticket old=tickets.get(u);
            if(old!=null){
                if(old.target.get()==e&&old.level.get()==l&&old.id==i){if(!old.claimed)old.lastSeen=System.nanoTime();return;}
                // Reused identity: old object may no longer be this indexed target. Never reuse old ticket.
                tickets.remove(u);
            }
            if(tickets.size()>=MAX_ACTIVE){long now=System.nanoTime();if(now-lastOverflow>=1_000_000_000L){lastOverflow=now;TargetDiagnostics.note("scoped end queue full; selected target will retry through ordinary contact cadence id="+i+" uuid="+u);}return;}
            tickets.put(u,new Ticket(e,l,i,u));TargetDiagnostics.note("scoped end armed id="+i+" uuid="+u+" queued="+tickets.size());
        }catch(Throwable ex){warning(ex);}
    }
    private static Ticket exactServer(Object e)throws ReflectiveOperationException{
        if(!applies(e))return null;
        Ticket t=tickets.get(uuid(e));if(t==null||t.target.get()!=e||t.level.get()!=level(e)||t.id!=id(e))return null;
        return t;
    }
    /** Rotate chosen entries even if their natural tick doesn't run; no blocked head or whole-world scan. */
    private static void schedule(Object server,long tick)throws ReflectiveOperationException{
        Long previous=scheduled.get(server);if(previous!=null&&previous==tick)return;scheduled.put(server,tick);cleanup();
        long now=System.nanoTime();int count=0;
        for(Ticket t:new ArrayList<>(tickets.values())){
            Object l=t.level.get();if(l==null||call(l,"m_7654_",NONE)!=server||t.claimed||(t.failures>0&&now-t.notBefore<0))continue;
            Object e=t.target.get();
            if(e==null||byId(l,t.id)!=e||byUuid(l,t.uuid)!=e||(Boolean)call(e,"m_213877_",NONE)){
                tickets.remove(t.uuid);TargetDiagnostics.note("scoped end stale/removed id="+t.id+" uuid="+t.uuid);continue;
            }
            t.eligibleTick=tick;tickets.remove(t.uuid);tickets.put(t.uuid,t);
            if(++count>=PER_TICK)break;
        }
    }
    public static synchronized boolean claimServer(Object e){return claim(e,"legacy-test");}
    public static synchronized boolean claimLateServer(Object e){return claim(e,"late-javaagent");}
    public static synchronized boolean waitingOrBlocked(Object e){try{cleanup();Ticket t=exactServer(e);if(t!=null){if(!t.claimed)t.lastSeen=System.nanoTime();return true;}WeakReference<Object> ref=blocked.get(uuid(e));return ref!=null&&ref.get()==e;}catch(Throwable ex){warning(ex);return false;}}
    private static boolean claim(Object e,String route){
        if(tickets.isEmpty()||!applies(e))return false;
        try{
            Ticket existing=exactServer(e);if(existing==null||existing.claimed)return false;Object l=existing.level.get();if(!qa(l))return false;
            Object server=call(l,"m_7654_",NONE);long tick=((Integer)call(server,"m_129921_",NONE)).longValue();schedule(server,tick);
            Ticket t=exactServer(e);if(t==null||t.claimed||t.eligibleTick!=tick||byId(l,t.id)!=e||byUuid(l,t.uuid)!=e)return false;
            t.claimed=true;TargetDiagnostics.note("scoped end claimed route="+route+" id="+t.id+" uuid="+t.uuid);return true;
        }catch(Throwable ex){warning(ex);return false;}
    }
    public static synchronized void ready(Object e){try{Ticket t=exactServer(e);if(t!=null&&t.claimed){t.ready=true;t.readyAt=System.nanoTime();capture(e,t);}}catch(Throwable ex){warning(ex);}}
    private static void block(Ticket t,String why){if(blocked.size()>=64&&!blocked.containsKey(t.uuid))blocked.remove(blocked.keySet().iterator().next());blocked.put(t.uuid,new WeakReference<>(t.target.get()));t.terminalInconclusive=true;t.serverFinished=true;t.readyAt=System.nanoTime();TargetDiagnostics.note("scoped end terminal inconclusive for exact object id="+t.id+" uuid="+t.uuid+" reason="+why); }
    private static void retireInconclusive(Object e){for(Ticket t:tickets.values())if(t.target.get()==e){block(t,"reflection unavailable");return;}}
    public static synchronized void inconclusive(Object e,String why){for(Ticket t:tickets.values())if(t.target.get()==e){block(t,why);return;}}
    public static synchronized void abort(Object e,String why){try{Ticket t=exactServer(e);if(t!=null){posts.removeIf(p->p.uuid.equals(t.uuid)&&p.level.get()==t.level.get());retry(t,why);}}catch(Throwable ex){retireInconclusive(e);warning(ex);}}
    public static synchronized void discardFailure(Object e,Throwable ex){if(ex instanceof VirtualMachineError fatal)throw fatal;try{Ticket t=exactServer(e);if(t!=null&&(t.failures<3||t.failures%10==0))TargetDiagnostics.note("scoped end stock discard failed id="+t.id+" uuid="+t.uuid+" "+ex.getClass().getName());}catch(Throwable err){warning(err);}}
    /**
     * Read-only recovery mark for the exact selected object, distinct from a
     * type ban or a client/render hide. Partial indexes, aliases, rollback and
     * a revoked/foreign session always keep the original method running.
     */
    public static synchronized boolean suppressRecovery(Object candidate) {
        try {
            if (!applies(candidate) || !(candidate instanceof Entity entity)
                    || candidate.getClass().getClassLoader()!=ScopedPig2End.class.getClassLoader()
                    || !(entity.m_9236_() instanceof ServerLevel l)) return false;
            Object server=l.m_7654_();
            if (!QaSwordScope.isQaServer(server) || !LatePig2Bridge.isActive(server)) return false;
            Ticket t=exactServer(candidate);
            if (t==null || !t.claimed || !t.ready || t.terminalInconclusive
                    || t.level.get()!=l || t.id<0 || t.uuid==null) return false;
            if (t.serverFinished && (t.clientVerified || System.nanoTime()-t.readyAt>=CLIENT_WAIT)) return false;
            WeakReference<Object> terminal=blocked.get(t.uuid);
            if (terminal!=null && terminal.get()==candidate) return false;
            Object a=l.m_6815_(t.id),b=l.m_8791_(t.uuid);
            boolean removed=entity.m_213877_();
            if (!((a==entity && b==entity && !removed) || (a==null && b==null && removed))) return false;
            if (!QaSwordScope.isQaServer(server) || !LatePig2Bridge.isActive(server)) return false;
            if (!t.recoveryNoopLogged) {
                t.recoveryNoopLogged=true;
                try {
                    TargetDiagnostics.note("RECOVERY_NOOP_MYREVIVE id="+t.id+" uuid="+t.uuid);
                } catch (VirtualMachineError | ThreadDeath fatal) {
                    throw fatal;
                } catch (Throwable ignored) { /* telemetry cannot alter the guard decision */ }
            }
            return true;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Throwable unavailable) {
            return false;
        }
    }

    /** Return true only if old exact object remains indexed twice and not removed: safe rollback. */
    public static synchronized boolean completeServer(Object e){
        try{
            Ticket t=exactServer(e);if(t==null)return false;
            Object l=t.level.get();Object a=byId(l,t.id),b=byUuid(l,t.uuid);
            boolean removed=(Boolean)call(e,"m_213877_",NONE);
            TargetDiagnostics.note("scoped end server id="+t.id+" uuid="+t.uuid+" absentId="+(a==null)+" absentUuid="+(b==null)+" removed="+removed+" (client/replacement still require check)");
            if(a==e&&b==e&&!removed){posts.removeIf(p->p.uuid.equals(t.uuid)&&p.level.get()==l);retry(t,"stock discard did not remove exact target");return true;}
            if(a!=null||b!=null||!removed){block(t,"partial/replaced state, no retry or false PASS");return false;}
            t.serverFinished=true;t.readyAt=System.nanoTime();
            // Exact server-side absence is evidence, not a kill/client/replacement PASS.
            // Telemetry cannot change the existing ticket result or postchecks.
            try {
                if (e instanceof Entity entity && l instanceof ServerLevel serverLevel) {
                    RecoveryLedger.noteVerifiedRemoval(serverLevel.m_7654_(),serverLevel,entity,
                        t.id,t.uuid,QaSwordScope.typeId(entity),RecoveryLedger.SCOPED);
                }
            } catch (VirtualMachineError | ThreadDeath fatal) {
                throw fatal;
            } catch (Throwable ignored) { /* existing ticket result and postchecks remain unchanged */ }
            return false;
        }catch(Throwable ex){retireInconclusive(e);warning(ex);return false;}
    }
    private static final class PostCheck {
        final WeakReference<Object> level;final UUID uuid;final int id;final long at;
        final double x,y,z;final Set<String> baseline;final Class<?> type;int phase;
        PostCheck(Object l,Ticket t,long at,double x,double y,double z,Class<?> type,Set<String> baseline){this.level=new WeakReference<>(l);uuid=t.uuid;id=t.id;this.at=at;this.x=x;this.y=y;this.z=z;this.type=type;this.baseline=baseline;}
    }
    private static double coordinate(Object e,String name)throws ReflectiveOperationException{return (Double)call(e,name,NONE);}
    private static Set<String> region(Object l,double x,double y,double z,Class<?> type)throws ReflectiveOperationException{
        Class<?> boxType=Class.forName("net.minecraft.world.phys.AABB",false,l.getClass().getClassLoader());
        Object box=boxType.getConstructor(double.class,double.class,double.class,double.class,double.class,double.class).newInstance(x-64,y-64,z-64,x+64,y+64,z+64);
        java.util.function.Predicate<Object> filter=ScopedPig2End::applies;
        Set<String> ids=new TreeSet<>();Object values=call(l,"m_6443_",new Class<?>[]{Class.class,boxType,java.util.function.Predicate.class},type,box,filter);
        if(!(values instanceof Iterable<?> items))return null;
        int visited=0;for(Object e:items){if(++visited>128)return null;if(!applies(e))continue;
            ids.add(id(e)+"/"+uuid(e));
        }return ids;
    }
    private static void capture(Object e,Ticket t){
        posts.removeIf(p->p.level.get()==null);if(posts.size()>=8){TargetDiagnostics.note("scoped end postcheck skipped: cap reached id="+t.id+" uuid="+t.uuid);return;}
        try{Object l=t.level.get();double x=coordinate(e,"m_20185_"),y=coordinate(e,"m_20186_"),z=coordinate(e,"m_20189_");Set<String> initial=region(l,x,y,z,e.getClass());
            if(initial==null){TargetDiagnostics.note("scoped end postcheck baseline incomplete id="+t.id+" uuid="+t.uuid);return;}
            posts.add(new PostCheck(l,t,(Long)call(l,"m_46467_",NONE),x,y,z,e.getClass(),initial));
        }catch(Throwable ex){warning(ex);}
    }
    /** Bounded read-only post-attack local region observation. New same-type entity is not proof of respawn. */
    public static synchronized void verifyStep(Object level){
        if(posts.isEmpty())return;
        int[] delays={1,20,100};
        for(PostCheck p:new ArrayList<>(posts)){
            if(p.level.get()==null){posts.remove(p);continue;}if(level!=p.level.get())continue;
            try{long elapsed=(Long)call(level,"m_46467_",NONE)-p.at;if(elapsed<delays[p.phase])continue;
                Object server=call(level,"m_7654_",NONE);long tick=((Integer)call(server,"m_129921_",NONE)).longValue();Long spent=postBudget.get(server);if(spent!=null&&spent==tick)return;postBudget.put(server,tick);
                Set<String> current=region(level,p.x,p.y,p.z,p.type);if(current==null){TargetDiagnostics.note("scoped end postcheck incomplete id="+p.id+" uuid="+p.uuid);posts.remove(p);continue;}
                Set<String> added=new TreeSet<>(current);added.removeAll(p.baseline);Set<String> absent=new TreeSet<>(p.baseline);absent.removeAll(current);
                TargetDiagnostics.note("scoped end postcheck requested+"+delays[p.phase]+" observed+"+elapsed+" id="+p.id+" uuid="+p.uuid+" absentId="+(byId(level,p.id)==null)+" absentUuid="+(byUuid(level,p.uuid)==null)+" newSameType="+added+" absentSameType="+absent+" (not proof of respawn)");
                int requested=p.phase;while(p.phase<delays.length&&elapsed>=delays[p.phase])p.phase++;if(p.phase-requested>1)TargetDiagnostics.note("scoped end postcheck missed "+(p.phase-requested-1)+" intermediate sample(s) id="+p.id+" uuid="+p.uuid);
                if(p.phase>=delays.length)posts.remove(p);return;
            }catch(Throwable ex){posts.remove(p);warning(ex);}
        }
    }
    private static Object currentClientServer(Object e)throws ReflectiveOperationException{Class<?> mc=Class.forName("net.minecraft.client.Minecraft",false,e.getClass().getClassLoader());Object instance=mc.getMethod("m_91087_").invoke(null);return instance==null?null:call(instance,"m_91092_",NONE);}
    private static boolean belongs(Object l,Object server){if(l==null)return true;try{return call(l,"m_7654_",NONE)==server;}catch(Throwable ex){return false;}}
    public static synchronized void clearForServer(Object server){tickets.values().removeIf(t->belongs(t.level.get(),server));posts.removeIf(p->belongs(p.level.get(),server));blocked.values().removeIf(ref->{Object e=ref.get();if(e==null)return true;try{return belongs(level(e),server);}catch(Throwable ex){return true;}});scheduled.remove(server);postBudget.remove(server);}
    public static synchronized void verifyClient(Object clientLevel,int id){
        for(Ticket t:tickets.values())if(t.id==id&&t.clientClaimed&&!t.clientVerified){
            Object e=t.clientTarget.get();if(e==null)continue;
            try{if(level(e)!=clientLevel||currentClientServer(e)!=call(t.level.get(),"m_7654_",NONE))continue;
                boolean absent=byId(clientLevel,id)==null,removed=(Boolean)call(e,"m_213877_",NONE);
                TargetDiagnostics.note("scoped end client result id="+id+" uuid="+t.uuid+" absentId="+absent+" removed="+removed);if(absent&&removed)t.clientVerified=true;return;
            }catch(Throwable failure){warning(failure);return;}
        }
    }
    /** Integrated client ordinary packet; only matching ticket + exact ID/UUID, never other mobs. */
    public static synchronized boolean claimClient(Object e,Object reason){
        cleanup();if(tickets.isEmpty()||!applies(e)||!(reason instanceof Enum<?> value)||!"DISCARDED".equals(value.name()))return false;
        try{
            Object clientLevel=level(e);if(!kind(clientLevel,"net.minecraft.client.multiplayer.ClientLevel"))return false;
            Ticket t=tickets.get(uuid(e));if(t==null||!t.ready||t.clientClaimed||t.id!=id(e)||t.target.get()==e||currentClientServer(e)!=call(t.level.get(),"m_7654_",NONE)||!java.util.Objects.equals(call(t.level.get(),"m_46472_",NONE),call(clientLevel,"m_46472_",NONE)))return false;
            t.clientClaimed=true;t.clientTarget=new WeakReference<>(e);TargetDiagnostics.note("scoped end matching client removal id="+t.id+" uuid="+t.uuid);return true;
        }catch(Throwable ex){warning(ex);return false;}
    }
}