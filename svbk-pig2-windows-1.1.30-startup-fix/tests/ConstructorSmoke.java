import com.guardianvillager.bootstrap.ConstructorBootstrap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ConstructorSmoke {
    public static void main(String[] args) throws Exception {
        Path home=Files.createTempDirectory("svbk-constructor-home-");
        Path game=Files.createTempDirectory("svbk-constructor-game-");
        System.setProperty("user.home",home.toString());
        System.setProperty("svbk.overlay.testRoot",home.toString());
        System.setProperty("os.name","Windows 11");
        System.setProperty("os.arch","amd64");
        new ConstructorBootstrap(game);
        Path root=home.resolve("SVBK-Overlay"),dir=root.resolve("1.1.30");
        for(String name:new String[]{"SVBK-Overlay-Windows-x64.exe","svbk-assets.bin","attack_dance.wav"})
            if(!Files.isRegularFile(dir.resolve(name))||Files.size(dir.resolve(name))<1)
                throw new AssertionError("Missing extracted resource: "+name);
        if(!Files.readString(dir.resolve("world-log.txt")).equals(game.resolve("logs/latest.log").toString()))
            throw new AssertionError("Wrong world log path");
        byte[] raw=Files.readAllBytes(root.resolve("state.bin"));
        ByteBuffer b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        if(raw.length!=80||b.getInt(0)!=0x4b425653||b.getInt(16)!=0||b.getLong(8)!=b.getLong(72))
            throw new AssertionError("Constructor must seed an inactive complete state");
        if(!Files.readString(root.resolve("bootstrap.log")).contains("smoke extraction complete"))
            throw new AssertionError("Constructor diagnostics not written");
        System.out.println("PASS constructor extracts three verified resources, writes world log path, and starts inactive");
    }
}
