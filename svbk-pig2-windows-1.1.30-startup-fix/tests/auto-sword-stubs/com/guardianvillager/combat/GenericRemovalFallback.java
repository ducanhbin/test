package com.guardianvillager.combat;
import net.minecraft.world.entity.LivingEntity;
public final class GenericRemovalFallback {public static int calls;public static void remove(Object e){calls++;if(e instanceof LivingEntity l&&l.fallbackRemove)l.level.remove(l);}}