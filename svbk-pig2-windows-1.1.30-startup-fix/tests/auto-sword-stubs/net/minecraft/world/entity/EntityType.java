package net.minecraft.world.entity;
import net.minecraft.resources.ResourceLocation;
public final class EntityType<T extends Entity> {
  public final ResourceLocation key;
  public EntityType(String key){this.key=new ResourceLocation(key);}
  public static ResourceLocation m_20613_(EntityType<?> t){return t==null?null:t.key;}
}