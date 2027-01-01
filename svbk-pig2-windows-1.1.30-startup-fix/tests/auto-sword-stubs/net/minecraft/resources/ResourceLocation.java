package net.minecraft.resources;
public final class ResourceLocation {
  private final String value;
  public ResourceLocation(String value){ if(value==null||!value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IllegalArgumentException("bad id");this.value=value;}
  public static ResourceLocation m_135820_(String v){try{return new ResourceLocation(v);}catch(RuntimeException e){return null;}}
  public static ResourceLocation tryParse(String v){return m_135820_(v);}
  public String m_135827_(){return value.substring(0,value.indexOf(':'));}
  @Override public String toString(){return value;}
  @Override public boolean equals(Object o){return o instanceof ResourceLocation r&&value.equals(r.value);}
  @Override public int hashCode(){return value.hashCode();}
}