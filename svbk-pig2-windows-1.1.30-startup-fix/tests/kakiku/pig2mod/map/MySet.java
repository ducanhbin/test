package kakiku.pig2mod.map;

import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Set;

/** Test double for the observed Pig2 2.8.3 private mySet field and guarded remove. */
public final class MySet<E> extends AbstractSet<E> {
    private final Set<E> mySet;
    public MySet(Set<E> backing) {mySet=backing;}
    @Override public boolean contains(Object key) {return mySet.contains(key);}
    @Override public Iterator<E> iterator() {return mySet.iterator();}
    @Override public int size() {return mySet.size();}
    @Override public boolean remove(Object key) {throw new AssertionError("Guarded MySet.remove was called");}
}