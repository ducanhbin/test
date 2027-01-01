package kakiku.pig2mod.entity;
import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.entity.*;
/** Match actual Entity 1.20.1 equals/hashCode by numeric ID, not identity. */
public final class Pig2 extends Entity {
 public final ServerLevel level;public Object side;public final int id;public final UUID uuid;public boolean ending,lieEnding;public static final Set<Object> LIVE=Collections.synchronizedSet(new HashSet<>());public static boolean shutting;
 public Entity.RemovalReason f_146795_;public EntityInLevelCallback f_146801_=EntityInLevelCallback.f_156799_;public final PersistentEntitySectionManager.Callback backup;
 public Pig2(ServerLevel l,int id){this(l,id,new UUID(71,id));}
 public Pig2(ServerLevel l,int id,UUID custom){level=l;side=l;this.id=id;uuid=custom;backup=new PersistentEntitySectionManager.Callback(l,this);l.add(this);LIVE.add(this);}
 public Object m_9236_(){return side;}public boolean m_213877_(){return f_146795_!=null;}public int m_19879_(){return id;}public UUID m_20148_(){return uuid;}public boolean isEnding(){return ending&&!lieEnding;}
 @Override public boolean equals(Object object){return object instanceof Pig2 p&&p.id==id;}
 @Override public int hashCode(){return id;}
}