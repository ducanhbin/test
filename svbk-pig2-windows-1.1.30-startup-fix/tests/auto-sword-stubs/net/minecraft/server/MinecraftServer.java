package net.minecraft.server;
import java.nio.file.Path;import java.util.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.storage.*;
public class MinecraftServer {
 public final Path root;private final WorldData data;public final List<ServerLevel> levels=new ArrayList<>(); public int tick;public boolean published;public boolean m_6992_(){return published;}
 public MinecraftServer(Path r,String n){root=r;data=new WorldData(n);}
 public Path m_129843_(LevelResource ignored){return root;}
 public WorldData m_129910_(){return data;}
 public Iterable<ServerLevel> m_129785_(){return levels;}
 public ServerLevel m_129880_(String dim){for(ServerLevel l:levels)if(dim.equals(l.dimension))return l;return null;}
 public int m_129921_(){return tick;}
 public ServerLevel m_129783_(){return levels.isEmpty()?null:levels.get(0);}
}