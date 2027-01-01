package com.guardianvillager.mixin;
import com.guardianvillager.combat.ScopedPig2End;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Verification-only fallback after vanilla client packet handling; late Pig2 body hook sets flag. */
@Mixin(targets="net.minecraft.client.multiplayer.ClientLevel",remap=false)
public abstract class ScopedPig2ClientRemovalMixin {
    @Shadow(remap=false) public abstract Entity m_6815_(int id);
    @Inject(method="m_171642_(ILnet/minecraft/world/entity/Entity$RemovalReason;)V",at=@At("RETURN"),require=0,remap=false)
    private void svbk$verifyMatchingPig2Removal(int id,Entity.RemovalReason reason,CallbackInfo ci){ScopedPig2End.verifyClient(this,id);}
}