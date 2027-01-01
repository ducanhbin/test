package com.guardianvillager.hybrion;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Internal .hybrion resource catalog and strict extractor. No external mod dependency. */
public final class HybrionBundle {
    private static final String PREFIX="/native/overlay/";
    private static final Set<String> NAMES=Set.of("SVBK-Overlay-Windows-x64.exe","svbk-assets.bin","attack_dance.wav");
    private HybrionBundle() {}
    public static Path unpack(Path dir) throws IOException {
        byte[] catalog=read("svbk.hybrion",4096);
        Files.createDirectories(dir);
        try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(catalog))) {
            byte[] header=new byte[8];d.readFully(header);
            if(!Arrays.equals(header,"SVBKHYB1".getBytes(StandardCharsets.US_ASCII))||d.readInt()!=3)
                throw new IOException("Invalid .hybrion header");
            Set<String> seen=new HashSet<>();
            for(int i=0;i<3;i++){
                int length=d.readUnsignedShort();if(length<1||length>64)throw new IOException("Invalid .hybrion name length");
                byte[] nameBytes=new byte[length];d.readFully(nameBytes);
                String name=new String(nameBytes,StandardCharsets.US_ASCII);
                if(!NAMES.contains(name)||!seen.add(name))throw new IOException("Unknown or duplicate .hybrion entry: "+name);
                long size=d.readLong();if(size<1||size>8_000_000L)throw new IOException("Invalid .hybrion size");
                byte[] expected=new byte[32];d.readFully(expected);
                byte[] content=read(name,8_000_000);
                if(content.length!=size||!Arrays.equals(expected,sha256(content)))throw new IOException("Embedded resource mismatch: "+name);
                Path target=dir.resolve(name);
                if(Files.isRegularFile(target)&&Files.size(target)==size&&Arrays.equals(expected,sha256(Files.readAllBytes(target))))continue;
                Path tmp=dir.resolve(name+".tmp");Files.write(tmp,content);
                try{Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException e){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
            }
            if(d.available()!=0||!seen.equals(NAMES))throw new IOException("Incomplete .hybrion catalog");
        }
        return dir.resolve("SVBK-Overlay-Windows-x64.exe");
    }
    private static byte[] read(String name,int max) throws IOException {
        try(InputStream in=HybrionBundle.class.getResourceAsStream(PREFIX+name)) {
            if(in==null)throw new IOException("Missing JAR resource "+PREFIX+name);
            byte[] bytes=in.readNBytes(max+1);
            if(bytes.length>max)throw new IOException("Oversized JAR resource "+name);
            return bytes;
        }
    }
    private static byte[] sha256(byte[] bytes) throws IOException {
        try{return MessageDigest.getInstance("SHA-256").digest(bytes);}
        catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 unavailable",e);}
    }
}
