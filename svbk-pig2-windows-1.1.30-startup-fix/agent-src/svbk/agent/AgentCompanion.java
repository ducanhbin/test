package svbk.agent;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Starts only the verified, bundled dcmm companion at the user's game launch. */
public final class AgentCompanion {
    private static final String VERSION="1.1.30";
    private static final String EXE="SVBK-Overlay-Windows-x64.exe";
    private static final String PREFIX="native/overlay/";
    private static final String MOD="sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar";
    private static final int MAX_JAR=64*1024*1024, MAX_ENTRY=8_000_000;
    private static final HexFormat HEX=HexFormat.of();
    private static final Map<String,Spec> PINNED=Map.of(
        EXE,new Spec(2505739,"D1CEF516B5DEE718B4BD7F0DE7BB7A03D2EA22DB661436AF03D2C1E3332B98B0"),
        "svbk-assets.bin",new Spec(4228560,"CD4F3C29587C1C5CD60C58502FF6E67DB65B1305507A88317C8CDB82992347EF"),
        "attack_dance.wav",new Spec(2732622,"8CC7552C8E43C1EE40A01C5BEF2407D357BE6B27A6E60F3E4C84CCF12C78E927"));
    private static boolean attempted,result;
    private AgentCompanion(){}

    private record Spec(int size,String sha){}
    private record Existing(long pid,boolean exact,boolean ready){}

