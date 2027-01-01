import com.guardianvillager.combat.*;
import java.nio.file.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
public final class LateLocalScopeSmoke {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static IntegratedServer server(Path p,String n){IntegratedServer s=new IntegratedServer(p,n);new ServerLevel(s,"overworld");return s;}
 public static void main(String[] args)throws Exception{
  Path profile=LateLocalTestPaths.profile();Path saves=Files.createDirectories(profile.resolve("saves"));
  Path a=Files.createDirectories(saves.resolve("Arbitrary Local Save A")),b=Files.createDirectories(saves.resolve("Local Save B"));
  Path nested=Files.createDirectories(a.resolve("nested")),outside=Files.createDirectories(profile.resolve("outside")),wrongProfile=Files.createDirectories(profile.getParent().resolve("other-profile"));
  Path wrongProfileSave=Files.createDirectories(wrongProfile.resolve("saves/also-local"));
  QaSwordScope.configure(profile);IntegratedServer first=server(a,"A custom display"),second=server(b,"A custom display");
  check(!QaSwordScope.isQaServer(first),"no lazy activation");
  check(QaSwordScope.begin(first)&&QaSwordScope.isQaServer(first)&&!QaSwordScope.isQaServer(second),"arbitrary direct child A active");
  check(QaSwordScope.begin(second)&&QaSwordScope.isQaServer(second)&&!QaSwordScope.isQaServer(first),"same display different save B exact session");
  QaSwordScope.reset(first);check(QaSwordScope.isQaServer(second),"late old reset must not close new session");
  check(QaSwordScope.begin(server(a.resolve("."),"ROOT trailing dot")),"benign Minecraft ROOT trailing dot accepted");check(!QaSwordScope.begin(server(nested,"nested")),"nested world rejected");
  check(!QaSwordScope.begin(server(saves,"root")),"saves parent rejected");
  check(!QaSwordScope.begin(server(outside,"outside")),"outside saves rejected");
  check(!QaSwordScope.begin(server(saves.resolve("missing"),"missing")),"missing folder rejected");
  check(!QaSwordScope.begin(server(a.resolve("..").resolve(a.getFileName()),"alias")),"lexical alias rejected");
  MinecraftServer dedicated=new MinecraftServer(a,"A custom display");new ServerLevel(dedicated,"overworld");check(!QaSwordScope.begin(dedicated),"dedicated server rejected");
  String link=System.getenv("SVBK_TEST_LINK");check(link!=null,"fixture requires a Windows junction to prove link escape");Path junction=Path.of(link);
  check(Files.isDirectory(junction)&&!junction.toRealPath().equals(junction),"fixture is a redirect");
  check(!QaSwordScope.begin(server(junction,"linked outside")),"junction escape rejected");
  String alias=System.getenv("SVBK_TEST_ALIAS");check(alias!=null,"fixture requires same-save junction");
  check(!QaSwordScope.begin(server(Path.of(alias),"linked inside")),"junction alias to authorized direct save rejected");
  QaSwordScope.configure(wrongProfile);check(!QaSwordScope.begin(server(wrongProfileSave,"outside dcmm profile")),"different configured gameDir refused");
  QaSwordScope.configure(profile);check(QaSwordScope.begin(first),"exact dcmm profile remains usable");
  first.published=true;check(!QaSwordScope.isQaServer(first),"LAN publishing revokes current scope immediately");first.published=false;check(!QaSwordScope.isQaServer(first),"publication revoke cannot silently rearm");IntegratedServer lan=server(b,"LAN hosted");lan.published=true;check(!QaSwordScope.begin(lan),"published integrated server rejected at begin");QaSwordScope.reset(first);check(!QaSwordScope.isQaServer(first),"stop closes generation");
  System.out.println("PASS local scope: arbitrary direct canonical saves, exact session and profile, nested/root/missing/outside/lexical alias/junction escape+alias/dedicated rejected");
 }
}