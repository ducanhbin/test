import com.guardianvillager.PackRules;
import com.guardianvillager.client.ProjectionDraw;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.system.MemoryStack;
import java.util.*;
public class PolicySmoke {
 static int checks;
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);checks++;}
 public static class Event {public boolean canceled;public boolean isCancelable(){return true;}public void setCanceled(boolean v){canceled=v;}}
 public static class Interact extends Event {private final ItemStack stack;public Interact(String id){stack=new ItemStack(id);}public ItemStack getItemStack(){return stack;}}
 public static class Attack extends Event {private final Player player;public Attack(String id){player=new Player(new ItemStack(id));}public Player getEntity(){return player;}}
 public static class Entries implements Iterable<Map.Entry<Object,Object>> {
  public final Map<Object,Object> map=new LinkedHashMap<>();
  public Iterator<Map.Entry<Object,Object>> iterator(){return map.entrySet().iterator();}
  public Object remove(Object key){return map.remove(key);}
 }
 public static class Creative {public final Entries entries=new Entries();public Entries getEntries(){return entries;}}
 public static class Source {private final Entity entity;public Source(Entity e){entity=e;}public Entity getEntity(){return entity;}public Entity getEntityOrException()throws Exception {if(entity==null)throw new Exception();return entity;}}
 public static class Context {private final Source source;public Context(Source s){source=s;}public Source getSource(){return source;}}
 public static class Parse {private final Context context;public Parse(Context c){context=c;}public Context getContext(){return context;}}
 public static class Command extends Event {private final Parse parse;public Command(Entity e){parse=new Parse(new Context(new Source(e)));}public Parse getParseResults(){return parse;}}
 public static void main(String[] args) {
  check(PackRules.allowedId("minecraft:stone"),"vanilla allowed");check(PackRules.allowedId("guardianvillager:projection_recall"),"SVBK allowed");check(!PackRules.allowedId("voidrend:voidrend_blade"),"foreign denied");check(!PackRules.allowedId(null),"null ID denied");check(!PackRules.allowedId("minecraft:"),"incomplete ID denied");
  Interact foreign=new Interact("your:your");PackRules.interact(foreign);check(foreign.canceled,"foreign right click blocked");
  Interact own=new Interact("guardianvillager:guardian_villager_spawn_egg");PackRules.interact(own);check(!own.canceled,"own control allowed");
  Attack attack=new Attack("r3s_slayer:execution_blade");PackRules.attack(attack);check(attack.canceled,"foreign weapon attack blocked");
  Creative creative=new Creative();creative.entries.map.put(new ItemStack("minecraft:stone"),1);creative.entries.map.put(new ItemStack("your:your"),1);creative.entries.map.put(new ItemStack("guardianvillager:projection_recall"),1);PackRules.creative(creative);check(creative.entries.map.size()==2,"creative entry filtered");
  check(PackRules.shouldBlockParse(new Parse(new Context(new Source(new Player(new ItemStack("minecraft:air")))))),"direct dispatcher player source blocked");
  check(!PackRules.shouldBlockParse(new Parse(new Context(new Source(null)))),"direct dispatcher console retained");
  Command user=new Command(new Player(new ItemStack("minecraft:air")));PackRules.command(user);check(user.canceled,"player command blocked");Command console=new Command(null);PackRules.command(console);check(!console.canceled,"server console retained");
  ProjectionDraw.draw(4,7,24);check(GL14C.calls==1&&GL14C.mode==4&&GL14C.first==7&&GL14C.count==24,"draw mode and vertex range preserved");check(MemoryStack.closes==1,"draw temporary storage cleaned up");ProjectionDraw.draw(4,0,0);check(GL14C.calls==1,"empty draw skipped");
  try{ProjectionDraw.draw(4,-1,8);throw new AssertionError("negative range accepted");}catch(IllegalArgumentException expected){checks++;}
  System.out.println("PASS: "+checks+" isolated policy/draw tests; game and GL replaced by test doubles");
 }
}
