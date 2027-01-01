package com.guardianvillager.mixin;

import com.guardianvillager.combat.QaSwordGate;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional Forge-patched admission path (47.4.28). The normal Forge event remains the primary gate. */
@Mixin(value=PersistentEntitySectionManager.class, remap=false)
public abstract class QaSwordSpawnMixin {
    @Inject(method="addEntityWithoutEvent(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z",
            at=@At("HEAD"), cancellable=true, require=0, remap=false)
    private void svbk$qaSwordAdmission(EntityAccess candidate, boolean loadedFromDisk, CallbackInfoReturnable<Boolean> cir) {
        if (QaSwordGate.shouldBlock(candidate, loadedFromDisk)) cir.setReturnValue(false);
    }
}
