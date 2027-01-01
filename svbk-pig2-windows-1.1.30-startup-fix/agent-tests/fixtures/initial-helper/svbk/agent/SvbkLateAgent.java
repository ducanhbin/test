package svbk.agent;
/** Test-only system-loader helper; never bundled. */
public final class SvbkLateAgent {
 public static int mode,calls;
 public static byte[] seen,result;
 public static Throwable thrown;
 public static Object patchPig2InitialStockReturn(Module module,ClassLoader loader,String name,Class<?> redef,java.security.ProtectionDomain domain,byte[] stock)throws Throwable {
  calls++;seen=stock;
  if(mode==1)return result;
  if(mode==2)return null;
  if(mode==3)return "synthetic nonbyte";
  if(mode==4)throw thrown;
  return stock;
 }
}
