package net.minecraftforge.event.entity;
import net.minecraft.world.entity.Entity;import net.minecraft.world.level.Level;
public final class EntityJoinLevelEvent {
 private final Entity entity;private final Level level;private final boolean disk;private boolean canceled;
 public EntityJoinLevelEvent(Entity e,Level l,boolean d){entity=e;level=l;disk=d;}
 public Entity getEntity(){return entity;}public Level getLevel(){return level;}public boolean loadedFromDisk(){return disk;}
 public void setCanceled(boolean c){canceled=c;}public boolean isCanceled(){return canceled;}
}