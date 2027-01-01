package net.minecraft.world.entity;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
public class Entity {
  public enum RemovalReason {KILLED,DISCARDED,UNLOADED_TO_CHUNK}
  public ServerLevel level;
  public int id;
  public UUID uuid;
  public boolean removed;public RemovalReason removalReason;public RemovalReason m_146911_(){return removalReason;}
  public int mutations, discardCalls, removeCalls;
  public boolean stockDiscard,stockRemove;
  public final EntityType<?> type;
  public Entity(ServerLevel l,int id,UUID uuid,String key){this.level=l;this.id=id;this.uuid=uuid;this.type=new EntityType<>(key);}
  public int m_19879_(){return id;} public UUID m_20148_(){return uuid;}
  public net.minecraft.world.level.Level m_9236_(){return level;} public boolean m_213877_(){return removed;}
  public boolean m_6084_(){return !removed;}public EntityType<?> m_6095_(){return type;}
  public void m_146870_(){mutations++;discardCalls++;if(stockDiscard)level.remove(this);}
  public void m_142687_(RemovalReason reason){mutations++;removeCalls++;if(stockRemove)level.remove(this);}
}