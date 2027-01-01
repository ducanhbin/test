package com.guardianvillager.combat;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * Automatic, loaded-entity-only QA sweep. Single server-END entry point, shared
 * budget across all loaded dimensions. Discovery and attack have independent
 * budgets so an expensive or failing target cannot monopolize discovery.
 */
public final class AutoSwordQueue {
    private static final int CAPACITY=64, RETRY_SLOTS=16, COOLDOWN_CAP=256;
    private static final int SCAN_LIMIT=128, ACTION_LIMIT=2, DETAIL_LIMIT=8;
    private static final int DEATH_WATCH_CAP=64, DEATH_CHECK_LIMIT=8;
    private static final long SCAN_NS=2_000_000L;
    private static final Map<MinecraftServer,State> states=new WeakHashMap<>();

    private AutoSwordQueue(){}

    private static final class Ticket {
        final WeakReference<ServerLevel> level;
        final WeakReference<Entity> entity;
        final int id;
        final UUID uuid;
        int failures;
        long due;
        boolean recorded,recoveryPriority;
        String selectedType;
        Ticket(ServerLevel l,Entity e) {
            level=new WeakReference<>(l); entity=new WeakReference<>(e);
            id=e.m_19879_(); uuid=e.m_20148_();
        }
        boolean exact(ServerLevel l,Entity e) {
            return level.get()==l && entity.get()==e &&
                id==e.m_19879_() && uuid.equals(e.m_20148_());
        }
    }

    // Read-only evidence for an ordinary dead-but-still-indexed entity.
    // Weak ticket identity survives death animation without another attack.
    private static final class DeathWatch {
        final Ticket ticket;
        final long started;
        long due;
        DeathWatch(Ticket t,long tick){ticket=t;started=tick;due=tick+20;}
    }
    // A cursor keeps only the current loaded-entity iterator between ticks.
    // Vanilla entity updates can invalidate it; reset that dimension on failure.
    // Unload/clear releases all iterators, tickets and cooldown metadata.
    private static final class Cursor {
        final WeakReference<ServerLevel> level;
        final String label;
        Iterator<Entity> iterator;
        int scanned,queued,attempts,laps,resets;
        Cursor(ServerLevel l){level=new WeakReference<>(l);label=String.valueOf(l.m_46472_());}
        void resetWindow(){scanned=queued=attempts=laps=resets=0;}
    }

    private static final class State {
        final ArrayDeque<Ticket> queue=new ArrayDeque<>();
        final ArrayDeque<DeathWatch> deathWatches=new ArrayDeque<>();
        // Cooldown entries are *not* queued attacks. They are weak metadata to
        // avoid hammering failed targets when the small retry reserve is full.
        final LinkedHashMap<UUID,Ticket> cooldown=new LinkedHashMap<>();
        final ArrayList<Cursor> cursors=new ArrayList<>();
        int nextDim,lastActualTick;
        long serial;
        boolean tickSeen;
        int scanned,queued,attempted,removed,pending,retry,stale,parked,laps,resets,full,cut,details,suppressed,high,recordBlocked,cooldownEvicted,delayedKilled,deathUnverified,deathWatchFull,recoverySameUuid,recoveryBannedType,recoveryPromoted,recoveredBeforeProof,ledgerRecorded,ledgerRejected,ledgerErrors;
        long maxScanNs,maxStepNs;
        void resetWindow(){
            scanned=queued=attempted=removed=pending=retry=stale=parked=laps=resets=full=cut=details=suppressed=recordBlocked=cooldownEvicted=delayedKilled=deathUnverified=deathWatchFull=recoverySameUuid=recoveryBannedType=recoveryPromoted=recoveredBeforeProof=ledgerRecorded=ledgerRejected=ledgerErrors=0;
            high=queue.size();maxScanNs=maxStepNs=0;
            for(Cursor c:cursors)c.resetWindow();
        }
    }

    public static synchronized void clear(MinecraftServer server) {
        State s=states.remove(server);
        if(s!=null){
            summary(server,s,"closed");
            s.queue.clear();s.deathWatches.clear();s.cooldown.clear();s.cursors.clear();
        }
    }

