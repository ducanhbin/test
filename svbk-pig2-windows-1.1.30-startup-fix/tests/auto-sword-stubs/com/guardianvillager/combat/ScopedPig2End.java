package com.guardianvillager.combat;
import kakiku.pig2mod.entity.Pig2;
public final class ScopedPig2End {public static int arms,clears;public static boolean waiting;public static void clearForServer(Object server){clears++;}public static boolean applies(Object e){return e instanceof Pig2;}public static boolean waitingOrBlocked(Object e){return waiting;}public static void arm(Object e){arms++;}}