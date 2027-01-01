package net.minecraft.world.entity;
import java.util.UUID;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.damagesource.*;
public class LivingEntity extends Entity {
 public int hurtCalls,killCalls,healthCalls,dieCalls;public boolean dead,dieOnHurt,removeOnHurt,dieOnHealth,dieOnKill;
 public Runnable afterHurt;public boolean fallbackRemove;
 public LivingEntity(ServerLevel l,int i,UUID u,String k){super(l,i,u,k);}
 @Override public boolean m_6084_(){return super.m_6084_()&&!dead;}
 public DamageSources m_269291_(){return new DamageSources();}
 public boolean m_6469_(DamageSource source,float value){mutations++;hurtCalls++;if(afterHurt!=null)afterHurt.run();if(removeOnHurt)level.remove(this);if(dieOnHurt)dead=true;return false;}
 public void m_6074_(){mutations++;killCalls++;if(dieOnKill)dead=true;}
 public void m_21153_(float health){mutations++;healthCalls++;if(dieOnHealth&&health==0)dead=true;}
 public void m_6667_(DamageSource source){mutations++;dieCalls++;}
}