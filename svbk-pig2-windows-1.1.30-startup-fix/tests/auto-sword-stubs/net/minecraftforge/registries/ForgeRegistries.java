package net.minecraftforge.registries;
import java.util.*;import net.minecraft.resources.ResourceLocation;import net.minecraft.world.entity.EntityType;
public final class ForgeRegistries {
 public static final Registry ENTITY_TYPES=new Registry();
 public static final class Registry {
   private final Map<ResourceLocation,EntityType<?>> registered=new HashMap<>();
   public ResourceLocation getKey(EntityType<?> t){if(t==null)return null;registered.put(t.key,t);return t.key;}
   public boolean containsKey(ResourceLocation k){return registered.containsKey(k);}
   public EntityType<?> getValue(ResourceLocation k){return registered.get(k);}
 }
}