    public static synchronized void tick(MinecraftServer server) {
        if(server==null)return;
        if(!QaSwordScope.isQaServer(server)){clear(server);return;}
        State s=states.get(server);
        if(s==null){
            s=new State();states.put(server,s);
            TargetDiagnostics.note("auto sword QA loaded sweep active (no chunk loading)");
        }
        int actual=server.m_129921_();
        if(s.tickSeen&&s.lastActualTick==actual)return;
        s.tickSeen=true;s.lastActualTick=actual;s.serial++;
        long start=System.nanoTime();
        try{
            IdentityHashMap<ServerLevel,Cursor> loaded=syncLevels(server,s);
            observeDeaths(server,s,loaded);
            promoteRecovery(server,s,loaded);
            runActions(server,s,loaded);
            long scanStart=System.nanoTime();
            discover(server,s,loaded);
            s.maxScanNs=Math.max(s.maxScanNs,System.nanoTime()-scanStart);
        }catch(Throwable error){
            rethrowFatal(error);
            detail(s,"auto sword step deferred error="+error.getClass().getName());
        }
        s.maxStepNs=Math.max(s.maxStepNs,System.nanoTime()-start);
        if(s.serial%20==0){summary(server,s,"active");s.resetWindow();}
    }

    private static IdentityHashMap<ServerLevel,Cursor> syncLevels(MinecraftServer server,State s){
        IdentityHashMap<ServerLevel,Cursor> old=new IdentityHashMap<>(),loaded=new IdentityHashMap<>();
        for(Cursor c:s.cursors){ServerLevel l=c.level.get();if(l!=null)old.put(l,c);}
        for(ServerLevel l:server.m_129785_()){
            if(l==null||l.m_7654_()!=server||loaded.containsKey(l))continue;
            Cursor c=old.get(l);
            if(c==null){c=new Cursor(l);s.cursors.add(c);}
            loaded.put(l,c);
        }
        s.cursors.removeIf(c->{ServerLevel l=c.level.get();if(l==null||!loaded.containsKey(l)){c.iterator=null;return true;}return false;});
        if(s.cursors.isEmpty())s.nextDim=0;
        else s.nextDim=Math.floorMod(s.nextDim,s.cursors.size());
        return loaded;
    }

    private static boolean current(Ticket t,ServerLevel l,Entity e,MinecraftServer server,
                                   IdentityHashMap<ServerLevel,Cursor> loaded) {
        return l!=null&&e!=null&&loaded.containsKey(l)&&l.m_7654_()==server&&t.exact(l,e)
            &&e.m_9236_()==l&&!e.m_213877_()&&l.m_6815_(t.id)==e&&l.m_8791_(t.uuid)==e
            &&QaSwordScope.eligible(e)&&(ScopedPig2End.applies(e)||e.m_6084_());
    }

    // Only one ready recovery ticket may move ahead of FIFO per server tick.
    // No separate lane: every other ticket keeps its original relative order,
    // including ordinary discovery and backed-off protected targets.
    private static void promoteRecovery(MinecraftServer server,State s,IdentityHashMap<ServerLevel,Cursor> loaded){
        Iterator<Ticket> it=s.queue.iterator();Ticket head=s.queue.peekFirst();
        while(it.hasNext()){
            Ticket t=it.next();
            if(!t.recoveryPriority||t.due>s.serial)continue;
            try{
                if(!current(t,t.level.get(),t.entity.get(),server,loaded))continue;
                if(t==head)return; // Already first in FIFO, no move necessary.
                it.remove();s.queue.addFirst(t);s.recoveryPromoted++;
                return;
            }catch(Throwable error){
                rethrowFatal(error);
                detail(s,"auto sword recovery priority preflight skipped id="+t.id+" uuid="+t.uuid);
            }
        }
    }

    private static void refreshRecoveryPriority(MinecraftServer server,State s,ServerLevel l,Entity e,Ticket t){
        t.recoveryPriority=false;
        try{
            RecoveryLedger.Priority p=RecoveryLedger.observeIndexed(server,l,e);
            if(p==RecoveryLedger.Priority.SAME_UUID){t.recoveryPriority=true;s.recoverySameUuid++;}
            else if(p==RecoveryLedger.Priority.BANNED_TYPE){t.recoveryPriority=true;s.recoveryBannedType++;}
        }catch(Throwable error){
            rethrowFatal(error);s.ledgerErrors++;
            detail(s,"auto sword recovery observation unavailable id="+t.id+" uuid="+t.uuid);
        }
    }

