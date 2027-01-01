import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
public class ContactBranchSmoke {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static MethodNode method(JarFile jar,String name)throws Exception {ClassNode c=new ClassNode();new ClassReader(jar.getInputStream(jar.getJarEntry("com/guardianvillager/combat/ContactPurge.class"))).accept(c,0);return c.methods.stream().filter(m->m.name.equals(name)).findFirst().orElseThrow();}
    static int moveCount(MethodNode m){return (int)Arrays.stream(m.instructions.toArray()).filter(n->n instanceof MethodInsnNode x&&x.owner.equals("com/guardianvillager/combat/CombatAccess")&&x.name.equals("position")).count();}
    static int extremeCount(MethodNode m){return (int)Arrays.stream(m.instructions.toArray()).filter(n->n instanceof LdcInsnNode x&&x.cst.equals(80000000d)).count();}
    public static void main(String[] a)throws Exception {
        try(JarFile original=new JarFile(a[0]);JarFile candidate=new JarFile(a[1])){
            MethodNode before=method(original,"attempt"),after=method(candidate,"attempt");
            AbstractInsnNode[] nodes=after.instructions.toArray();
            MethodInsnNode scoped=(MethodInsnNode)Arrays.stream(nodes).filter(n->n instanceof MethodInsnNode x&&x.owner.equals("com/guardianvillager/combat/ScopedPig2End")&&x.name.equals("contact")).findFirst().orElseThrow();
            check(scoped.getNext() instanceof JumpInsnNode jump&&jump.getOpcode()==Opcodes.IFEQ,"ordinary branch gate");
            JumpInsnNode jump=(JumpInsnNode)scoped.getNext();
            int start=after.instructions.indexOf(scoped),end=after.instructions.indexOf(jump.label);
            check(end>start,"branch direction");boolean returnFalse=false,retry=false;
            for(int i=start+1;i<end;i++){
                AbstractInsnNode n=nodes[i];check(!(n instanceof LdcInsnNode v&&v.cst.equals(80000000d)),"protected branch extreme coordinates");
                check(!(n instanceof MethodInsnNode v&&v.owner.equals("com/guardianvillager/combat/CombatAccess")),"protected branch raw movement");
                if(n.getOpcode()==Opcodes.IRETURN&&n.getPrevious().getOpcode()==Opcodes.ICONST_0)returnFalse=true;
                if(n instanceof FieldInsnNode v&&v.name.equals("nextTry"))retry=true;
            }
            check(returnFalse&&retry,"failure retry schedule without premature success");
            AbstractInsnNode next=jump.label.getNext();while(next!=null&&next.getOpcode()<0)next=next.getNext();
            check(next instanceof MethodInsnNode m&&m.owner.equals("com/guardianvillager/combat/CombatAccess")&&m.name.equals("rawPosition"),"ordinary branch falls into stock path");
            check(moveCount(before)==moveCount(after)&&extremeCount(before)==extremeCount(after),"ordinary raw-position instructions preserved");
            check(Arrays.stream(nodes).limit(start).anyMatch(n->n instanceof MethodInsnNode m&&m.name.equals("target")),"must be after existing target predicate");
            check(method(original,"tick").instructions.size()==method(candidate,"tick").instructions.size(),"ordinary region iteration changed");
            System.out.println("PASS compatible contact branch returns before 80M position, preserves existing target selection/retry/ordinary region path");
        }
    }
}