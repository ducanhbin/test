package com.guardianvillager.combat;
/** Synthetic-only helper; never bundled. */
public final class LatePig2Hook {
 public static boolean suppress;
 public static Throwable failure;
 public static Object observed;
 public static boolean suppressRecovery(Object target)throws Throwable{observed=target;if(failure!=null)throw failure;return suppress;}
}
