import java.lang.reflect.*;
import java.nio.file.*;
/** Loads but never initializes packaged classes, forces HotSpot Java 17 verification. */
public final class VerifyPackagedClassSmoke {
  static void audit(Path jar)throws Exception{
   int verified=0;java.util.List<String> missing=new java.util.ArrayList<>();
   try(java.util.zip.ZipFile z=new java.util.zip.ZipFile(jar.toFile())){
    for(java.util.zip.ZipEntry e:java.util.Collections.list(z.entries())){
     String n=e.getName();if(!n.startsWith("com/guardianvillager/")||!n.endsWith(".class"))continue;
     String cls=n.substring(0,n.length()-6).replace('/','.');
     try{Class<?> c=Class.forName(cls,false,ClassLoader.getSystemClassLoader());if(!Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath().equals(jar))throw new AssertionError("wrong class source "+cls);
      c.getDeclaredConstructors();c.getDeclaredMethods();c.getDeclaredFields();verified++;
     }catch(NoClassDefFoundError | ClassNotFoundException absent){missing.add(cls+": "+absent.getMessage());}
     catch(VerifyError | ClassFormatError incompatible){throw new AssertionError("JVM verifier failure in actual packaged "+cls,incompatible);}
    }}
   System.out.println("JVM verified without initialization: "+verified+" packaged mod classes; unresolved offline dependencies="+missing.size());
   for(String msg:missing)System.out.println("INCONCLUSIVE offline dependency: "+msg);
   if(missing.stream().anyMatch(x->x.contains("ContactPurge")||x.contains("InstanceGuard")))throw new AssertionError("critical class unresolved");
 }
 public static void main(String[] args)throws Exception{
   Path jar=Path.of(args[0]).toRealPath();boolean expectOld=args[1].equals("old");
   String name="com.guardianvillager.combat.ContactPurge";
   try{
    Class<?> c=Class.forName(name,false,ClassLoader.getSystemClassLoader());
    if(!Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath().equals(jar))throw new AssertionError("wrong packaged source");
    Method[] methods=c.getDeclaredMethods();
    boolean attempt=false;for(Method m:methods)if(m.getName().equals("attempt")&&m.getParameterCount()==3)attempt=true;
    if(!attempt)throw new AssertionError("attempt method missing");
    if(expectOld)throw new AssertionError("old packaged class unexpectedly verified by HotSpot");
    System.out.println("PASS HotSpot Java17 -Xverify:all actual packaged ContactPurge, getDeclaredMethods, no initialization (methods="+methods.length+")");audit(jar);
   }catch(VerifyError e){
    if(!expectOld)throw e;
    String m=e.getMessage();
    if(m==null||!m.contains("Expecting a stackmap frame at branch target 62")||!m.contains("ContactPurge.attempt")||!m.contains("@34"))throw new AssertionError("not exact prior runtime VerifyError",e);
    System.out.println("REPRODUCED exact old HotSpot VerifyError: ContactPurge.attempt @34 ifeq target62 missing frame");
   }
 }
}
