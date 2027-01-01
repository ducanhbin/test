package com.guardianvillager.client;

import com.guardianvillager.ProjectionClock;
import com.guardianvillager.ProjectionControl;
import com.guardianvillager.ProjectionMotion;
import java.io.IOException;
import com.guardianvillager.hybrion.HybrionBundle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.lang.reflect.Method;

/** One-way client state bridge. No native injection, service, or process manipulation. */
public final class ExternalBridge {
    private static long sequence;
    private static boolean warned;
    private static ScheduledExecutorService writer;
    private static boolean launchAttempted;
    private static boolean directWrite=Boolean.getBoolean("svbk.overlay.directStateWrite");
    private static volatile long lastWriteNanos;
    private static volatile long lastHeartbeatCheck;
    private static volatile boolean heartbeatReady;
    private static volatile long heartbeatExpectedPid=-1L;
    private static volatile Process overlayProcess;
    private static boolean worldWasPresent;
    private static boolean latchedActive;
    private static boolean everSent;
    private static long recallSeen;
    private static float savedYaw,savedStride,savedAge,savedHead;
    private static volatile Anchor anchor;
    private static Method[] matrixRead,pointRead;
    private static boolean anchorWarned;
    private record Anchor(float x,float y,float scale,long at) {}
    private static int savedFlags;
    private ExternalBridge() {}

