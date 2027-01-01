import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
/** Offline NBT rename for a copied Minecraft save. Only Data.LevelName string payload changes. */
public final class LateAgentQaNbtRename {
 record Span(int start,int end,String value){}
 static final class Parser {
  final byte[] a;int p;Span found;
  Parser(byte[] a){this.a=a;}
  void check(boolean ok,String why)throws IOException{if(!ok)throw new IOException(why+" at "+p);}
  void skip(long n)throws IOException{check(n>=0&&n<=a.length-p,"truncated tag");p+=(int)n;}
  int u8()throws IOException{check(p<a.length,"truncated byte");return a[p++]&255;}
  int u16()throws IOException{return u8()*256+u8();}
  int i32()throws IOException{return (u8()<<24)|(u8()<<16)|(u8()<<8)|u8();}
  String string()throws IOException{int n=u16();int start=p;skip(n);return new String(a,start,n,StandardCharsets.UTF_8);}
  void payload(int type,List<String> path,int depth)throws IOException{
   check(depth<=64,"NBT depth limit");
   switch(type){
    case 1->skip(1);case 2->skip(2);case 3,5->skip(4);case 4,6->skip(8);
    case 7,11,12->{int n=i32();check(n>=0,"negative array");skip((long)n*(type==7?1:type==11?4:8));}
    case 8->{int start=p;String v=string();if(path.equals(List.of("Data","LevelName"))){check(found==null,"duplicate Data.LevelName");found=new Span(start,p,v);}}
    case 9->{int t=u8(),n=i32();check(n>=0&&n<=a.length&&((t==0&&n==0)||(t>=1&&t<=12)),"invalid list");var child=new ArrayList<>(path);child.add("[]");for(int i=0;i<n;i++)payload(t,child,depth+1);}
    case 10->{while(true){int t=u8();if(t==0)break;String name=string();var child=new ArrayList<>(path);child.add(name);payload(t,child,depth+1);}}
    default->throw new IOException("unsupported NBT tag "+type+" at "+p);
   }
  }
  Span parse()throws IOException{check(u8()==10,"root must be compound");string();payload(10,List.of(),0);check(p==a.length,"trailing root bytes");check(found!=null,"missing exact Data.LevelName");return found;}
 }
 static byte[] inflate(Path p)throws IOException{try(InputStream in=new GZIPInputStream(Files.newInputStream(p))){byte[] b=in.readNBytes(64*1024*1024);if(in.read()!=-1)throw new IOException("NBT size limit");return b;}}
 static byte[] rename(byte[] raw,Span s,String name)throws IOException{byte[] str=name.getBytes(StandardCharsets.UTF_8);if(str.length>65535)throw new IOException("new LevelName length");ByteArrayOutputStream out=new ByteArrayOutputStream(raw.length+str.length);out.write(raw,0,s.start());out.write(str.length>>>8);out.write(str.length&255);out.write(str);out.write(raw,s.end(),raw.length-s.end());return out.toByteArray();}
 public static void main(String[] args)throws Exception{
   if(args.length!=2)throw new IllegalArgumentException("usage: path new-name");
   Path p=Path.of(args[0]).toAbsolutePath().normalize();
   if(!p.getFileName().toString().equals("level.dat")||!p.getParent().getFileName().toString().equals("SVBK QA 1.1.24"))throw new IOException("not exact copied QA level.dat");
   String name=args[1];if(!name.equals("SVBK QA 1.1.24 - TEST COPY"))throw new IOException("unexpected name");
   byte[] raw=inflate(p);Span before=new Parser(raw).parse();
   byte[] changed=rename(raw,before,name);Span after=new Parser(changed).parse();
   if(!after.value().equals(name)||!Arrays.equals(Arrays.copyOfRange(raw,0,before.start()),Arrays.copyOfRange(changed,0,after.start()))||!Arrays.equals(Arrays.copyOfRange(raw,before.end(),raw.length),Arrays.copyOfRange(changed,after.end(),changed.length)))throw new IOException("NBT rename verification failed");
   Path temp=Files.createTempFile(p.getParent(),"qa-level-name-",".tmp");
   try(GZIPOutputStream out=new GZIPOutputStream(Files.newOutputStream(temp))){out.write(changed);}
   if(!Arrays.equals(changed,inflate(temp)))throw new IOException("compressed rename roundtrip failed");
   Files.move(temp,p,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
   Span verified=new Parser(inflate(p)).parse();if(!verified.value().equals(name))throw new IOException("final exact level name mismatch");
   System.out.println("Data.LevelName: "+before.value()+" -> "+verified.value()+"; all remaining decompressed NBT byte ranges identical");
 }
}