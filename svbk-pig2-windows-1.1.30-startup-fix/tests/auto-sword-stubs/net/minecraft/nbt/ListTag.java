package net.minecraft.nbt;
import java.util.ArrayList;
public final class ListTag extends ArrayList<Tag> implements Tag {
 public String m_128778_(int i){return get(i) instanceof StringTag t?t.val:"";}
 public String getString(int i){return m_128778_(i);}
}