    // Ledger records only independently verified removal. Its rejection must
    // not turn a completed combat outcome into a retry of an already removed mob.
    private static void ledgerRemoval(MinecraftServer server,State s,ServerLevel l,Entity e,Ticket t,String evidence){
        try{
            if(t.selectedType!=null&&RecoveryLedger.noteVerifiedRemoval(server,l,e,t.id,t.uuid,t.selectedType,evidence))
                s.ledgerRecorded++;
            else s.ledgerRejected++;
        }catch(Throwable error){
            rethrowFatal(error);s.ledgerErrors++;
            detail(s,"auto sword recovery ledger unavailable id="+t.id+" uuid="+t.uuid+" evidence="+evidence);
        }
    }
    private static void runActions(MinecraftServer server,State s,IdentityHashMap<ServerLevel,Cursor> loaded) {
        int turns=s.queue.size(),actions=0;
        while(turns-->0&&actions<ACTION_LIMIT&&!s.queue.isEmpty()){
            Ticket t=s.queue.removeFirst();
            if(t.due>s.serial){s.queue.addLast(t);continue;}
            ServerLevel l=t.level.get();Entity e=t.entity.get();
            String type=null;
            try{
                if(!current(t,l,e,server,loaded)){
                    s.stale++;detail(s,"auto sword stale/unloaded id="+t.id+" uuid="+t.uuid);
                    continue;
                }
                type=QaSwordScope.typeId(e);
                if(type==null||type.isEmpty()){
                    s.stale++;detail(s,"auto sword no registry type id="+t.id+" uuid="+t.uuid);continue;
                }
                if(t.selectedType!=null&&!t.selectedType.equals(type))t.recorded=false;
                t.selectedType=type;
                // No type suppression before actual authorized, indexed selection.
                // Recording is idempotent, scoped by QaSwordTypeData to this QA save.
                // Count this as an action even if recording/attack throws.
                actions++;s.attempted++;loaded.get(l).attempts++;
                if(!t.recorded){
                    if(!QaSwordTypeData.record(server,type)){
                        s.retry++;s.recordBlocked++;
                        detail(s,"auto sword type record unavailable; no attack type="+type+" id="+t.id+" uuid="+t.uuid);
                        defer(s,t);continue;
                    }
                    t.recorded=true;
                }
                AutoSwordAttack.Outcome result=AutoSwordAttack.attack(l,e);
                if(result==null)throw new IllegalStateException("null auto sword outcome");
                detail(s,"auto sword outcome="+result+" dimension="+loaded.get(l).label+
                    " type="+type+" id="+t.id+" uuid="+t.uuid);
                switch(result){
                    case REMOVED -> {s.removed++;ledgerRemoval(server,s,l,e,t,"immediate");}
                    case STALE -> s.stale++;
                    case PENDING -> {s.pending++;if(!ScopedPig2End.applies(e)&&!e.m_6084_())watchDeath(s,t);else defer(s,t);}
                    case RETRY -> {s.retry++;defer(s,t);}
                }
            }catch(Throwable error){
                rethrowFatal(error);
                s.retry++;
                detail(s,"auto sword attempt deferred id="+t.id+" uuid="+t.uuid+
                    " type="+type+" error="+error.getClass().getName());
                defer(s,t);
            }
        }
    }

    private static void watchDeath(State s,Ticket t){
        // Death animation is not an invitation to hurt again. Drop excess
        // observations rather than exceeding the bounded diagnostic budget.
        if(s.deathWatches.size()>=DEATH_WATCH_CAP){
            s.deathWatchFull++;
            detail(s,"auto sword delayed death observation full id="+t.id+" uuid="+t.uuid+" (unverified)");
            return;
        }
        s.deathWatches.addLast(new DeathWatch(t,s.serial));
    }

