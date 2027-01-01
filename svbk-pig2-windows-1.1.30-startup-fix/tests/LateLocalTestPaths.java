import java.nio.file.*;
/** Uses an isolated child-process APPDATA provided by LateLocalCheck.ps1, never real user saves. */
public final class LateLocalTestPaths {
 public static Path profile() throws Exception {String app=System.getenv("SVBK_TEST_APPDATA");if(app==null||!app.equals(System.getenv("APPDATA")))throw new IllegalStateException("refusing test without isolated APPDATA");return Files.createDirectories(Path.of(app).resolve(".minecraft/versions/dcmm")).toRealPath();}
}