import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import kakiku.pig2mod.map.MySet;

/** Isolated storage-removal test. Does not prove Pig2 behavior inside Minecraft. */
public final class StorageSmoke {
    private static void run(Object collection,Object key) throws Exception {
        Class<?> evictor=Class.forName("com.guardianvillager.combat.VanillaStorageEvictor");
        Method prepare=evictor.getDeclaredMethod("prepareRemoval",Object.class,Object.class);
        prepare.setAccessible(true);
        Object removal=prepare.invoke(null,collection,key);
        Class<?> action=Class.forName("com.guardianvillager.combat.VanillaStorageEvictor$Removal");
        Method execute=action.getDeclaredMethod("run");
        execute.setAccessible(true);
        execute.invoke(removal);
    }
    public static void main(String[] args) throws Exception {
        Set<Integer> raw=new HashSet<>(List.of(11,22));
        MySet<Integer> guarded=new MySet<>(raw);
        run(guarded,11);
        if(guarded.contains(11)||!guarded.contains(22))
            throw new AssertionError("Target was not removed or unrelated entry was removed");
        run(guarded,99);
        if(!guarded.contains(22)) throw new AssertionError("Absent key changed the set");
        List<String> plain=new ArrayList<>(List.of("a","b"));
        run(plain,"a");
        if(!plain.equals(List.of("b"))) throw new AssertionError("Plain collection removal regressed");
        System.out.println("PASS Pig2-shaped guarded MySet backing and ordinary collection smoke");
    }
}