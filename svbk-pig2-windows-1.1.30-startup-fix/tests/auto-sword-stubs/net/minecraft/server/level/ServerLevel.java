package net.minecraft.server.level;
import java.util.*;import net.minecraft.server.MinecraftServer;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.storage.DimensionDataStorage;
public final class ServerLevel extends net.minecraft.world.level.Level {
 public final MinecraftServer server;public final String dimension;public final Map<UUID,Entity> uuidOverride=new HashMap<>();public final Map<Integer,Entity> index=new LinkedHashMap<>();public final DimensionDataStorage storage;
 public boolean liveIterators;public long visited,iteratorCalls;public int peakVisited;
 public ServerLevel(MinecraftServer s,String dim,DimensionDataStorage data){server=s;dimension=dim;storage=data;s.levels.add(this);}
 public ServerLevel(MinecraftServer s,String dim){this(s,dim,new DimensionDataStorage());}
 public MinecraftServer m_7654_(){return server;}
 public String m_46472_(){return dimension;}
 public long m_46467_(){return server.tick;}
 public Entity m_6815_(int i){return index.get(i);}
 public Entity m_8791_(UUID u){if(uuidOverride.containsKey(u))return uuidOverride.get(u);for(Entity e:index.values())if(u.equals(e.uuid))return e;return null;}
 public Iterable<Entity> m_8583_(){
   // Snapshot avoids invalid concurrent iteration in this test while tracking lazy discovery visits.
   return ()->{iteratorCalls++;Iterator<Entity> it=liveIterators?index.values().iterator():new ArrayList<>(index.values()).iterator();return new Iterator<>(){public boolean hasNext(){return it.hasNext();}public Entity next(){visited++;return it.next();}};};
 }
 public DimensionDataStorage m_8895_(){return storage;}
 public void add(Entity e){index.put(e.id,e);}
 public void remove(Entity e){if(index.get(e.id)==e)index.remove(e.id);e.removed=true;e.removalReason=Entity.RemovalReason.KILLED;}
}