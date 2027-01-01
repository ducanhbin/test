import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;

/** Deterministic combined mod/agent packer. Relocate ASM; preserve original mod entries and role metadata. */
public final class PackAgent {
    private static final String OLD="org/objectweb/asm", NEW="svbk/agent/shaded/asm";
    private static String relocate(String value){return value.replace(OLD,NEW).replace("org.objectweb.asm","svbk.agent.shaded.asm");}
    private static byte[] classBytes(byte[] source)throws IOException{
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(source));ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes)){
            int magic=in.readInt();if(magic!=0xCAFEBABE)throw new IOException("Invalid class magic");out.writeInt(magic);out.writeShort(in.readUnsignedShort());out.writeShort(in.readUnsignedShort());
            int count=in.readUnsignedShort();out.writeShort(count);
            for(int k=1;k<count;k++){
                int tag=in.readUnsignedByte();out.writeByte(tag);
                switch(tag){
                    case 1 -> out.writeUTF(relocate(in.readUTF()));
                    case 3,4,9,10,11,12,17,18 -> out.writeInt(in.readInt());
                    case 5,6 -> {out.writeLong(in.readLong());k++;}
                    case 7,8,16,19,20 -> out.writeShort(in.readUnsignedShort());
                    case 15 -> {out.writeByte(in.readUnsignedByte());out.writeShort(in.readUnsignedShort());}
                    default -> throw new IOException("Unknown constant pool tag "+tag);
                }
            }
            in.transferTo(out);out.flush();return bytes.toByteArray();
        }
    }
    private static void add(Map<String,byte[]> entries,String path,byte[] data)throws IOException{
        if(entries.putIfAbsent(path,data)!=null)throw new IOException("Duplicate entry "+path);
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=7)throw new IllegalArgumentException("PackAgent classes output asm asm-tree asm-analysis license mod-base.jar");
        Path classes=Path.of(args[0]),output=Path.of(args[1]);Map<String,byte[]> all=new TreeMap<>();
        try(var walk=Files.walk(classes)){
            for(Path path:walk.filter(Files::isRegularFile).toList()){
                String name=classes.relativize(path).toString().replace('\\','/');if(!name.startsWith("svbk/agent/")||!name.endsWith(".class"))throw new IOException("Unexpected agent build class "+name);
                add(all,name,classBytes(Files.readAllBytes(path)));
            }
        }
        for(int k=2;k<5;k++){
            Path jarPath=Path.of(args[k]);int licenses=0;
            try(JarFile jar=new JarFile(jarPath.toFile())){
                for(JarEntry entry:jar.stream().filter(e->!e.isDirectory()).toList()){
                    String name=entry.getName();try(InputStream src=jar.getInputStream(entry)){
                        if(name.startsWith(OLD+"/")&&name.endsWith(".class"))add(all,relocate(name),classBytes(src.readAllBytes()));
                        else if(name.toUpperCase(Locale.ROOT).contains("LICENSE")||name.toUpperCase(Locale.ROOT).contains("NOTICE")){
                            add(all,"META-INF/licenses/"+jarPath.getFileName()+"-"+name.substring(name.lastIndexOf('/')+1),src.readAllBytes());licenses++;
                        }
                    }
                }
            }
            // Official ASM BSD license provided separately for Maven jars lacking embedded license files.
        }
        add(all,"META-INF/licenses/ASM-LICENSE.txt",Files.readAllBytes(Path.of(args[5])));
        if(!all.containsKey("svbk/agent/SvbkLateAgent.class")||!all.containsKey("svbk/agent/Pig2BodyPatcher.class")||!all.containsKey("svbk/agent/AgentCompanion.class")||!all.containsKey("svbk/agent/Pig2RelaunchPropagation.class")||!all.containsKey("svbk/agent/Pig2RelaunchBodyPatcher.class")||!all.containsKey("svbk/agent/Pig2InitialLoad.class")||!all.containsKey("svbk/agent/Pig2StockReturnBodyPatcher.class"))throw new IOException("Missing agent modules");
        final int agentEntries=all.size();
        Manifest manifest;
        try(JarFile base=new JarFile(Path.of(args[6]).toFile())){
            Manifest original=base.getManifest();if(original==null)throw new IOException("Base mod lacks manifest");
            manifest=new Manifest(original);
            Attributes a=manifest.getMainAttributes();
            if(!"com.guardianvillager.bootstrap.StandaloneBootstrap".equals(a.getValue("Main-Class"))||
                !"1.1.30-pig2-qa-windows".equals(a.getValue("Implementation-Version"))||
                a.getValue("Premain-Class")!=null||a.getValue("Agent-Class")!=null||a.getValue("Launcher-Agent-Class")!=null||
                a.getValue("Can-Redefine-Classes")!=null||a.getValue("Can-Retransform-Classes")!=null||
                a.getValue("Boot-Class-Path")!=null)throw new IOException("Unexpected base manifest roles");
            for(JarEntry entry:base.stream().toList()){
                String name=entry.getName();if(name.equals("META-INF/MANIFEST.MF"))continue;
                if(name.startsWith("svbk/agent/")||name.equals("module-info.class")||name.startsWith("META-INF/versions/")||
                   name.matches("(?i)META-INF/[^/]+[.](SF|RSA|DSA|EC)"))throw new IOException("Unexpected base entry "+name);
                try(InputStream input=base.getInputStream(entry)){add(all,name,input.readAllBytes());}
            }
        }
        if(!all.containsKey("META-INF/mods.toml")||!all.containsKey("com/guardianvillager/GuardianVillagerMod.class"))
            throw new IOException("Combined mod role missing");
        Attributes a=manifest.getMainAttributes();a.putValue("Premain-Class","svbk.agent.SvbkLateAgent");
        a.putValue("Can-Retransform-Classes","true");a.putValue("Can-Redefine-Classes","false");
        Files.createDirectories(output.getParent());try(JarOutputStream jar=new JarOutputStream(Files.newOutputStream(output))){
            JarEntry manifestEntry=new JarEntry("META-INF/MANIFEST.MF");manifestEntry.setTime(0);jar.putNextEntry(manifestEntry);manifest.write(jar);jar.closeEntry();
            for(var entry:all.entrySet()){JarEntry e=new JarEntry(entry.getKey());e.setTime(0);jar.putNextEntry(e);jar.write(entry.getValue());jar.closeEntry();}
        }
        System.out.println("PASS combined packaging: preserved base mod plus "+agentEntries+" isolated agent class/license entries; "+(all.size()+1)+" total entries; one JAR with Main-Class and premain-only instrumentation");
        System.out.println(output);
    }
}