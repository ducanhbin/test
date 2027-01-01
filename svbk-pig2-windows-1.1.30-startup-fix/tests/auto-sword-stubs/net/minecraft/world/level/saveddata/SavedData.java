package net.minecraft.world.level.saveddata;
import net.minecraft.nbt.CompoundTag;
public abstract class SavedData {
 public int dirtyCount;public boolean dirty;
 public void m_77762_(){dirty=true;dirtyCount++;}
 public void setDirty(){m_77762_();}
 public abstract CompoundTag m_7176_(CompoundTag tag);
}