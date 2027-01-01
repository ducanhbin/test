import com.guardianvillager.bootstrap.StandaloneBootstrap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

public final class BootstrapSmoke {
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("svbk-bootstrap-");
        StandaloneBootstrap.writeActiveState(dir,12345L,1700000000000L);
        byte[] bytes=Files.readAllBytes(dir.resolve("state.bin"));
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if(bytes.length!=80||b.getInt(0)!=0x4b425653||b.getInt(4)!=2||b.getInt(16)!=1||b.getInt(20)!=0||
           b.getLong(24)!=12345L||b.getLong(32)!=1700000000000L||b.getLong(8)!=b.getLong(72)||
           b.getFloat(56)!=.5f||b.getFloat(60)!=.5f||b.getFloat(64)!=1f)
            throw new AssertionError("Invalid standalone active state");
        System.out.println("PASS standalone boot writes a valid 80-byte active state without Forge");
    }
}
