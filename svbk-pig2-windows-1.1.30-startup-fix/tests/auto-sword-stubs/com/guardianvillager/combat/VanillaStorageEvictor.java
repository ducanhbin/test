package com.guardianvillager.combat;
import java.util.UUID;
public final class VanillaStorageEvictor {public static int calls;public static boolean evict(Object e,Object cb,Object l,int id,UUID u){calls++;throw new AssertionError("unexpected raw fixture invocation");}}