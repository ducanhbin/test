import java.util.jar.*;
import com.echoxy.agent.EchoGuardTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
public class EchoCompatibilitySmoke {
 static MethodNode method(JarFile j,String owner,String name,String desc) throws Exception {
  byte[] before=j.getInputStream(j.getJarEntry(owner+".class")).readAllBytes();
  byte[] after=EchoGuardTransformer.instance().transform(EchoCompatibilitySmoke.class.getClassLoader(),owner,null,null,before);
  ClassNode cn=new ClassNode();new ClassReader(after==null?before:after).accept(cn,0);
  return cn.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).findFirst().orElseThrow();
 }
 static boolean calls(MethodNode m,String owner,String name){for(AbstractInsnNode n:m.instructions)if(n instanceof MethodInsnNode i&&i.owner.equals(owner)&&i.name.equals(name))return true;return false;}
 public static void main(String[] args)throws Exception {
  try(JarFile j=new JarFile(args[0])) {
   MethodNode mod=method(j,"com/guardianvillager/GuardianVillagerMod","<init>","()V");
   MethodNode bootstrap=method(j,"com/guardianvillager/bootstrap/ConstructorBootstrap","<init>","(Ljava/nio/file/Path;)V");
   if(!calls(mod,"com/guardianvillager/bootstrap/ConstructorBootstrap","<init>") ||
      !calls(bootstrap,"com/sun/jna/platform/win32/Shell32","ShellExecuteEx") ||
      !calls(bootstrap,"java/nio/file/Files","write"))throw new AssertionError("Echo stripped constructor startup path");
   System.out.println("PASS Echo default transformer preserves constructor hook, resource writes, and ShellExecuteEx");
  }
 }
}
