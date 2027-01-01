package net.minecraft.world.level.entity;
import java.util.*;import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;import kakiku.pig2mod.entity.Pig2;
public final class PersistentEntitySectionManager {
 public final Lookup f_157494_=new Lookup();public final Set<UUID> f_157491_=new HashSet<>();public final Section section=new Section();public final Storage f_157495_=new Storage(); public PersistentEntitySectionManager(){f_157495_.f_156852_.put(1L,section);} public static final class Storage { public final Map<Long,Section> f_156852_=new HashMap<>(); }
 public static final class Lookup {public final Map<Integer,Pig2> f_156807_=new HashMap<>();public final Map<UUID,Pig2> f_156808_=new HashMap<>();}
 public static final class Section {public final Multi f_156827_=new Multi();}
 public static final class Multi {public final List<Object> f_13529_=new ArrayList<>();public final Map<Class<?>,List<Object>> f_13527_=new HashMap<>();}
 public static final class Callback implements EntityInLevelCallback {
  public final PersistentEntitySectionManager f_157608_;public final Pig2 f_157609_;public final Section f_157611_;public final long f_157610_=1L;
  public int calls,mode;public final ServerLevel level;
  public Callback(ServerLevel l,Pig2 p){level=l;f_157608_=l.f_143244_;f_157609_=p;f_157611_=f_157608_.section;}
  public void m_142472_(Entity.RemovalReason reason){calls++;if(mode==1)return;if(mode==3)throw new IllegalStateException("simulated rejection");f_157608_.f_157494_.f_156807_.remove(f_157609_.id);
   if(mode==2)return;
   f_157608_.f_157494_.f_156808_.remove(f_157609_.uuid);f_157608_.f_157491_.remove(f_157609_.uuid);f_157611_.f_156827_.f_13529_.remove(f_157609_);for(var list:f_157611_.f_156827_.f_13527_.values())list.remove(f_157609_);level.f_143243_.f_156903_.remove(f_157609_.id);level.chunk.f_8325_.f_140150_.remove(f_157609_.id);
  }
 }
}