package cpw.mods.modlauncher;
/** Synthetic named GAME loader only. No ModLauncher or original game code loaded. */
public final class TransformingClassLoader extends ClassLoader {
 public TransformingClassLoader(String name,ClassLoader parent){super(name,parent);}
 public Class<?> defineFixture(String name,byte[] bytes,java.security.ProtectionDomain domain){return defineClass(name,bytes,0,bytes.length,domain);}
}
