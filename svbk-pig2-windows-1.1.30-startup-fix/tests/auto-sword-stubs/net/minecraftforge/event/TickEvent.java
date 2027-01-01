package net.minecraftforge.event;
import net.minecraft.server.MinecraftServer;
public class TickEvent {
 public enum Phase {START,END}
 public static final class ServerTickEvent extends TickEvent {public final Phase phase;private final MinecraftServer server;public ServerTickEvent(MinecraftServer s,Phase p){server=s;phase=p;} public MinecraftServer getServer(){return server;}}
}