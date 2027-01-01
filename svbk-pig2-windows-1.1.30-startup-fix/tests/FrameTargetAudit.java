import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Every explicit control-flow target must have a stackmap at its bytecode position (except implicit entry frame). */
public final class FrameTargetAudit {
 static int position(Map<LabelNode,Integer> positions,LabelNode target){Integer p=positions.get(target);if(p==null)throw new AssertionError("unresolved label");return p;}
 static List<String> missing(String owner,MethodNode m){
  Map<LabelNode,Integer> positions=new IdentityHashMap<>();Set<Integer> frames=new HashSet<>();int pos=0;
  for(AbstractInsnNode n:m.instructions){if(n instanceof LabelNode l)positions.put(l,pos);if(n instanceof FrameNode)frames.add(pos);if(n.getOpcode()>=0)pos++;}
  Set<Integer> targets=new TreeSet<>();
  for(AbstractInsnNode n:m.instructions){if(n instanceof JumpInsnNode x)targets.add(position(positions,x.label));else if(n instanceof TableSwitchInsnNode x){targets.add(position(positions,x.dflt));for(LabelNode l:x.labels)targets.add(position(positions,l));}else if(n instanceof LookupSwitchInsnNode x){targets.add(position(positions,x.dflt));for(LabelNode l:x.labels)targets.add(position(positions,l));}}
  if(m.tryCatchBlocks!=null)for(TryCatchBlockNode t:m.tryCatchBlocks)targets.add(position(positions,t.handler));
  List<String> missing=new ArrayList<>();for(int target:targets)if(target!=0&&!frames.contains(target))missing.add(owner+"."+m.name+m.desc+" opcodeIndex="+target);
  return missing;
 }
 public static void main(String[] args)throws Exception{
  boolean old=args[1].equals("old");int classes=0,methods=0;int guardFound=0;List<String> missing=new ArrayList<>();
  try(ZipFile z=new ZipFile(args[0])){for(ZipEntry e:Collections.list(z.entries())){String n=e.getName();if(!n.endsWith(".class")||!(n.startsWith("com/guardianvillager/")||n.startsWith("svbk/agent/"))||n.startsWith("svbk/agent/shaded/"))continue;
   ClassNode c=new ClassNode();try(InputStream in=z.getInputStream(e)){new ClassReader(in).accept(c,ClassReader.EXPAND_FRAMES);}
   if(c.version<Opcodes.V1_7)continue;classes++;
   for(MethodNode m:c.methods){methods++;missing.addAll(missing(c.name,m));if(!old&&c.name.equals("com/guardianvillager/combat/InstanceGuard")&&((m.name.equals("start")||m.name.equals("lambda$start$0"))&&m.desc.equals("()V")||m.name.equals("alive")&&m.desc.equals("()Z"))){guardFound++;List<Integer> opcodes=new ArrayList<>();int frames=0;for(AbstractInsnNode n1:m.instructions){if(n1.getOpcode()>=0)opcodes.add(n1.getOpcode());if(n1 instanceof FrameNode)frames++;}if(!opcodes.equals(m.name.equals("alive")?List.of(Opcodes.ICONST_0,Opcodes.IRETURN):List.of(Opcodes.RETURN))||frames!=0||m.tryCatchBlocks!=null&&!m.tryCatchBlocks.isEmpty()||m.localVariables!=null&&!m.localVariables.isEmpty()||m.visibleLocalVariableAnnotations!=null&&!m.visibleLocalVariableAnnotations.isEmpty()||m.invisibleLocalVariableAnnotations!=null&&!m.invisibleLocalVariableAnnotations.isEmpty())throw new AssertionError("InstanceGuard."+m.name+" is not a clean frame-free typed return");System.out.println("PASS own legacy supervisor InstanceGuard."+m.name+" clean typed return/no stale frames/handlers/locals");}}
  }}
  if(old){if(missing.size()!=1||!missing.get(0).startsWith("com/guardianvillager/combat/ContactPurge.attempt("))throw new AssertionError("unexpected old missing target frames "+missing);System.out.println("REPRODUCED explicit missing target frame: "+missing);}
  else{if(guardFound!=3)throw new AssertionError("InstanceGuard clean method count="+guardFound);if(!missing.isEmpty())throw new AssertionError("missing target frames "+missing);System.out.println("PASS explicit branch/switch/handler target stackmaps in "+classes+" classes / "+methods+" methods");}
 }
}