    /** Return true only for a verified companion PID with a fresh matching heartbeat. */
    public static synchronized boolean startVerified(String options){
        if(attempted)return result;
        attempted=true;
        Path logRoot=null;
        String stage="profile";
        try{
            if(!System.getProperty("os.name","").startsWith("Windows")||
                !Set.of("amd64","x86_64").contains(System.getProperty("os.arch","").toLowerCase(Locale.ROOT))){
                note(null,"premain companion launch refused: platform unsupported");return false;
            }
            // Diagnose even a refused profile in the existing SVBK log root.
            // Never create a directory/extract files for an unverified profile.
            logRoot=existingLogRoot();
            long gameJvmPid=ProcessHandle.current().pid();
            boolean childMarker="true".equals(System.getProperty("Pig2.hukkatsu"));
            note(logRoot,"premain companion entered; version="+VERSION+" gameJvmPid="+gameJvmPid+
                " childMarker="+childMarker+" (not ready; verification pending)");
            if(!validDigest(options)){
                note(logRoot,"premain companion launch refused: SHA option missing or invalid");return false;
            }
            Path roaming=realBase("APPDATA");
            Path expected=roaming.resolve(".minecraft").resolve("versions").resolve("dcmm");
            Path profile=exactDirectory(expected,false);
            // sun.java.command can include authentication arguments. Never print it,
            // include it in exceptions, or read any option other than the two profile flags.
            String refused=profileRefusal(System.getProperty("sun.java.command"),profile);
            if(refused!=null){
                note(logRoot,"premain companion launch refused: "+refused+"; no profile data modified");return false;
            }
            Path mods=exactDirectory(profile.resolve("mods"),false);
            Path mod=mods.resolve(MOD);
            stage="combined CodeSource verification";
            java.security.CodeSource own=AgentCompanion.class.getProtectionDomain().getCodeSource();
            if(own==null||!codeSourceMatches(own.getLocation(),mod)){
                note(logRoot,"premain companion launch refused: agent CodeSource is not the exact installed combined mod");
                return false;
            }
            stage="installed combined mod verification";
            byte[] jar=readExactFile(mod,MAX_JAR);
            Map<String,byte[]> resources=verifyArchive(jar,options);
            note(logRoot,"combined mod CodeSource and SHA verified; version="+VERSION);
            stage="companion paths";
            Path root=exactDirectory(realBase("LOCALAPPDATA").resolve("SVBK-Overlay"),true);
            logRoot=root;
            Path dir=exactDirectory(root.resolve(VERSION),true);
            Path exe=dir.resolve(EXE);

            // Validate every destination before writing any archive entry. A
            // mismatched pre-existing file is not ours to overwrite.
            for(Map.Entry<String,byte[]> entry:resources.entrySet()){
                Path dest=dir.resolve(entry.getKey());
                if(Files.exists(dest,LinkOption.NOFOLLOW_LINKS)&&!sameBytes(dest,entry.getValue()))
                    throw new IOException("existing companion resource mismatch");
            }
            stage="companion extraction";
            for(Map.Entry<String,byte[]> entry:resources.entrySet())
                createOrVerify(dir.resolve(entry.getKey()),entry.getValue());
            if(!sameBytes(exe,resources.get(EXE)))throw new IOException("executable verification failed");

            stage="existing companion";
            Existing existing=settleExisting(root,exe,findExisting(root,exe),childMarker);
            if(existing!=null){
                boolean handed=handoffInactive(root,exe,existing,gameJvmPid,childMarker);
                result=existing.exact&&existing.ready;
                note(root,"companion duplicate avoided; pid="+existing.pid+
                    " exactVersion="+existing.exact+" matchingHeartbeat="+existing.ready+
                    " gameJvmPid="+gameJvmPid+" childMarker="+childMarker+" inactiveHandoff="+handed+" readinessSampleOnly=true");
                return result;
            }

            stage="verified world-log config";
            Path logs=profile.resolve("logs");
            if(Files.exists(logs,LinkOption.NOFOLLOW_LINKS))exactDirectory(logs,false);
            Path latest=logs.resolve("latest.log");
            if(Files.exists(latest,LinkOption.NOFOLLOW_LINKS)&&
                (!Files.isRegularFile(latest,LinkOption.NOFOLLOW_LINKS)||!latest.toRealPath().equals(latest)))
                throw new IOException("unexpected world-log path");
            createOrVerify(dir.resolve("world-log.txt"),latest.toString().getBytes(StandardCharsets.UTF_8));

            stage="inactive state";
            initializeInactive(root,gameJvmPid,childMarker);
            // Recheck after local extraction/state preparation. No second
            // launch attempt from this premain instance.
            stage="companion duplicate recheck";
            existing=settleExisting(root,exe,findExisting(root,exe),childMarker);
            if(existing!=null){
                result=existing.exact&&existing.ready;
                note(root,"companion became active; duplicate avoided; matchingHeartbeat="+existing.ready+" gameJvmPid="+gameJvmPid+" childMarker="+childMarker+" readinessSampleOnly=true");
                return result;
            }
            stage="verified companion process";
            if(!sameBytes(exe,resources.get(EXE)))throw new IOException("executable changed before launch");
            Process child=new ProcessBuilder(exe.toString()).directory(dir.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            long pid=child.pid();
            // Native companion writes its 4-byte PID heartbeat at 500ms intervals.
            // A successful start alone does not prove readiness.
            long deadline=System.nanoTime()+2_500_000_000L;
            while(child.isAlive()&&System.nanoTime()-deadline<0){
                long heart=heartbeat(root);
                if(heart==pid&&matches(child.toHandle(),exe)){
                    result=true;note(root,"verified companion started; pid="+pid+" matchingHeartbeat=true gameJvmPid="+gameJvmPid+" childMarker="+childMarker+" readinessSampleOnly=true");return true;
                }
                Thread.sleep(50L);
            }
            note(root,"verified companion process requested; pid="+pid+
                " alive="+child.isAlive()+" matchingHeartbeat=false gameJvmPid="+gameJvmPid+" childMarker="+childMarker+"; helper fallback retained");
            return false;
        }catch(VirtualMachineError|ThreadDeath fatal){throw fatal;}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();note(logRoot,"companion "+stage+" interrupted; helper fallback retained");return false;}
        catch(Throwable failure){
            // Do not print exception messages: profile command can contain secrets.
            note(logRoot,"companion "+stage+" failed ("+failure.getClass().getSimpleName()+"); helper fallback retained");
            return false;
        }
    }

    // Combined mode is intentionally stricter than a separately staged agent:
    // the premain class must be loaded from this exact installed mod JAR.
    static boolean codeSourceMatches(java.net.URL location,Path expected){
        if(location==null||expected==null||!"file".equalsIgnoreCase(location.getProtocol()))return false;
        try{
            Path actual=Path.of(location.toURI());
            return actual.isAbsolute()&&actual.normalize().equals(expected)&&
                Files.isRegularFile(actual,LinkOption.NOFOLLOW_LINKS)&&actual.toRealPath().equals(expected);
        }catch(IOException|java.net.URISyntaxException|RuntimeException invalid){return false;}
    }
    static boolean validDigest(String digest){return digest!=null&&digest.matches("(?i)[a-f0-9]{64}");}

