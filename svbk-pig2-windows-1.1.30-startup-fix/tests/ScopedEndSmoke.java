import com.guardianvillager.combat.ScopedPig2End;
import kakiku.pig2mod.entity.Pig2;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.UUID;
public final class ScopedEndSmoke {
    enum Reason {DISCARDED,KILLED}
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static UUID u(int i){return new UUID(0,i);}
    static Pig2 add(ServerLevel l,int i){Pig2 p=new Pig2(l,i,u(i));l.index.put(i,p);return p;}
    public static void main(String[] args)throws Exception{
        ServerLevel qa=new ServerLevel("SVBK QA - TEST COPY"),original=new ServerLevel("New World (15)");
        Pig2 a=add(qa,1),b=add(qa,2),peer=add(qa,3),outside=add(original,4),fake=new Pig2(qa,1,u(1));
        check(!ScopedPig2End.contact(outside)&&outside.discards==0,"non-QA contact returns to original pipeline");ScopedPig2End.arm(outside);check(!ScopedPig2End.claimServer(outside),"world gate");
        ScopedPig2End.arm(fake);check(!ScopedPig2End.claimServer(fake),"fake object gate");
        check(ScopedPig2End.contact(a)&&ScopedPig2End.contact(a)&&a.discards==1,"contact only stock discard once while queued");check(!ScopedPig2End.contact(new Object()),"ordinary contact must remain on legacy path");ScopedPig2End.arm(b);
        check(!ScopedPig2End.claimServer(peer),"unselected mob protected");
        check(!ScopedPig2End.claimServer(fake),"identity spoof blocked");
        check(ScopedPig2End.claimServer(a)&&ScopedPig2End.claimServer(b),"multiple selected exact targets");
        check(!ScopedPig2End.claimServer(a),"one shot");
        net.minecraft.client.Minecraft.current=qa.m_7654_();ClientLevel client=new ClientLevel();Pig2 ca=new Pig2(client,1,u(1)),cb=new Pig2(client,2,u(2));
        check(!ScopedPig2End.claimClient(ca,Reason.DISCARDED),"not yet ready");
        ScopedPig2End.ready(a);ScopedPig2End.ready(b);
        check(!ScopedPig2End.claimClient(new Pig2(client,1,u(99)),Reason.DISCARDED),"wrong UUID");
        check(!ScopedPig2End.claimClient(new Pig2(client,99,u(1)),Reason.DISCARDED),"wrong ID");
        check(!ScopedPig2End.claimClient(ca,Reason.KILLED),"wrong reason");check(!ScopedPig2End.claimClient(new Pig2(new ClientLevel("nether"),1,u(1)),Reason.DISCARDED),"wrong dimension");
        net.minecraft.client.Minecraft.current=new net.minecraft.client.server.IntegratedServer("SVBK QA - TEST COPY");check(!ScopedPig2End.claimClient(ca,Reason.DISCARDED),"same dimension new session rejected");net.minecraft.client.Minecraft.current=qa.m_7654_();check(ScopedPig2End.claimClient(ca,Reason.DISCARDED),"matching local client");ca.removed=true;ScopedPig2End.verifyClient(client,1);
        check(!ScopedPig2End.claimClient(ca,Reason.DISCARDED),"one shot client");
        check(ScopedPig2End.completeServer(b),"explicit no-op rollback");
        check(!ScopedPig2End.claimClient(cb,Reason.DISCARDED),"rollback invalidates ticket");
        qa.index.remove(1);a.removed=true;check(!ScopedPig2End.completeServer(a),"teardown complete, no rollback");
        add(qa,6);qa.tick=1;ScopedPig2End.verifyStep(qa);qa.tick=20;ScopedPig2End.verifyStep(qa);qa.tick=100;ScopedPig2End.verifyStep(qa);
        check(qa.index.get(3)==peer&&original.index.get(4)==outside&&qa.index.get(2)==b,"unselected and original world untouched");
        ServerLevel burst=new ServerLevel("SVBK QA - TEST COPY");net.minecraft.client.Minecraft.current=burst.m_7654_();
        java.util.List<Pig2> pending=new java.util.ArrayList<>();for(int i=100;i<140;i++)pending.add(add(burst,i));
        int completed=0;
        for(int tick=1;tick<=25;tick++) {
            burst.tick=tick;
            for(Pig2 p:pending)if(!p.removed)ScopedPig2End.arm(p);
            int thisTick=0;
            for(Pig2 p:pending)if(!p.removed&&ScopedPig2End.claimServer(p)) {
                thisTick++;ScopedPig2End.ready(p);burst.index.remove(p.m_19879_());p.removed=true;
                check(!ScopedPig2End.completeServer(p),"removed target no rollback");
                Pig2 counterpart=new Pig2(client,p.m_19879_(),p.m_20148_());check(ScopedPig2End.claimClient(counterpart,Reason.DISCARDED),"matching burst client");counterpart.removed=true;ScopedPig2End.verifyClient(client,p.m_19879_());completed++;
            }
            check(thisTick<=2,"per server tick cap");
        }
        check(completed==40,"backpressure retry drains forty targets");
        net.minecraft.client.server.IntegratedServer shared=new net.minecraft.client.server.IntegratedServer("SVBK QA - TEST COPY");ServerLevel d1=new ServerLevel(shared),d2=new ServerLevel(shared);Pig2 one=add(d1,201),two=add(d2,202),three=add(d1,203);ScopedPig2End.arm(one);ScopedPig2End.arm(two);ScopedPig2End.arm(three);d1.tick=5;d2.tick=5;check(ScopedPig2End.claimServer(one)&&ScopedPig2End.claimServer(two)&&!ScopedPig2End.claimServer(three),"two total across dimensions in same server tick");ScopedPig2End.ready(one);d1.splitUuid=true;check(!ScopedPig2End.completeServer(one),"partial index inconclusive no rollback");
        String logs=java.nio.file.Files.readString(java.nio.file.Path.of(System.getenv("LOCALAPPDATA"),"SVBK-Overlay","target.log"));check(logs.contains("postcheck requested+1")&&logs.contains("postcheck requested+20")&&logs.contains("postcheck requested+100")&&logs.contains("newSameType=[6/"+u(6)),"replacement verification samples");
        System.out.println("PASS QA gate, 40-target bounded queue drain (max2/tick), exact identity, peer/world exclusion, matching client/dimension, rollback and stock contact only");
    }
}