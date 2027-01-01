package net.minecraft.world.entity.player;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.LivingEntity;
public class Player extends LivingEntity {public Player(ServerLevel l,int i,UUID u){super(l,i,u,"minecraft:player");}}