package com.guardianvillager.combat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Read-only exact preflight and identity-only local membership helpers for the late Pig2 body hook. */
public final class ScopedPig2Callback {
    private static final Class<?>[] NONE={};

    private ScopedPig2Callback(){}
    private static Object call(Object owner,String name,Class<?>[] parameter,Object... args)throws ReflectiveOperationException {
        return owner.getClass().getMethod(name,parameter).invoke(owner,args);
    }
    private static Field declared(Object owner,String name)throws ReflectiveOperationException{
        Class<?> type=owner instanceof Class<?> c?c:owner.getClass();
        for(Class<?> c=type;c!=null;c=c.getSuperclass())try{Field field=c.getDeclaredField(name);field.setAccessible(true);return field;}catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(type.getName()+"."+name);
    }
    private static Object get(Object owner,String field)throws ReflectiveOperationException{return declared(owner,field).get(owner instanceof Class<?>?null:owner);}
    // Entity.equals/hashCode is numeric ID only. Never use equals-based removal for the selected instance.
    public static boolean containsExact(Set<?> set,Object e){if(set==null)return false;synchronized(set){for(Object member:set)if(member==e)return true;return false;}}
    public static boolean removeExact(Set<?> set,Object e){if(set==null)return false;synchronized(set){java.util.Iterator<?> it=set.iterator();while(it.hasNext())if(it.next()==e){it.remove();return true;}return false;}}
    public static boolean restoreExact(Set<Object> set,Object e){if(set==null)return false;synchronized(set){for(Object member:set){if(member==e)return true;if(e.equals(member))return false;}return set.add(e)&&containsExact(set,e);}}
    private static boolean hasUuid(Set<?> set,UUID uuid,Object exclude)throws ReflectiveOperationException{
        synchronized(set){int checked=0;for(Object member:set){if(++checked>2048)throw new IllegalStateException("alive-set identity verification limit");if(member!=exclude&&uuid.equals(call(member,"m_20148_",NONE)))return true;}return false;}
    }
    public static boolean exactAliveForTarget(Set<?> set,Object e){try{UUID uuid=(UUID)call(e,"m_20148_",NONE);return uuid!=null&&containsExact(set,e)&&!hasUuid(set,uuid,e);}catch(VirtualMachineError fatal){throw fatal;}catch(Throwable ex){return false;}}
    private static boolean listMember(List<?> list,Object e){boolean found=false;int checked=0;for(Object member:list){if(++checked>4096)throw new IllegalStateException("section identity verification limit");if(member==e)found=true;else if(e.equals(member))throw new IllegalStateException("section has different object with equal numeric ID");}return found;}
    /** Snapshot only exact selected local membership; never write indexes or roll back after a callback starts. */
    private static final class Snapshot{
        final Object e,l,callback,section,manager;final int id;final UUID uuid;final long sectionKey;final Map<?,?> sectionMap;
        final Map<?,?> ids,uuids,tracking;final Object tracked;final boolean rollbackProof;final Set<?> known;final List<?> all;
        final List<List<?>> typed=new ArrayList<>();final List<Map<?,?>> ticks=new ArrayList<>();final List<Object> tickValues=new ArrayList<>();
        Snapshot(Object e,Object l,Object callback,int id,UUID uuid)throws ReflectiveOperationException {
            this.e=e;this.l=l;this.callback=callback;this.id=id;this.uuid=uuid;
            if(!callback.getClass().getName().equals("net.minecraft.world.level.entity.PersistentEntitySectionManager$Callback"))throw new IllegalStateException("not vanilla persistent callback");
            manager=get(callback,"f_157608_");section=get(callback,"f_157611_");
            if(manager==null||section==null||get(callback,"f_157609_")!=e||get(l,"f_143244_")!=manager)throw new IllegalStateException("callback not owned by exact target/level");
            sectionKey=(Long)get(callback,"f_157610_");Object storage=get(manager,"f_157495_");sectionMap=(Map<?,?>)get(storage,"f_156852_");if(sectionMap.get(sectionKey)!=section)throw new IllegalStateException("backup callback section is not exact live storage entry");
            Object lookup=get(manager,"f_157494_");ids=(Map<?,?>)get(lookup,"f_156807_");uuids=(Map<?,?>)get(lookup,"f_156808_");known=(Set<?>)get(manager,"f_157491_");
            Object multiMap=get(section,"f_156827_");all=(List<?>)get(multiMap,"f_13529_");Map<?,?> typeLists=(Map<?,?>)get(multiMap,"f_13527_");
            for(Object v:typeLists.values())if(v instanceof List<?> list&&listMember(list,e))typed.add(list);
            // Tracking/tick membership is rollback proof only; if inaccessible, never roll back after callback begins.
            Map<?,?> trackingLocal=null;Object trackedLocal=null;boolean proof=true;
            try{
                Object tickList=get(l,"f_143243_");for(String name:List.of("f_156903_","f_156904_","f_156905_")){
                    Object index=get(tickList,name);if(index instanceof Map<?,?> m){Object value=m.get(id);if(value!=null&&value!=e)throw new IllegalStateException("ticking ID belongs to different object");ticks.add(m);tickValues.add(value);}else if(index!=null)proof=false;
                }
                Object chunkSource=call(l,"m_7726_",NONE);Object chunkMap=get(chunkSource,"f_8325_");trackingLocal=(Map<?,?>)get(chunkMap,"f_140150_");trackedLocal=trackingLocal.get(id);
                if(trackedLocal!=null&&get(trackedLocal,"f_140472_")!=e)throw new IllegalStateException("tracked ID belongs to different object");
            }catch(IllegalStateException alias){throw alias;}catch(VirtualMachineError fatal){throw fatal;}catch(Throwable unavailable){throw new IllegalStateException("cannot verify exact tick/tracking ownership",unavailable);}
            tracking=trackingLocal;tracked=trackedLocal;rollbackProof=proof&&tracking!=null;if(!rollbackProof)throw new IllegalStateException("exact tracking preflight unavailable");
            if(!coreSame())throw new IllegalStateException("selected entity indexes/callback preflight disagrees");
        }
        boolean coreSame()throws ReflectiveOperationException{
            if(ids.get(id)!=e||uuids.get(uuid)!=e||!known.contains(uuid)||!listMember(all,e)||get(callback,"f_157611_")!=section||sectionMap.get(sectionKey)!=section||get(l,"f_143244_")!=manager)return false;
            if(call(l,"m_6815_",new Class<?>[]{int.class},id)!=e||call(l,"m_8791_",new Class<?>[]{UUID.class},uuid)!=e)return false;
            for(List<?> list:typed)if(!listMember(list,e))return false;
            return true;
        }
        boolean unchanged()throws ReflectiveOperationException {
            if(!rollbackProof||!coreSame()||tracking.get(id)!=tracked)return false;
            for(int i=0;i<ticks.size();i++)if(ticks.get(i).get(id)!=tickValues.get(i))return false;
            return true;
        }
    }
    /** No mutation: validate stock callback, live target identity and exact section/tick/tracking ownership. */
    public static boolean preflightLate(Object e,Object backup,Set<?> alive){
        if(!ScopedPig2End.enabled(e)||!exactAliveForTarget(alive,e)||backup==null)return false;
        try{
            Object level=call(e,"m_9236_",NONE);int id=(Integer)call(e,"m_19879_",NONE);UUID uuid=(UUID)call(e,"m_20148_",NONE);
            if(uuid==null||call(level,"m_6815_",new Class<?>[]{int.class},id)!=e||call(level,"m_8791_",new Class<?>[]{UUID.class},uuid)!=e)return false;
            Field reason=declared(e,"f_146795_"), callback=declared(e,"f_146801_");if(reason.get(e)!=null)return false;
            Object sentinel=get(callback.getType(),"f_156799_"),current=callback.get(e),chosen=current==null||current==sentinel?backup:current;
            if(chosen==null||chosen==sentinel)return false;
            new Snapshot(e,level,chosen,id,uuid);return true;
        }catch(VirtualMachineError|ThreadDeath fatal){throw fatal;}catch(Throwable failure){TargetDiagnostics.note("late Pig2 exact callback preflight refused: "+failure.getClass().getSimpleName()+": "+failure.getMessage());return false;}
    }
    public static boolean noAliveUuid(Set<?> alive,UUID uuid){try{return alive!=null&&uuid!=null&&!hasUuid(alive,uuid,null);}catch(VirtualMachineError|ThreadDeath fatal){throw fatal;}catch(Throwable failure){return false;}}
}