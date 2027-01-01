package com.guardianvillager;
import java.util.concurrent.atomic.AtomicBoolean;
/** Common-side intent marker. Dedicated servers never load client renderer classes. */
public final class ProjectionControl {
    private static final AtomicBoolean recall = new AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicLong recallCount = new java.util.concurrent.atomic.AtomicLong();
    private ProjectionControl() {}
    public static void requestRecall() {recallCount.incrementAndGet();recall.set(true);}
    public static boolean consumeRecall() {return recall.getAndSet(false);}
    public static long recallGeneration() {return recallCount.get();}
    public static boolean pendingRecall() {return recall.get();}
    public static void clear() {recall.set(false);}
}
