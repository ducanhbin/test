package net.minecraft.world.level.storage;
import java.util.*;import java.util.function.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.level.saveddata.SavedData;
public final class DimensionDataStorage {
 public final Map<String,SavedData> cache=new HashMap<>();public final Map<String,CompoundTag> disk=new HashMap<>();public int accessCount;
 @SuppressWarnings("unchecked")public <T extends SavedData>T m_164861_(Function<CompoundTag,T> load,Supplier<T> make,String key){
   accessCount++;return (T)cache.computeIfAbsent(key,k->disk.containsKey(k)?load.apply(disk.get(k)):make.get());
 }
 public void flush(){for(var e:cache.entrySet())if(e.getValue().dirty){disk.put(e.getKey(),e.getValue().m_7176_(new CompoundTag()));e.getValue().dirty=false;}}
 public DimensionDataStorage reopen(){flush();DimensionDataStorage fresh=new DimensionDataStorage();fresh.disk.putAll(disk);return fresh;}
}