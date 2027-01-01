package net.minecraft.nbt;
import java.util.*;
public final class CompoundTag implements Tag {
 public final Map<String,Tag> tags=new HashMap<>();
 public ListTag m_128437_(String k,int type){return tags.get(k) instanceof ListTag l?l:new ListTag();}
 public ListTag getList(String k,int t){return m_128437_(k,t);}
 public Tag m_128365_(String k,Tag val){return tags.put(k,val);}
 public Tag put(String k,Tag val){return m_128365_(k,val);}
}