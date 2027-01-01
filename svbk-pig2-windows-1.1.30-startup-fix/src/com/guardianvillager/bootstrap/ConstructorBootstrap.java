package com.guardianvillager.bootstrap;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.Shell32;
import com.sun.jna.platform.win32.ShellAPI;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Forge-constructor companion entry point; all work stays in the constructor. */
public final class ConstructorBootstrap {
    public ConstructorBootstrap(Path gameDirectory) {
        if(!"Windows_NT".equalsIgnoreCase(System.getenv("OS")) ||
           !Set.of("amd64","x86_64").contains(System.getProperty("os.arch","").toLowerCase(Locale.ROOT))) return;
        Path root=null;
        try {
            String testRoot=System.getProperty("svbk.overlay.testRoot");
            String base=testRoot!=null?testRoot:System.getenv("LOCALAPPDATA");
            if(base==null||base.isBlank())base=System.getProperty("user.home")+"/.local/share";
            root=Path.of(base,"SVBK-Overlay");
            Path dir=root.resolve("1.1.30");
            Files.createDirectories(dir);
            log(root,"constructor entered; game="+gameDirectory.toAbsolutePath().normalize()+
                "; javaPid="+ProcessHandle.current().pid()+
                "; headless="+java.awt.GraphicsEnvironment.isHeadless());
            byte[] catalog;
            try(InputStream in=ConstructorBootstrap.class.getResourceAsStream("/native/overlay/svbk.hybrion")) {
                if(in==null)throw new IllegalStateException("Missing .hybrion catalog");
                catalog=in.readNBytes(4097);
            }
            if(catalog.length>4096)throw new IllegalStateException("Oversized .hybrion catalog");
            Set<String> allowed=Set.of("SVBK-Overlay-Windows-x64.exe","svbk-assets.bin","attack_dance.wav");
            Set<String> seen=new HashSet<>();
            try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(catalog))) {
                byte[] header=d.readNBytes(8);
                if(!Arrays.equals(header,"SVBKHYB1".getBytes(StandardCharsets.US_ASCII))||d.readInt()!=3)
                    throw new IllegalStateException("Invalid .hybrion header");
                for(int i=0;i<3;i++){
                    int nameSize=d.readUnsignedShort();
                    if(nameSize<1||nameSize>64)throw new IllegalStateException("Invalid resource name size");
                    byte[] nameBytes=d.readNBytes(nameSize);
                    String name=new String(nameBytes,StandardCharsets.US_ASCII);
                    if(!allowed.contains(name)||!seen.add(name))throw new IllegalStateException("Invalid resource name");
                    long size=d.readLong();byte[] digest=d.readNBytes(32);
                    if(size<1||size>8_000_000||digest.length!=32)throw new IllegalStateException("Invalid resource size");
                    byte[] raw;
                    try(InputStream in=ConstructorBootstrap.class.getResourceAsStream("/native/overlay/"+name)) {
                        if(in==null)throw new IllegalStateException("Missing resource: "+name);
                        raw=in.readNBytes(8_000_001);
                    }
                    if(raw.length!=size||!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(raw),digest))
                        throw new IllegalStateException("Resource digest mismatch: "+name);
                    Path dest=dir.resolve(name);
                    if(Files.isRegularFile(dest)&&Files.size(dest)==size&&
                       MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dest)),digest))continue;
                    Files.write(dest,raw,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
                }
                if(d.available()!=0||!seen.equals(allowed))throw new IllegalStateException("Incomplete .hybrion catalog");
            }
            Path log=gameDirectory.toAbsolutePath().normalize().resolve("logs/latest.log");
            Files.writeString(dir.resolve("world-log.txt"),log.toString(),StandardCharsets.UTF_8);
            ByteBuffer b=ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN);
            long seq=System.nanoTime()|1L;
            b.putInt(0x4b425653).putInt(2).putLong(seq).putInt(0).putInt(0);
            b.putLong(ProcessHandle.current().pid()).putLong(System.currentTimeMillis());
            b.putFloat(0f).putFloat(0f).putFloat(0f).putFloat(0f);
            b.putFloat(.5f).putFloat(.5f).putFloat(1f).putFloat(0f).putLong(seq);
            Files.write(root.resolve("state.bin"),b.array(),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
            if(testRoot!=null) {
                log(root,"smoke extraction complete; process launch skipped in isolated test");
                return;
            }
            Path exe=dir.resolve("SVBK-Overlay-Windows-x64.exe");
            try {
                Process process=new ProcessBuilder(exe.toString()).directory(dir.toFile()).start();
                log(root,"started Windows companion with ProcessBuilder; pid="+process.pid());
                return;
            } catch(Exception|LinkageError startError) {
                log(root,"ProcessBuilder startup failed: "+startError);
            }
            // Standard Windows process creation for this verified, local companion only.
            try {
                WinBase.STARTUPINFO si=new WinBase.STARTUPINFO();
                si.cb=new WinDef.DWORD(si.size());
                WinBase.PROCESS_INFORMATION pi=new WinBase.PROCESS_INFORMATION();
                boolean ok=Kernel32.INSTANCE.CreateProcessW(exe.toString(),null,null,null,false,
                    new WinDef.DWORD(0),null,dir.toString(),si,pi);
                if(ok) {
                    try {
                        long pid=pi.dwProcessId==null?0:pi.dwProcessId.longValue();
                        if(pid>0){log(root,"started Windows companion with CreateProcessW; pid="+pid);return;}
                        log(root,"CreateProcessW returned no process ID");
                    } finally {
                        if(pi.hThread!=null)Kernel32.INSTANCE.CloseHandle(pi.hThread);
                        if(pi.hProcess!=null)Kernel32.INSTANCE.CloseHandle(pi.hProcess);
                    }
                } else {
                    int error=Kernel32.INSTANCE.GetLastError();
                    log(root,"CreateProcessW startup failed; Win32="+error);
                    if(error==5)return; // Respect OS access denial.
                }
            } catch(Exception|LinkageError startError) {
                log(root,"CreateProcessW startup failed: "+startError);
            }
            ShellAPI.SHELLEXECUTEINFO launch=new ShellAPI.SHELLEXECUTEINFO();
            launch.cbSize=launch.size();
            launch.fMask=Shell32.SEE_MASK_NOCLOSEPROCESS|Shell32.SEE_MASK_FLAG_NO_UI;
            launch.lpVerb="open";
            launch.lpFile=exe.toString();
            launch.lpDirectory=dir.toString();
            launch.nShow=1;
            if(!Shell32.INSTANCE.ShellExecuteEx(launch))
                throw new IllegalStateException("ShellExecuteEx failed; Win32="+Kernel32.INSTANCE.GetLastError());
            long pid=0;
            if(launch.hProcess!=null) {
                try {pid=Integer.toUnsignedLong(Kernel32.INSTANCE.GetProcessId(launch.hProcess));}
                finally {Kernel32.INSTANCE.CloseHandle(launch.hProcess);}
            }
            log(root,"started Windows companion; exe="+exe+"; pid="+pid);
        }catch(Exception|LinkageError e){
            if(root!=null)log(root,"constructor startup failed: "+e);
            else System.err.println("[SVBK Overlay] constructor startup failed: "+e);
        }
    }

    private static void log(Path root,String message) {
        String line=Instant.now()+" "+message;
        System.out.println("[SVBK Overlay] "+line);
        try {
            Files.writeString(root.resolve("bootstrap.log"),line+System.lineSeparator(),
                StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }catch(Exception e){System.err.println("[SVBK Overlay] diagnostic write failed: "+e);}
    }
}
