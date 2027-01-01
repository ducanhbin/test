package net.minecraft.server.level;
import java.util.*;import kakiku.pig2mod.entity.Pig2;import net.minecraft.world.level.entity.PersistentEntitySectionManager;
public final class ServerLevel {
 public final PersistentEntitySectionManager f_143244_=new PersistentEntitySectionManager();
 public final TickList f_143243_=new TickList();public final ChunkSource chunk=new ChunkSource();public boolean qa=true,trackingUnavailable;public final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();public net.minecraft.server.MinecraftServer m_7654_(){server.qa=qa;return server;}
 public static final class TickList{public Map<Integer,Object> f_156903_=new HashMap<>(),f_156904_=new HashMap<>(),f_156905_=new HashMap<>();}
 public static final class ChunkSource{public final ChunkMap f_8325_=new ChunkMap();}
 public static final class Tracked {public final Object f_140472_;public Tracked(Object e){f_140472_=e;}} public static final class ChunkMap{public final Map<Integer,Object> f_140150_=new HashMap<>();}
 public ChunkSource m_7726_(){if(trackingUnavailable)throw new IllegalStateException("simulated unavailable tracker");return chunk;}
 public Pig2 m_6815_(int id){return f_143244_.f_157494_.f_156807_.get(id);}
 public Pig2 m_8791_(UUID uuid){return f_143244_.f_157494_.f_156808_.get(uuid);}
 public void add(Pig2 p){f_143244_.f_157494_.f_156807_.put(p.id,p);f_143244_.f_157494_.f_156808_.put(p.uuid,p);f_143244_.f_157491_.add(p.uuid);f_143244_.section.f_156827_.f_13529_.add(p);f_143244_.section.f_156827_.f_13527_.computeIfAbsent(Pig2.class,k->new ArrayList<>()).add(p);f_143243_.f_156903_.put(p.id,p);chunk.f_8325_.f_140150_.put(p.id,new Tracked(p));}
}