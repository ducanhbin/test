import com.guardianvillager.ProjectionClock;
import com.guardianvillager.ProjectionControl;
import com.guardianvillager.ProjectionMotion;
import com.guardianvillager.client.ExternalBridge;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Matrix4f;
import org.joml.Vector3f;
public class BridgeSmoke {
    private static ByteBuffer read(Path p) throws Exception {return ByteBuffer.wrap(Files.readAllBytes(p)).order(ByteOrder.LITTLE_ENDIAN);}
    private static ByteBuffer awaitFlag(Path p,int mask,boolean on) throws Exception {
        long deadline=System.nanoTime()+4_000_000_000L;
        while(System.nanoTime()<deadline){
            if(Files.exists(p)){
                ByteBuffer b=read(p);
                if(b.remaining()==80&&b.getInt(0)==0x4b425653&&b.getLong(8)==b.getLong(72)
                    &&((b.getInt(16)&mask)!=0)==on)return b;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Timed out waiting for bridge flags "+mask+"="+on);
    }
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("svbk-bridge-");System.setProperty("svbk.overlay.dir",dir.toString());
        Path state=dir.resolve("SVBK-Overlay/state.bin");
        ExternalBridge.worldEntered(true);ExternalBridge.pulse();awaitFlag(state,1,true);
        long now=System.currentTimeMillis();ProjectionClock.accept(new ProjectionMotion().place(0,64,0,now,160),"minecraft:overworld",now,System.nanoTime());
        ExternalBridge.capture(new Matrix4f().perspective((float)Math.toRadians(70),16f/9f,.05f,128f),new Vector3f(0,0,-6),1920,1080);
        ExternalBridge.pulse();ByteBuffer a=awaitFlag(state,16,true);
        if(a.capacity()!=80||a.getInt(0)!=0x4b425653||a.getInt(4)!=2||(a.getInt(16)&1)==0||a.getLong(8)!=a.getLong(72)||(a.getInt(16)&16)==0||Math.abs(a.getFloat(56)-.5f)>.01f||Math.abs(a.getFloat(60)-.5f)>.01f)throw new AssertionError("active state invalid");
        ProjectionClock.close();Thread.sleep(160);ByteBuffer held=awaitFlag(state,1,true);
        if((held.getInt(16)&1)==0)throw new AssertionError("lost overlay after game clock stopped");
        ProjectionControl.requestRecall();ByteBuffer b=awaitFlag(state,1,false);
        if((b.getInt(16)&1)!=0||b.getLong(8)<=a.getLong(8))throw new AssertionError("recall state invalid");
        ProjectionControl.clear();ExternalBridge.worldEntered(false);ExternalBridge.worldEntered(true);awaitFlag(state,1,true);
        System.out.println("PASS bridge world entry without egg, screen anchor, clock stop persistence, recall, 80-byte protocol");
    }
}
