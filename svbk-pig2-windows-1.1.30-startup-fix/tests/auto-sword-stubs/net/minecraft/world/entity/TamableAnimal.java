package net.minecraft.world.entity;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;
public class TamableAnimal extends Mob implements OwnableEntity {
 public UUID owner;public TamableAnimal(ServerLevel l,int i,UUID u,String k,UUID owner){super(l,i,u,k);this.owner=owner;}
 public UUID m_21805_(){return owner;}public boolean m_21824_(){return owner!=null;}
}