    private static void observeDeaths(MinecraftServer server,State s,IdentityHashMap<ServerLevel,Cursor> loaded){
        int turns=s.deathWatches.size(),checks=0;
        while(turns-->0&&checks<DEATH_CHECK_LIMIT&&!s.deathWatches.isEmpty()){
            DeathWatch watch=s.deathWatches.removeFirst();
            if(watch.due>s.serial){s.deathWatches.addLast(watch);continue;}
            checks++;
            Ticket t=watch.ticket;Entity e=t.entity.get();ServerLevel l=t.level.get();
            try{
                if(l==null||e==null||!loaded.containsKey(l)||l.m_7654_()!=server||
                   !t.exact(l,e)||e.m_9236_()!=l){
                    unverifiedDeath(s,t,"object/level unavailable");continue;
                }
                Entity byId=l.m_6815_(t.id),byUuid=l.m_8791_(t.uuid);
                boolean removed=e.m_213877_();
                Entity.RemovalReason reason=e.m_146911_();
                if(byId==null&&byUuid==null&&removed&&reason==Entity.RemovalReason.KILLED){
                    s.delayedKilled++;
                    ledgerRemoval(server,s,l,e,t,"delayed");
                    detail(s,"auto sword delayed KILLED observed id="+t.id+" uuid="+t.uuid+
                        " dimension="+loaded.get(l).label+" elapsedTicks="+(s.serial-watch.started)+
                        " (identity verified; causation not assumed)");
                    continue;
                }
                if((byId!=null&&byId!=e)||(byUuid!=null&&byUuid!=e)){
                    unverifiedDeath(s,t,"index replaced");continue;
                }
                if((byId==null&&byUuid==null)||(removed&&reason!=Entity.RemovalReason.KILLED)){
                    unverifiedDeath(s,t,"unloaded or non-KILLED reason");continue;
                }
                if(!removed&&e.m_6084_()){
                    if(byId==e&&byUuid==e&&QaSwordScope.eligible(e)){
                        s.recoveredBeforeProof++;
                        unverifiedDeath(s,t,"entity recovered before verified removal; exact indexed retry");
                        if(!queued(s,l,e)){
                            refreshRecoveryPriority(server,s,l,e,t);
                            defer(s,t);
                        }
                    }else unverifiedDeath(s,t,"entity recovered without exact eligible indexes");
                    continue;
                }
                if(s.serial-watch.started>=200){
                    unverifiedDeath(s,t,"death/index teardown unresolved");continue;
                }
                // Same exact dead/partially-indexed object only. Read-only
                // observation; never retry hurt during the death animation.
                watch.due=s.serial+10;s.deathWatches.addLast(watch);
            }catch(Throwable error){
                rethrowFatal(error);
                unverifiedDeath(s,t,error.getClass().getName());
            }
        }
    }

    private static void unverifiedDeath(State s,Ticket t,String why){
        s.deathUnverified++;
        detail(s,"auto sword delayed death unverified id="+t.id+" uuid="+t.uuid+" reason="+why);
    }
    private static void defer(State s,Ticket t){
        t.failures=Math.min(1000,t.failures+1);
        t.due=s.serial+(10L<<Math.min(4,t.failures-1));
        int retryCount=0;
        for(Ticket other:s.queue)if(other.failures>0)retryCount++;
        if(retryCount<RETRY_SLOTS&&s.queue.size()<CAPACITY){
            s.queue.addLast(t);
        }else{
            // Bounded weak metadata only; next loaded lap may re-discover it.
            // Never let persistent failures occupy all fresh discovery slots.
            s.cooldown.remove(t.uuid);s.cooldown.put(t.uuid,t);s.parked++;
            while(s.cooldown.size()>COOLDOWN_CAP){
                Iterator<UUID> it=s.cooldown.keySet().iterator();it.next();it.remove();s.cooldownEvicted++;
            }
        }
    }

    private static boolean queued(State s,ServerLevel l,Entity e){
        for(Ticket t:s.queue)if(t.exact(l,e))return true;
        for(DeathWatch w:s.deathWatches)if(w.ticket.exact(l,e))return true;
        return false;
    }

