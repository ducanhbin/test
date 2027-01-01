package net.minecraftforge.common;
import java.util.*;import java.util.function.*;import net.minecraftforge.eventbus.api.*;
public final class MinecraftForge {
 public static final FakeBus EVENT_BUS=new FakeBus();
 public static final class FakeBus implements IEventBus {
  private final Map<Class<?>,List<Consumer<Object>>> handlers=new HashMap<>();
  @SuppressWarnings("unchecked")public<T>void addListener(EventPriority p,boolean r,Class<T> c,Consumer<T> fn){handlers.computeIfAbsent(c,k->new ArrayList<>()).add((Consumer<Object>)fn);}
  public void post(Object event){for(Consumer<Object> c:handlers.getOrDefault(event.getClass(),List.of()))c.accept(event);}
 }
}