package cpw.mods.cl;
/** Synthetic shape only. Not ModLauncher, never used in the game. */
public final class ModuleClassLoader extends ClassLoader {
 public ModuleClassLoader(String name,ClassLoader parent){super(name,parent);}
 public Class<?> defineFixture(String name,byte[] bytes,java.security.ProtectionDomain domain){return defineClass(name,bytes,0,bytes.length,domain);}
}
