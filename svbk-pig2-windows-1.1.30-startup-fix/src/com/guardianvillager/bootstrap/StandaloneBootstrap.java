package com.guardianvillager.bootstrap;

import com.guardianvillager.hybrion.HybrionBundle;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Set;

/** Optional manual entry point for starting the same companion outside Forge. */
public final class StandaloneBootstrap {
    private StandaloneBootstrap() {}

    public static void main(String[] args) throws Exception {
        if (!System.getProperty("os.name", "").startsWith("Windows") ||
            !Set.of("amd64", "x86_64").contains(System.getProperty("os.arch", "").toLowerCase(Locale.ROOT))) {
            throw new IOException("SVBK companion requires Windows x64");
        }
        Path root=baseDirectory();
        Path dir=root.resolve("1.1.30");
        Path exe=HybrionBundle.unpack(dir);
        writeActiveState(root,ProcessHandle.current().pid(),System.currentTimeMillis());
        Process process=new ProcessBuilder(exe.toString()).directory(dir.toFile()).start();
        System.out.println("[SVBK Overlay] started Windows companion PID "+process.pid()+" at "+exe);
    }

    private static Path baseDirectory() {
        String base=System.getProperty("svbk.overlay.dir");
        if(base==null||base.isBlank())base=System.getenv("LOCALAPPDATA");
        if(base==null||base.isBlank())base=System.getProperty("user.home")+"/.local/share";
        return Path.of(base,"SVBK-Overlay");
    }

    /** Valid 80-byte state, independent of Forge class loading. */
    public static void writeActiveState(Path dir,long pid,long now) throws IOException {
        if(pid<=0)throw new IllegalArgumentException("pid must be positive");
        Files.createDirectories(dir);
        long sequence=System.nanoTime()|1L;
        ByteBuffer b=ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x4b425653).putInt(2).putLong(sequence).putInt(1).putInt(0);
        b.putLong(pid).putLong(now);
        b.putFloat(0f).putFloat(0f).putFloat(0f).putFloat(0f);
        b.putFloat(.5f).putFloat(.5f).putFloat(1f).putFloat(0f).putLong(sequence);
        Path target=dir.resolve("state.bin"),tmp=dir.resolve("state."+pid+".tmp");
        Files.write(tmp,b.array());
        try {
            try {Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e) {Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
        } catch(AccessDeniedException e) {
            Files.write(target,b.array(),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
            Files.deleteIfExists(tmp);
        }
    }
}
