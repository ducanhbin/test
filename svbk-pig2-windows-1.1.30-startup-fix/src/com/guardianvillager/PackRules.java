package com.guardianvillager;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Game-only restrictions; registry IDs remain intact so existing saves can load. */
public final class PackRules {
    private static final AtomicBoolean warned = new AtomicBoolean();
    private PackRules() {}
    public static boolean enabled() {return !Boolean.getBoolean("svbk.restrictions.disable");}
    public static boolean allowedId(String id) {
        if (id == null) return false;
        int colon=id.indexOf(':');
        if (colon<1 || colon==id.length()-1) return false;
        String ns=id.substring(0,colon);
        return ns.equals("minecraft") || ns.equals("guardianvillager");
    }
    private static Object call(Object o,String name,Class<?>[] types,Object... args)throws ReflectiveOperationException {
        return o.getClass().getMethod(name,types).invoke(o,args);
    }
    private static Object call(Object o,String name)throws ReflectiveOperationException {return call(o,name,new Class<?>[0]);}
    private static boolean allowedStack(Object stack)throws ReflectiveOperationException {
        ClassLoader loader=PackRules.class.getClassLoader();
        Class<?> stackType=Class.forName("net.minecraft.world.item.ItemStack",false,loader);
        Object item=stackType.getMethod("m_41720_").invoke(stack);
        Class<?> registries=Class.forName("net.minecraftforge.registries.ForgeRegistries",false,loader);
        Object items=registries.getField("ITEMS").get(null);
        Class<?> registry=Class.forName("net.minecraftforge.registries.IForgeRegistry",false,loader);
        Object id=registry.getMethod("getKey",Object.class).invoke(items,item);
        return id!=null && allowedId(id.toString());
    }
    private static void cancel(Object event)throws ReflectiveOperationException {
        if ((Boolean)call(event,"isCancelable"))call(event,"setCanceled",new Class<?>[]{boolean.class},true);
    }
    private static void problem(Exception e) {
        if (warned.compareAndSet(false,true))System.err.println("[SVBK restrictions] Runtime API check failed; see cause: "+e);
    }
    public static void creative(Object event) {
        if(!enabled())return;
        try {
            Object entries=call(event,"getEntries");
            List<Object> remove=new ArrayList<>();
            for(Object value:(Iterable<?>)entries) {
                Object stack=((Map.Entry<?,?>)value).getKey();
                if(!allowedStack(stack))remove.add(stack);
            }
            Method method=entries.getClass().getMethod("remove",Object.class);
            for(Object stack:remove)method.invoke(entries,stack);
        } catch(ReflectiveOperationException|RuntimeException e){problem(e);}
    }
    public static void interact(Object event) {
        if(!enabled())return;
        try {if(!allowedStack(call(event,"getItemStack")))cancel(event);}
        catch(ReflectiveOperationException|RuntimeException e){problem(e);}
    }
    public static void attack(Object event) {
        if(!enabled())return;
        try {
            Object player=call(event,"getEntity");
            Class<?> hand=Class.forName("net.minecraft.world.InteractionHand",false,PackRules.class.getClassLoader());
            Object main=hand.getField("MAIN_HAND").get(null);
            Object stack=player.getClass().getMethod("m_21120_",hand).invoke(player,main);
            if(!allowedStack(stack))cancel(event);
        } catch(ReflectiveOperationException|RuntimeException e){problem(e);}
    }
    public static boolean shouldBlockParse(Object parse) {
        if(!enabled())return false;
        try {
            Object source=call(call(parse,"getContext"),"getSource");
            ClassLoader loader=PackRules.class.getClassLoader();
            Class<?> entity=Class.forName("net.minecraft.world.entity.Entity",false,loader);
            List<Method> methods=Arrays.stream(source.getClass().getMethods()).filter(m->m.getParameterCount()==0&&m.getReturnType()==entity&&m.getExceptionTypes().length==0).toList();
            if(methods.size()!=1)throw new IllegalStateException("Ambiguous command source entity accessor: "+methods.size());
            Object who=methods.get(0).invoke(source);
            Class<?> player=Class.forName("net.minecraft.world.entity.player.Player",false,loader);
            return player.isInstance(who);
        }catch(ReflectiveOperationException|RuntimeException e){problem(e);return false;}
    }
    public static void command(Object event) {
        if(!enabled())return;
        try{if(shouldBlockParse(call(event,"getParseResults")))cancel(event);}
        catch(ReflectiveOperationException|RuntimeException e){problem(e);}
    }
}