    /** Exact flag values; reject ambiguous duplicate flags and relative game dirs. */
    /** Read-only exact local dcmm startup gate for the predecessor transformer. */
    static boolean exactDcmmLaunch(){
        try{
            if(!System.getProperty("os.name","").startsWith("Windows")||
                !Set.of("amd64","x86_64").contains(System.getProperty("os.arch","").toLowerCase(Locale.ROOT)))return false;
            Path profile=exactDirectory(realBase("APPDATA").resolve(".minecraft").resolve("versions").resolve("dcmm"),false);
            return profileArgumentsMatch(System.getProperty("sun.java.command"),profile);
        }catch(IOException|RuntimeException|LinkageError refused){return false;}
    }
    static boolean profileArgumentsMatch(String command,Path profile){
        return profileRefusal(command,profile)==null;
    }

    // Only fixed reason codes; never include the raw command, token or argument values.
    static String profileRefusal(String command,Path profile){
        if(command==null||command.length()>1_000_000||profile==null)return "profile metadata unavailable";
        try{
            String version=option(command,"--version"),dir=option(command,"--gameDir");
            if(version==null)return "version flag missing or ambiguous";
            if(!"dcmm".equals(version))return "version is not dcmm";
            if(dir==null)return "gameDir flag missing or ambiguous";
            Path parsed=Path.of(dir);
            if(!parsed.isAbsolute()||!parsed.normalize().equals(profile))return "gameDir does not match dcmm";
            if(!parsed.toRealPath().equals(profile))return "real gameDir does not match dcmm";
            return null;
        }catch(IOException|RuntimeException bad){return "profile path invalid or unavailable";}
    }

    private static String option(String command,String name){
        Matcher m=Pattern.compile("(?<!\\S)"+Pattern.quote(name)+"(?:\\s+|=)(?:\"([^\"]*)\"|([^\\s\"]+))(?=\\s|$)").matcher(command);
        if(!m.find())return null;
        String value=m.group(1)!=null?m.group(1):m.group(2);
        if(m.find())return null;
        return value;
    }

    private static Path existingLogRoot(){
        try{return exactDirectory(realBase("LOCALAPPDATA").resolve("SVBK-Overlay"),false);}
        catch(IOException|RuntimeException unavailable){return null;}
    }
    private static Path realBase(String name)throws IOException{
        String value=System.getenv(name);
        if(value==null||value.isBlank())throw new IOException("missing Windows app-data root");
        Path path=Path.of(value);
        if(!path.isAbsolute())throw new IOException("relative Windows app-data root");
        return exactDirectory(path.toAbsolutePath().normalize(),false);
    }

