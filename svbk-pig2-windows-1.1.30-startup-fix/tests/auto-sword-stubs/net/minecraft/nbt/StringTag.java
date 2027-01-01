package net.minecraft.nbt;
public final class StringTag implements Tag {
 public final String val;private StringTag(String v){val=v;}
 public static StringTag m_129297_(String v){return new StringTag(v);}
 public static StringTag valueOf(String v){return m_129297_(v);}
 public String m_7916_(){return val;}
}