    public static synchronized void pulse() {
        if(writer!=null)return;
        writer=Executors.newSingleThreadScheduledExecutor(task -> {
            Thread t=new Thread(task,"SVBK-overlay-bridge");t.setDaemon(true);return t;
        });
        writer.scheduleAtFixedRate(ExternalBridge::safeWrite,0,50,TimeUnit.MILLISECONDS);
    }
    /** Start the companion on the first world entry, even if an item-use event is cancelled. */
    public static synchronized void worldEntered(boolean present) {
        if(present&&!worldWasPresent){latchedActive=true;everSent=true;savedFlags=1;}
        worldWasPresent=present;
    }
    public static boolean externalReady() {
        long now=System.nanoTime(),written=lastWriteNanos;
        if(written==0||now-written<0||now-written>=2_000_000_000L)return false;
        Process process=overlayProcess;
        long expectedPid=0;
        try {
            // A live Process handle alone proves nothing about renderer readiness.
            // If the bridge owns a live companion, the heartbeat must match its PID.
            if(process!=null&&process.isAlive()){
                expectedPid=process.pid();
                if(expectedPid<=0||expectedPid>0xffff_ffffL)return false;
            }
        }catch(RuntimeException|LinkageError unavailable){
            heartbeatReady=false;heartbeatExpectedPid=-1;lastHeartbeatCheck=0;return false;
        }
        long elapsed=now-lastHeartbeatCheck;
        if(heartbeatExpectedPid==expectedPid&&elapsed>=0&&elapsed<250_000_000L)return heartbeatReady;
        boolean ready=false;
        try {
            Path file=baseDirectory().resolve("heartbeat.bin");
            if(Files.isRegularFile(file,java.nio.file.LinkOption.NOFOLLOW_LINKS)&&Files.size(file)==4){
                long age=System.currentTimeMillis()-Files.getLastModifiedTime(file,java.nio.file.LinkOption.NOFOLLOW_LINKS).toMillis();
                if(age>=-1000&&age<2500){
                    byte[] raw;
                    try(var in=Files.newInputStream(file,StandardOpenOption.READ,java.nio.file.LinkOption.NOFOLLOW_LINKS)){
                        raw=in.readNBytes(5);
                    }
                    if(raw.length==4){
                        long pid=Integer.toUnsignedLong(ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getInt());
                        ready=pid>0&&(expectedPid==0||pid==expectedPid)&&
                            ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
                    }
                }
            }
        }catch(IOException|RuntimeException|LinkageError ignored){}
        heartbeatExpectedPid=expectedPid;heartbeatReady=ready;lastHeartbeatCheck=now;
        return ready;
    }
    private static void safeWrite() {
        try {writeState();}
        catch(RuntimeException e) {if(!warned){System.err.println("[SVBK Overlay] bridge write failed: "+e);warned=true;}}
        if(latchedActive&&!launchAttempted){launchAttempted=true;launchOverlay();}
    }
    /** Called only from the original render thread after SVBK computes its camera-space title position. */
    public static void capture(Object projection,Object point,int width,int height) {
        if(projection==null||point==null||width<1||height<1)return;
        try {
            if(matrixRead==null){
                String[] names={"m00","m10","m20","m30","m01","m11","m21","m31","m03","m13","m23","m33"};
                Method[] ms=new Method[names.length];for(int i=0;i<ms.length;i++)ms[i]=projection.getClass().getMethod(names[i]);matrixRead=ms;
                pointRead=new Method[]{point.getClass().getMethod("x"),point.getClass().getMethod("y"),point.getClass().getMethod("z")};
            }
            float x=((Number)pointRead[0].invoke(point)).floatValue(),y=((Number)pointRead[1].invoke(point)).floatValue(),z=((Number)pointRead[2].invoke(point)).floatValue();
            float[] m=new float[12];for(int i=0;i<m.length;i++)m[i]=((Number)matrixRead[i].invoke(projection)).floatValue();
            float w=m[8]*x+m[9]*y+m[10]*z+m[11];
            if(!Float.isFinite(w)||w<=0.05f)return;
            float nx=.5f+.5f*(m[0]*x+m[1]*y+m[2]*z+m[3])/w;
            float ny=.5f-.5f*(m[4]*x+m[5]*y+m[6]*z+m[7])/w;
            float scale=Math.max(.25f,Math.min(1.4f,2.4f*height*m[5]/(2*w*300f)));
            if(Float.isFinite(nx)&&Float.isFinite(ny)&&Float.isFinite(scale)&&nx>-.25f&&nx<1.25f&&ny>-.25f&&ny<1.25f)
                anchor=new Anchor(nx,ny,scale,System.nanoTime());
        }catch(ReflectiveOperationException|RuntimeException e){
            if(!anchorWarned){System.err.println("[SVBK Overlay] screen projection unavailable: "+e);anchorWarned=true;}
        }
    }
    private static Path baseDirectory() {
        String base=System.getProperty("svbk.overlay.dir");
        if(base==null||base.isBlank())base=System.getenv("LOCALAPPDATA");
        if(base==null||base.isBlank())base=System.getProperty("user.home")+"/.local/share";
        return Path.of(base,"SVBK-Overlay");
    }
    private static void launchOverlay() {
        if(!System.getProperty("os.name","").startsWith("Windows") ||
           !java.util.Set.of("amd64","x86_64").contains(System.getProperty("os.arch","").toLowerCase(java.util.Locale.ROOT)) ||
           Boolean.getBoolean("svbk.overlay.autostart.disable")) return;
        try {
            Path dir=baseDirectory().resolve("1.1.30");
            Path exe=extractBundle(dir);
            Process process=new ProcessBuilder(exe.toString()).directory(dir.toFile()).start();
            overlayProcess=process;
            System.out.println("[SVBK Overlay] started Windows companion PID "+process.pid()+" at "+exe);
        } catch(Exception e) {
            System.err.println("[SVBK Overlay] automatic startup failed: "+e);
        }
    }
    static Path extractBundle(Path dir) throws IOException {return HybrionBundle.unpack(dir);}
    private static synchronized void writeState() {
        long now=System.currentTimeMillis();
        ProjectionMotion.Frame frame=ProjectionClock.frame();
        if(frame==null && !ProjectionControl.pendingRecall()) {
            ProjectionMotion previous=ProjectionContinuity.snapshot();
            if(previous!=null && previous.enabled) frame=previous.sample(now);
        }
        long generation=ProjectionControl.recallGeneration();
        boolean recalled=ProjectionControl.pendingRecall() || generation!=recallSeen;
        recallSeen=generation;
        if(recalled){latchedActive=false;savedFlags=0;everSent=true;}
        else if(frame!=null){
            float yaw=frame.yaw(),stride=(float)frame.stride(),age=(float)frame.age();
            if(Float.isFinite(yaw)&&Float.isFinite(stride)&&Float.isFinite(age)) {
                latchedActive=true;everSent=true;
                savedYaw=yaw;savedStride=stride;savedAge=age;savedHead=frame.head();
                savedFlags=1|(frame.walking()?2:0)|(frame.swing()>0?8:0);
            }
        }
        if(!everSent)return;
        int flags=latchedActive?savedFlags:0;
        boolean carried=ProjectionContinuity.carried();
        if(latchedActive && carried)flags|=4;
        Anchor place=anchor;
        if(latchedActive&&!carried&&place!=null&&System.nanoTime()-place.at<2_000_000_000L)flags|=16;
        float yaw=latchedActive?savedYaw:0f;
        float stride=latchedActive?savedStride:0f;
        float age=latchedActive?savedAge:0f;
        ByteBuffer b=ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN);
        long seq=++sequence;
        b.putInt(0x4b425653).putInt(2).putLong(seq).putInt(flags).putInt(0);
        b.putLong(ProcessHandle.current().pid()).putLong(now);
        b.putFloat(yaw).putFloat(stride).putFloat(age).putFloat(0f);
        b.putFloat((flags&16)!=0?place.x:.5f).putFloat((flags&16)!=0?place.y:.5f);
        b.putFloat((flags&16)!=0?place.scale:1f).putFloat(latchedActive?savedHead:0f).putLong(seq);
        Path dir=baseDirectory(),target=dir.resolve("state.bin"),tmp=dir.resolve("state."+ProcessHandle.current().pid()+".tmp");
        try{
            Files.createDirectories(dir);
            if(directWrite)Files.write(target,b.array(),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
            else {
                Files.write(tmp,b.array());
                try{
                    try{Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
                    catch(AtomicMoveNotSupportedException e){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
                }catch(AccessDeniedException e){
                    // Windows can deny replacing an open file even when the reader
                    // permits shared writes. The reader rejects incomplete records.
                    directWrite=true;
                    Files.write(target,b.array(),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
                    Files.deleteIfExists(tmp);
                    System.out.println("[SVBK Overlay] using direct state writes after Windows rename denial");
                }
            }
            lastWriteNanos=System.nanoTime();
            warned=false;
        }catch(IOException|SecurityException e){
            if(!warned){System.err.println("[SVBK Overlay] state bridge unavailable: "+e);warned=true;}
        }
    }
}
