package com.guardianvillager.client;

/** Render-thread-only counters; the final swap can advance a stalled frame clock. */
public final class SwapFrameGate {
    private static long previous = Long.MIN_VALUE;
    private static long swaps;
    private static long recovered;

    private SwapFrameGate() {}

    public static long advance(long frame) {
        if (frame == previous) {
            frame++;
            recovered++;
        }
        previous = frame;
        swaps++;
        return frame;
    }

    public static void reset() {
        previous = Long.MIN_VALUE;
        swaps = recovered = 0;
    }

    public static long swaps() { return swaps; }
    public static long recovered() { return recovered; }
}