    /**
     * Each dimension receives one iterator advance before the next dimension.
     * Cursor survives cap/time pauses and restarts after an iterator failure.
     * A completed lap describes only the entities made visible by loaded-level
     * iteration, never unloaded chunks or globally complete removal.
     */
    private static void discover(MinecraftServer server,State s,IdentityHashMap<ServerLevel,Cursor> loaded){
        if(s.cursors.isEmpty())return;
        if(s.queue.size()>=CAPACITY){s.full++;return;}
        long start=System.nanoTime();
        int inspected=0,work=0;
        IdentityHashMap<Cursor,Boolean> ended=new IdentityHashMap<>();
        while(inspected<SCAN_LIMIT&&work<SCAN_LIMIT*2&&s.queue.size()<CAPACITY&&ended.size()<s.cursors.size()){
            if(work>0&&System.nanoTime()-start>=SCAN_NS){s.cut++;break;} work++;
            Cursor c=s.cursors.get(s.nextDim);
            s.nextDim=(s.nextDim+1)%s.cursors.size();
            if(ended.containsKey(c))continue;
            ServerLevel l=c.level.get();
            if(l==null||!loaded.containsKey(l)){ended.put(c,true);continue;}
            Entity e;
            try{
                if(c.iterator==null)c.iterator=l.m_8583_().iterator();
                if(!c.iterator.hasNext()){
                    c.iterator=null;c.laps++;s.laps++;ended.put(c,true);continue;
                }
                e=c.iterator.next();
            }catch(Throwable error){
                rethrowFatal(error);
                c.iterator=null;c.resets++;s.resets++;ended.put(c,true);
                detail(s,"auto sword scan reset dimension="+c.label+" error="+error.getClass().getName());
                continue;
            }
            inspected++;s.scanned++;c.scanned++;
            try{
                if(e==null||e.m_9236_()!=l||e.m_213877_()||!QaSwordScope.eligible(e)||(!ScopedPig2End.applies(e)&&!e.m_6084_()))continue;
                UUID uuid=e.m_20148_();
                if(uuid==null||queued(s,l,e))continue;
                Ticket t=s.cooldown.get(uuid);
                if(t!=null){
                    if(!t.exact(l,e)){s.cooldown.remove(uuid);t=null;}
                    else if(t.due>s.serial)continue;
                    else s.cooldown.remove(uuid);
                }
                if(t==null)t=new Ticket(l,e);
                refreshRecoveryPriority(server,s,l,e,t);
                s.queue.addLast(t);s.queued++;c.queued++;s.high=Math.max(s.high,s.queue.size());
            }catch(Throwable error){
                rethrowFatal(error);
                detail(s,"auto sword discovery skipped dimension="+c.label+" error="+error.getClass().getName());
            }
        }
        if(s.queue.size()>=CAPACITY)s.full++;
        if(inspected>=SCAN_LIMIT||work>=SCAN_LIMIT*2)s.cut++;
    }

    private static void rethrowFatal(Throwable error){
        if(error instanceof VirtualMachineError fatal)throw fatal;
        if(error instanceof ThreadDeath fatal)throw fatal;
    }

    private static void detail(State s,String text){
        if(s.details<DETAIL_LIMIT){s.details++;TargetDiagnostics.note(text);}
        else s.suppressed++;
    }

    private static void summary(MinecraftServer server,State s,String status){
        StringBuilder dims=new StringBuilder();
        int count=0;
        for(Cursor c:s.cursors){
            if(count++>=8){dims.append(" +").append(s.cursors.size()-8).append(" more");break;}
            if(dims.length()!=0)dims.append("; ");
            dims.append(c.label).append(":").append(c.scanned).append(" scanned/")
                .append(c.queued).append(" queued/").append(c.attempts).append(" attempts/")
                .append(c.laps).append(" loaded laps/").append(c.resets).append(" resets");
        }
        String ledger="";
        try{
            String result=RecoveryLedger.takeSummary(server);
            if(result!=null&&!result.isBlank())ledger=" recoveryLedger=["+result+"]";
        }catch(Throwable error){
            rethrowFatal(error);s.ledgerErrors++;
        }
        TargetDiagnostics.note("auto sword "+status+" tick="+s.serial+
            " scanned="+s.scanned+" queued="+s.queued+" attempted="+s.attempted+
            " removed="+s.removed+" delayedKilledObserved="+s.delayedKilled+" deathUnverified="+s.deathUnverified+" deathWatch="+s.deathWatches.size()+" deathWatchFull="+s.deathWatchFull+" pending="+s.pending+" retry="+s.retry+" stale="+s.stale+
            " recoveryPrioritySameUuid="+s.recoverySameUuid+" recoveryPriorityBannedType="+s.recoveryBannedType+" recoveryPromoted="+s.recoveryPromoted+" recoveredBeforeProof="+s.recoveredBeforeProof+" ledgerRecorded="+s.ledgerRecorded+" ledgerRejected="+s.ledgerRejected+" ledgerErrors="+s.ledgerErrors+
            " parked="+s.parked+" cooldownEvicted="+s.cooldownEvicted+" typeRecordBlocked="+s.recordBlocked+" queue="+s.queue.size()+"/"+CAPACITY+" peak="+s.high+
            " loadedLaps="+s.laps+" scanResets="+s.resets+" fullTicks="+s.full+
            " budgetCuts="+s.cut+" detailsSuppressed="+s.suppressed+
            " maxScanUs="+(s.maxScanNs/1000)+" maxStepUs="+(s.maxStepNs/1000)+
            " dimensions=["+dims+"] (loaded-only; unloaded/unseen mobs unverified)"+ledger);
    }
}
