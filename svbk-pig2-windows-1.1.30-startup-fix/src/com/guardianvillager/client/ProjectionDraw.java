package com.guardianvillager.client;

import org.lwjgl.opengl.GL14C;
import org.lwjgl.system.MemoryStack;

/** One batch with the same topology, first vertex and count as the existing mesh. */
public final class ProjectionDraw {
    private ProjectionDraw() {}
    public static void draw(int mode, int first, int count) {
        if (first < 0 || count < 0) throw new IllegalArgumentException("Negative vertex range");
        if (count == 0) return;
        if (ExternalBridge.externalReady()) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GL14C.glMultiDrawArrays(mode, stack.ints(first), stack.ints(count));
        }
    }
}
