package net.minecraftforge.eventbus.api;
import java.util.function.Consumer;
public interface IEventBus {<T>void addListener(EventPriority p,boolean receiveCanceled,Class<T> c,Consumer<T> fn);}