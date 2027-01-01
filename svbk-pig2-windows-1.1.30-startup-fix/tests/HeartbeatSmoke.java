import com.guardianvillager.client.ExternalBridge;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

public final class HeartbeatSmoke {
    private static final class FakeProcess extends Process {
        final long id;final boolean broken;
        FakeProcess(long id,boolean broken){this.id=id;this.broken=broken;}
        @Override public OutputStream getOutputStream(){return OutputStream.nullOutputStream();}
        @Override public InputStream getInputStream(){return InputStream.nullInputStream();}
        @Override public InputStream getErrorStream(){return InputStream.nullInputStream();}
        @Override public int waitFor(){return 0;}
        @Override public int exitValue(){throw new IllegalThreadStateException();}
        @Override public void destroy(){}
        @Override public boolean isAlive(){if(broken)throw new UnsupportedOperationException("fixture");return true;}
        @Override public long pid(){return id;}
    }
    private static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);}
    private static void fresh(Field last)throws Exception{last.setLong(null,System.nanoTime());}
    public static void main(String[] args) throws Exception {
        Path base=Files.createTempDirectory("svbk-heartbeat-");
        System.setProperty("svbk.overlay.dir",base.toString());
        Field last=ExternalBridge.class.getDeclaredField("lastWriteNanos");last.setAccessible(true);
        Field process=ExternalBridge.class.getDeclaredField("overlayProcess");process.setAccessible(true);
        long pid=ProcessHandle.current().pid();
        fresh(last);
        check(!ExternalBridge.externalReady(),"No companion heartbeat");
        process.set(null,new FakeProcess(pid,false));fresh(last);
        check(!ExternalBridge.externalReady(),"Alive Process without heartbeat must not suppress internal draw");
        Path file=base.resolve("SVBK-Overlay/heartbeat.bin");Files.createDirectories(file.getParent());
        Files.write(file,ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt((int)pid).array());
        Thread.sleep(280);fresh(last);
        check(ExternalBridge.externalReady(),"Live matching companion heartbeat missed");
        process.set(null,new FakeProcess(pid==0xffff_ffffL?pid-1:pid+1,false));fresh(last);
        // Change the expected process identity inside the 250ms cache.
        check(!ExternalBridge.externalReady(),"Mismatched heartbeat accepted from cached prior process");
        process.set(null,new FakeProcess(pid,true));fresh(last);
        check(!ExternalBridge.externalReady(),"Process API failure did not fail closed");
        process.set(null,null);fresh(last);
        check(ExternalBridge.externalReady(),"Independent live heartbeat fallback missed");
        Files.setLastModifiedTime(file,FileTime.fromMillis(System.currentTimeMillis()-5000));
        Thread.sleep(280);fresh(last);
        check(!ExternalBridge.externalReady(),"Stale companion heartbeat accepted");
        Files.write(file,new byte[5]);
        Thread.sleep(280);fresh(last);
        check(!ExternalBridge.externalReady(),"Wrong heartbeat packet length accepted");
        System.out.println("PASS external renderer readiness: alive fake Process alone rejected; matching fresh heartbeat accepted; mismatch/cache/API failure/stale/bad length rejected; independent fallback accepted. No overlay launch.");
    }
}
