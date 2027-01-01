package com.guardianvillager.mixin;

import com.guardianvillager.combat.ScopedPig2End;
import com.guardianvillager.combat.ScopedPig2Callback;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional compatibility for the exact attacked Pig2 instance; never changes the Pig2 JAR. */
@Pseudo
@Mixin(targets="kakiku.pig2mod.entity.Pig2", remap=false, priority=1000)
public abstract class ScopedPig2EndMixin {
    @Shadow(remap=false) private boolean mIsJisatsu;
    @Shadow(remap=false) @Final private static Set<Object> gAliveServerPigs;
    @Shadow(remap=false) private EntityInLevelCallback mLevelCallbackBackup;
    @Shadow(remap=false) public static boolean isOshimai(){throw new AssertionError();}
    @Shadow(remap=false) public abstract void m_142467_(Entity.RemovalReason reason);

    @Inject(method="m_8119_()V",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void svbk$consumeSelectedEnd(CallbackInfo ci){
        if(!ScopedPig2End.claimServer(this))return;
        boolean marked=false;
        try{
            if(isOshimai()||mIsJisatsu||mLevelCallbackBackup==null||mLevelCallbackBackup==EntityInLevelCallback.f_156799_||gAliveServerPigs==null||!ScopedPig2Callback.exactAliveForTarget(gAliveServerPigs,this)){
                ScopedPig2End.abort(this,"shutdown/ending/callback/membership preflight");return;
            }
            mIsJisatsu=true;marked=true;
            if(!ScopedPig2Callback.removeExact(gAliveServerPigs,this)){mIsJisatsu=false;ScopedPig2End.abort(this,"exact membership remove refused");return;}
        }catch(VirtualMachineError fatal){throw fatal;}catch(Throwable failure){
            if(marked){
                try{if(gAliveServerPigs!=null&&!ScopedPig2Callback.containsExact(gAliveServerPigs,this))ScopedPig2Callback.restoreExact(gAliveServerPigs,this);}
                catch(VirtualMachineError fatal){throw fatal;}catch(Throwable failedRollback){ScopedPig2End.discardFailure(this,failedRollback);}
                mIsJisatsu=false;
            }
            ScopedPig2End.discardFailure(this,failure);ScopedPig2End.abort(this,"membership preflight exception");return;
        }
        ScopedPig2End.ready(this);
        // Existing vanilla-linked method; called here in Pig2's own vanilla entity tick, not the SVBK attack stack.
        try{m_142467_(Entity.RemovalReason.DISCARDED);}catch(VirtualMachineError fatal){throw fatal;}catch(Throwable failure){ScopedPig2End.discardFailure(this,failure);}
        finally{
            if(ScopedPig2End.completeServer(this)){
                try{ScopedPig2Callback.restoreExact(gAliveServerPigs,this);}catch(VirtualMachineError fatal){throw fatal;}catch(Throwable failure){ScopedPig2End.discardFailure(this,failure);}
                mIsJisatsu=false;
            }
        }
        if(mIsJisatsu)ci.cancel();
    }
    @Inject(method="m_142467_(Lnet/minecraft/world/entity/Entity$RemovalReason;)V",at=@At("HEAD"),require=0,remap=false)
    private void svbk$matchingClientEnd(Entity.RemovalReason reason,CallbackInfo ci){
        if(!isOshimai()&&ScopedPig2End.claimClient(this,reason))mIsJisatsu=true;
    }
}