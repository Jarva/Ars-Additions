package com.github.jarva.arsadditions.mixin.ritual;

import com.github.jarva.arsadditions.common.ritual.RitualChunkLoading;
import com.hollingsworth.arsnouveau.api.ritual.AbstractRitual;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = RitualBrazierTile.class, remap = false)
public abstract class RitualBrazierTileMixin {
    @Shadow public AbstractRitual ritual;

    @Inject(method = "tick", at = @At("HEAD"))
    private void arsAdditions$trackStartedRitual(CallbackInfo ci) {
        if (ritual instanceof RitualChunkLoading chunkLoading) {
            chunkLoading.trackStarted((RitualBrazierTile) (Object) this);
        }
    }

    @ModifyExpressionValue(method = {"tick", "takeSource"}, at = @At(value = "INVOKE", target = "Lcom/hollingsworth/arsnouveau/api/util/SourceUtil;takeSourceMultipleWithParticles(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Level;II)Ljava/util/List;"))
    private List<?> arsAdditions$onSourceAttempt(List<?> result) {
        if (result == null && ritual instanceof RitualChunkLoading) {
            RitualChunkLoading.releaseTickets((RitualBrazierTile) (Object) this);
        }
        return result;
    }

    @Inject(method = "getTooltip", at = @At("RETURN"))
    private void arsAdditions$warnAboutRemoteRelay(List<Component> tooltips, CallbackInfo ci) {
        if (ritual instanceof RitualChunkLoading chunkLoading) {
            chunkLoading.addRelayWarning((RitualBrazierTile) (Object) this, tooltips);
        }
    }

    @Inject(method = "setRitual", at = @At("HEAD"))
    private void arsAdditions$beforeReplacingRitual(ResourceLocation selectedRitual, CallbackInfo ci) {
        if (ritual instanceof RitualChunkLoading) {
            RitualChunkLoading.unregister((RitualBrazierTile) (Object) this);
        }
    }
}
