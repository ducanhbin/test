import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Read-only contract check against the actual published 1.20.1 client binary. */
public class TargetContract {
 static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
 public static void main(String[] a)throws Exception {
  try(JarFile j=new JarFile(a[0])) {
   ClassNode c=new ClassNode();new ClassReader(j.getInputStream(j.getJarEntry("com/mojang/blaze3d/systems/RenderSystem.class"))).accept(c,0);
   MethodNode flip=c.methods.stream().filter(m->m.name.equals("flipFrame")&&m.desc.equals("(J)V")).findFirst().orElseThrow();
   check((flip.access&Opcodes.ACC_STATIC)!=0,"flipFrame must be static");
   int sites=0;for(AbstractInsnNode i:flip.instructions)if(i instanceof MethodInsnNode m&&m.owner.equals("org/lwjgl/glfw/GLFW")&&m.name.equals("glfwSwapBuffers")&&m.desc.equals("(J)V"))sites++;
   check(sites==1,"Expected exactly one final swap call, got "+sites);
   check(c.methods.stream().anyMatch(m->m.name.equals("isOnRenderThread")&&m.desc.equals("()Z")),"Missing render-thread check");
  }
  try(JarFile j=new JarFile(a[1])) {
   check(j.getJarEntry("net/minecraftforge/client/event/ClientPlayerNetworkEvent$LoggingOut.class")!=null,"Missing LoggingOut event");
  }
  System.out.println("PASS: 1.20.1 RenderSystem.flipFrame(J)V has one GLFW swap; Forge 47.2.0 has LoggingOut event");
  for(String f:a)System.out.println(Path.of(f).getFileName()+" SHA-256 "+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(f)))));
 }
}
