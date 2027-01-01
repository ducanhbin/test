import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Binary contract only: reads candidate and original Pig2 ZIPs; neither is loaded or executed. */
public final class Pig2AccessContractSmoke {
 static final String PIG="kakiku/pig2mod/entity/Pig2", ACCESS="com/guardianvillager/combat/Pig2GameAccess";
 static final String ORIGINAL_SHA="40AF7684524B479426CED039A28594DDB7EFB4E872937BD9DB051F771D9B5DCC";
 static final String AT="META-INF/accesstransformer.cfg";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] read(ZipFile z,String n)throws IOException{ZipEntry e=z.getEntry(n);check(e!=null,"missing "+n);try(InputStream in=z.getInputStream(e)){return in.readAllBytes();}}
 static String sha(Path p)throws Exception{return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));}
 static Set<String> lines(ZipFile z)throws IOException{
   ZipEntry e=z.getEntry(AT);Set<String>s=new LinkedHashSet<>();if(e==null)return s;
   for(String line:new String(read(z,AT),StandardCharsets.UTF_8).split("\\R")){String v=line.split("#",2)[0].trim().replaceAll("\\s+"," ");if(!v.isEmpty())check(s.add(v),"duplicate AT line: "+v);}return s;
 }
 static String shape(AbstractInsnNode n){
  if(n instanceof VarInsnNode v)return "var:"+v.getOpcode()+":"+v.var;
  if(n instanceof TypeInsnNode t)return "type:"+t.getOpcode()+":"+t.desc;
  if(n instanceof FieldInsnNode f)return "field:"+f.getOpcode()+":"+f.owner+":"+f.name+":"+f.desc;
  if(n instanceof MethodInsnNode m)return "call:"+m.getOpcode()+":"+m.owner+":"+m.name+":"+m.desc;
  return "op:"+n.getOpcode();
 }
 static void exact(MethodNode m,String desc,List<String> body){
  check(m.desc.equals(desc),"unexpected descriptor "+m.name+": "+m.desc);
  check((m.access&(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC))==(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC),"nonpublic/static accessor "+m.name);
  check((m.access&(Opcodes.ACC_NATIVE|Opcodes.ACC_ABSTRACT))==0,"native/abstract accessor");
  check(m.tryCatchBlocks.isEmpty(),"unexpected handler "+m.name);
  List<String> actual=new ArrayList<>();for(AbstractInsnNode n:m.instructions)if(n.getOpcode()>=0)actual.add(shape(n));
  check(actual.equals(body),"unexpected accessor instructions "+m.name+" actual="+actual+" expected="+body);
 }
 public static void main(String[] args)throws Exception{
  check(args.length==3,"usage: Pig2AccessContractSmoke candidate.jar base-SVBK.jar original-Pig2.jar");
  Path candidate=Path.of(args[0]),base=Path.of(args[1]),pig2=Path.of(args[2]);check(sha(pig2).equals(ORIGINAL_SHA),"original Pig2 SHA mismatch");
  Set<String> expected=Set.of("public kakiku.pig2mod.entity.Pig2 mIsJisatsu","public kakiku.pig2mod.entity.Pig2 mLevelCallbackBackup","public kakiku.pig2mod.entity.Pig2 gAliveServerPigs");
  try(ZipFile z=new ZipFile(candidate.toFile());ZipFile old=new ZipFile(base.toFile())){
   Set<String> current=lines(z),previous=lines(old),added=new LinkedHashSet<>(current);added.removeAll(previous);
   check(current.containsAll(previous),"base AT rules accidentally removed");
   check(added.equals(expected),"AT changes exceed exact 3 fields: "+added);
   check(current.stream().noneMatch(x->x.contains("gJisatsuPigIDs")),"global Jisatsu ID AT forbidden");
   Set<String> names=new HashSet<>();for(Enumeration<? extends ZipEntry> e=z.entries();e.hasMoreElements();){String n=e.nextElement().getName();check(names.add(n),"duplicate jar entry "+n);check(!n.startsWith("kakiku/pig2mod/"),"Pig2 class/resource embedded: "+n);}
   ClassNode c=new ClassNode();new ClassReader(read(z,ACCESS+".class")).accept(c,0);
   check(c.name.equals(ACCESS)&&c.superName.equals("java/lang/Object")&&c.fields.isEmpty()&&c.interfaces.isEmpty(),"unexpected accessor class structure");
   check(c.methods.size()==5,"unexpected accessor method count "+c.methods.size());
   Map<String,MethodNode> methods=new HashMap<>();for(MethodNode m:c.methods)check(methods.put(m.name,m)==null,"duplicate method");
   String cast="type:"+Opcodes.CHECKCAST+":"+PIG,load="var:"+Opcodes.ALOAD+":0";
   exact(methods.get("ending"),"(Ljava/lang/Object;)Z",List.of(load,cast,"field:"+Opcodes.GETFIELD+":"+PIG+":mIsJisatsu:Z","op:"+Opcodes.IRETURN));
   exact(methods.get("setEnding"),"(Ljava/lang/Object;Z)V",List.of(load,cast,"var:"+Opcodes.ILOAD+":1","field:"+Opcodes.PUTFIELD+":"+PIG+":mIsJisatsu:Z","op:"+Opcodes.RETURN));
   exact(methods.get("alive"),"(Ljava/lang/Object;)Ljava/util/Set;",List.of(load,cast,"op:"+Opcodes.POP,"field:"+Opcodes.GETSTATIC+":"+PIG+":gAliveServerPigs:Ljava/util/Set;","op:"+Opcodes.ARETURN));
   exact(methods.get("backup"),"(Ljava/lang/Object;)Ljava/lang/Object;",List.of(load,cast,"field:"+Opcodes.GETFIELD+":"+PIG+":mLevelCallbackBackup:Lnet/minecraft/world/level/entity/EntityInLevelCallback;","op:"+Opcodes.ARETURN));
   exact(methods.get("shuttingDown"),"()Z",List.of("call:"+Opcodes.INVOKESTATIC+":"+PIG+":isOshimai:()Z","op:"+Opcodes.IRETURN));
   System.out.println("PASS Pig2 binary AT/ASM access contract: exactly 3 new fields, 5 methods exact opcode sequences, original Pig2 SHA "+ORIGINAL_SHA+", no embedded altered Pig2.");
   System.out.println("Candidate SHA256 "+sha(candidate));
  }
 }
}