    private static Path exactDirectory(Path path,boolean create)throws IOException{
        if(create&&!Files.exists(path,LinkOption.NOFOLLOW_LINKS)){
            try{Files.createDirectory(path);}catch(java.nio.file.FileAlreadyExistsException race){}
        }
        if(!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)||!path.toRealPath().equals(path))
            throw new IOException("unexpected directory");
        return path;
    }

    private static byte[] readExactFile(Path path,int max)throws IOException{
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||!path.toRealPath().equals(path)||Files.size(path)>max)
            throw new IOException("unexpected input file");
        try(InputStream in=Files.newInputStream(path,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){
            byte[] bytes=in.readNBytes(max+1);
            if(bytes.length>max)throw new IOException("oversized input file");
            return bytes;
        }
    }

    private static byte[] digest(byte[] bytes)throws IOException{
        try{return MessageDigest.getInstance("SHA-256").digest(bytes);}
        catch(java.security.NoSuchAlgorithmException e){throw new IOException("SHA-256 unavailable",e);}
    }

    /**
     * Parse only the pinned entries from a byte-identical, verified JAR.
     * The embedded catalogue is cross-checked against independent entry hashes.
     * This method performs no extraction, process start, or file-system writes.
     */
    static Map<String,byte[]> verifyArchive(byte[] jar,String expected)throws IOException{
        if(jar==null||jar.length>MAX_JAR||!validDigest(expected)||
            !MessageDigest.isEqual(digest(jar),HEX.parseHex(expected)))throw new IOException("installed mod SHA mismatch");
        Map<String,byte[]> entries=new LinkedHashMap<>();
        byte[] catalog=null;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(jar))){
            ZipEntry item;int count=0;
            while((item=zip.getNextEntry())!=null){
                if(++count>4096)throw new IOException("oversized archive directory");
                String name=item.getName();
                if((PREFIX+"svbk.hybrion").equals(name)){
                    if(catalog!=null||item.isDirectory())throw new IOException("duplicate catalogue");
                    catalog=zip.readNBytes(4097);
                    if(catalog.length>4096)throw new IOException("oversized catalogue");
                }else if(name.startsWith(PREFIX)){
                    String leaf=name.substring(PREFIX.length());
                    Spec pin=PINNED.get(leaf);
                    if(pin!=null){
                        if(item.isDirectory()||entries.containsKey(leaf))throw new IOException("duplicate resource");
                        byte[] bytes=zip.readNBytes(pin.size+1);
                        if(bytes.length!=pin.size||!MessageDigest.isEqual(digest(bytes),HEX.parseHex(pin.sha)))
                            throw new IOException("pinned entry digest mismatch");
                        entries.put(leaf,bytes);
                    }
                }
                zip.closeEntry();
            }
        }
        if(catalog==null||!entries.keySet().equals(PINNED.keySet()))throw new IOException("incomplete archive resources");
        try(DataInputStream data=new DataInputStream(new ByteArrayInputStream(catalog))){
            if(!Arrays.equals(data.readNBytes(8),"SVBKHYB1".getBytes(StandardCharsets.US_ASCII))||data.readInt()!=3)
                throw new IOException("invalid catalogue");
            Set<String> seen=new java.util.HashSet<>();
            for(int i=0;i<3;i++){
                int size=data.readUnsignedShort();
                if(size<1||size>64)throw new IOException("invalid catalogue name");
                String name=new String(data.readNBytes(size),StandardCharsets.US_ASCII);
                Spec pin=PINNED.get(name);
                long length=data.readLong();byte[] sha=data.readNBytes(32);
                if(pin==null||!seen.add(name)||length!=pin.size||sha.length!=32||
                    !MessageDigest.isEqual(sha,HEX.parseHex(pin.sha)))throw new IOException("catalogue pin mismatch");
            }
            if(data.available()!=0||!seen.equals(PINNED.keySet()))throw new IOException("invalid catalogue tail");
        }
        return entries;
    }

    private static boolean sameBytes(Path target,byte[] exact)throws IOException{
        return Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS)&&Files.size(target)==exact.length&&
            MessageDigest.isEqual(digest(readExactFile(target,Math.max(MAX_ENTRY,exact.length))),digest(exact));
    }

    /** Write only a new exact file. Never replace an unexpected destination. */
    private static void createOrVerify(Path target,byte[] bytes)throws IOException{
        if(Files.exists(target,LinkOption.NOFOLLOW_LINKS)){
            if(!sameBytes(target,bytes))throw new IOException("existing output differs");
            return;
        }
        Path tmp=Files.createTempFile(target.getParent(),".svbk-agent-",".tmp");
        try{
            Files.write(tmp,bytes,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
            if(!sameBytes(tmp,bytes))throw new IOException("temporary extraction mismatch");
            try{Files.move(tmp,target);}catch(java.nio.file.FileAlreadyExistsException race){
                if(!sameBytes(target,bytes))throw new IOException("output appeared with different content");
            }
            if(!sameBytes(target,bytes))throw new IOException("final extraction mismatch");
        }finally{Files.deleteIfExists(tmp);}
    }

    /** Existing protocol, 80 bytes, inactive for this Java PID. */
    static byte[] inactivePacket(long pid,long time){
        if(pid<=0)throw new IllegalArgumentException("invalid PID");
        long sequence=System.nanoTime()|1L;
        ByteBuffer b=ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x4b425653).putInt(2).putLong(sequence).putInt(0).putInt(0);
        b.putLong(pid).putLong(time);
        b.putFloat(0).putFloat(0).putFloat(0).putFloat(0);
        b.putFloat(.5f).putFloat(.5f).putFloat(1f).putFloat(0).putLong(sequence);
        return b.array();
    }

    private static void initializeInactive(Path root,long pid,boolean childMarker)throws IOException{
        Path state=root.resolve("state.bin");
        byte[] fresh=inactivePacket(pid,System.currentTimeMillis());
        if(!Files.exists(state,LinkOption.NOFOLLOW_LINKS)){createOrVerify(state,fresh);return;}
        byte[] old=readExactFile(state,80);
        if(old.length!=80)throw new IOException("unexpected existing state size");
        ByteBuffer read=ByteBuffer.wrap(old).order(ByteOrder.LITTLE_ENDIAN);
        if(read.getInt(0)!=0x4b425653||read.getInt(4)!=2||read.getInt(20)!=0||
           read.getInt(16)<0||read.getInt(16)>31||read.getLong(8)!=read.getLong(72)||read.getLong(8)==0)
            throw new IOException("unexpected existing state protocol");
        long owner=read.getLong(24);
        if(owner<=0)throw new IOException("unexpected state owner");
        if(owner==pid)return;
        if(ProcessHandle.of(owner).map(ProcessHandle::isAlive).orElse(false)){
            // The child may inherit the predecessor's exact inactive packet.
            // A live other/active owner is never overwritten.
            if(!childMarker||!inactiveParentPacket(old,parentPid(),System.currentTimeMillis()))
                throw new IOException("previous state owner still alive");
            replaceState(root,state,old,fresh);
            note(root,"inactive state handed from verified parent JVM "+owner+" to child JVM "+pid+
                " before verified fresh companion launch");
            return;
        }
        // For a relaunch child, never overwrite active or unproven previous
        // owner state even if its PID has already exited. The normal child
        // bridge/constructor will publish anew; renderer has no owner-death rule.
        if(childMarker&&!inactiveParentPacket(old,parentPid(),System.currentTimeMillis())){
            note(root,"child preserved previous renderer state; inactive parent ownership not verified");
            return;
        }
        replaceState(root,state,old,fresh);
    }

    private static long parentPid(){
        try{return ProcessHandle.current().parent().map(ProcessHandle::pid).orElse(0L);}
        catch(RuntimeException|LinkageError unavailable){return 0L;}
    }

    /** Exact inactive protocol packet produced by this helper, recent and parent-owned. */
    static boolean inactiveParentPacket(byte[] old,long parent,long now){
        if(old==null||old.length!=80||parent<=0)return false;
        ByteBuffer b=ByteBuffer.wrap(old).order(ByteOrder.LITTLE_ENDIAN);
        long time=b.getLong(32),age=now-time;
        return b.getInt(0)==0x4b425653&&b.getInt(4)==2&&b.getLong(8)!=0&&b.getLong(8)==b.getLong(72)
            &&b.getInt(16)==0&&b.getInt(20)==0&&b.getLong(24)==parent&&time>0&&age>=-1000&&age<=300_000
            &&b.getInt(40)==0&&b.getInt(44)==0&&b.getInt(48)==0&&b.getInt(52)==0&&b.getInt(68)==0
            &&b.getFloat(56)==.5f&&b.getFloat(60)==.5f&&b.getFloat(64)==1f;
    }

    /** Compare previous bytes again immediately before replacing this managed state file. */
    private static void replaceState(Path root,Path state,byte[] old,byte[] fresh)throws IOException{
        Path tmp=Files.createTempFile(root,".svbk-state-",".tmp");
        try{
            Files.write(tmp,fresh,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
            if(!sameBytes(tmp,fresh)||!Arrays.equals(old,readExactFile(state,80)))
                throw new IOException("state changed during initialization");
            try{Files.move(tmp,state,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,state,StandardCopyOption.REPLACE_EXISTING);}
            if(!sameBytes(state,fresh))throw new IOException("inactive state write mismatch");
        }finally{Files.deleteIfExists(tmp);}
    }

    /** PID in native heartbeat file; a fresh PID alone is not proof of ownership. */
    private static long heartbeat(Path root){
        try{
            Path heart=root.resolve("heartbeat.bin");
            if(!Files.isRegularFile(heart,LinkOption.NOFOLLOW_LINKS)||Files.size(heart)!=4)return 0;
            long age=System.currentTimeMillis()-Files.getLastModifiedTime(heart,LinkOption.NOFOLLOW_LINKS).toMillis();
            if(age< -1000||age>=2500)return 0;
            byte[] raw=readExactFile(heart,4);
            return raw.length==4?Integer.toUnsignedLong(ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getInt()):0;
        }catch(IOException|RuntimeException ignored){return 0;}
    }

    private static Path commandPath(ProcessHandle handle){
        try{
            String value=handle.info().command().orElse(null);
            if(value==null)return null;
            Path p=Path.of(value);
            return p.isAbsolute()?p.normalize():null;
        }catch(RuntimeException ignored){return null;}
    }

    private static boolean matches(ProcessHandle handle,Path exe){
        Path p=commandPath(handle);
        return handle.isAlive()&&exe.equals(p);
    }

    /** Match only the exact SVBK executable under its versioned app directory. */
    private static boolean ownedPath(Path root,Path command){
        if(command==null||command.getFileName()==null||!EXE.equalsIgnoreCase(command.getFileName().toString()))return false;
        Path parent=command.getParent();
        return parent!=null&&(parent.equals(root)||
            (root.equals(parent.getParent())&&parent.getFileName().toString().matches("1\\.\\d+\\.\\d+")));
    }

    /** Child rechecks a previously observed exact companion briefly; never kills it. */
    private static Existing settleExisting(Path root,Path exe,Existing existing,boolean childMarker)throws InterruptedException{
        if(!childMarker||existing==null||!existing.exact)return existing;
        long until=System.nanoTime()+1_200_000_000L;Existing latest=existing;
        do{
            ProcessHandle handle=ProcessHandle.of(existing.pid).orElse(null);
            if(handle==null||!handle.isAlive())return findExisting(root,exe);
            if(!matches(handle,exe))return new Existing(existing.pid,false,false);
            latest=new Existing(existing.pid,true,heartbeat(root)==existing.pid);
            Thread.sleep(50L);
        }while(System.nanoTime()-until<0);
        return latest;
    }

    /**
     * No owner-death shutdown in native renderer; this handoff only updates its
     * anchor to the child. Reuse requires verified live exact helper heartbeat,
     * the stock child marker, and a recent inactive packet owned by actual parent.
     */
    private static boolean handoffInactive(Path root,Path exe,Existing existing,long childPid,boolean childMarker){
        if(!childMarker||!existing.exact||!existing.ready)return false;
        try{
            ProcessHandle handle=ProcessHandle.of(existing.pid).orElse(null);
            if(handle==null||!matches(handle,exe)||heartbeat(root)!=existing.pid)return false;
            Path state=root.resolve("state.bin");
            byte[] old=readExactFile(state,80);
            long parent=parentPid();
            if(!inactiveParentPacket(old,parent,System.currentTimeMillis()))return false;
            replaceState(root,state,old,inactivePacket(childPid,System.currentTimeMillis()));
            note(root,"verified companion inactive parent state handed to child; parentJvmPid="+parent+" gameJvmPid="+childPid);
            return true;
        }catch(IOException|RuntimeException|LinkageError unavailable){
            note(root,"child companion state handoff skipped ("+unavailable.getClass().getSimpleName()+"); existing state retained");
            return false;
        }
    }
    private static Existing findExisting(Path root,Path exe){
        long fresh=heartbeat(root);
        if(fresh>0){
            ProcessHandle handle=ProcessHandle.of(fresh).orElse(null);
            if(handle!=null&&handle.isAlive()){
                Path cmd=commandPath(handle);
                // A live fresh heartbeat with unprovable ownership is not grounds
                // to launch a second overlay. Never terminate any process.
                return new Existing(fresh,exe.equals(cmd),exe.equals(cmd));
            }
        }
        try(var processes=ProcessHandle.allProcesses()){
            return processes.filter(ProcessHandle::isAlive).map(handle->{
                Path command=commandPath(handle);
                if(!ownedPath(root,command))return null;
                boolean exact=exe.equals(command);
                return new Existing(handle.pid(),exact,false);
            }).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
    }

    /** Package-scope fixed status logging for the verified agent lifecycle, no directory creation. */
    static void noteAgentStatus(String status){
        if(status==null||!status.matches("[A-Za-z0-9_.:= ()+\\-]{1,180}"))return;
        try{
            note(existingLogRoot(),"agent lifecycle version="+VERSION+" gameJvmPid="+
                ProcessHandle.current().pid()+" childMarker="+"true".equals(System.getProperty("Pig2.hukkatsu"))+" "+status);
        }catch(RuntimeException|LinkageError ignored){}
    }
    private static void note(Path root,String message){
        String line=Instant.now()+" [SVBK Agent] "+message;
        System.err.println(line);
        if(root==null)return;
        try{
            Path log=root.resolve("bootstrap.log");
            if(Files.exists(log,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(log,LinkOption.NOFOLLOW_LINKS))return;
            Files.writeString(log,line+System.lineSeparator(),StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,StandardOpenOption.APPEND,LinkOption.NOFOLLOW_LINKS);
        }catch(IOException|RuntimeException ignored){}
    }
}
