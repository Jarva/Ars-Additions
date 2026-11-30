package com.github.jarva.arsadditions.mixin;

import com.github.jarva.arsadditions.common.entity.MagicCarpetEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public class MagicCarpetDismountMixin {
    @Unique private static final int ARS_ADDITIONS_DOUBLE_TAP_TICKS = 7;
    @Unique private boolean ars_additions$wasSneaking;
    @Unique private long ars_additions$lastTapTick = -1;

    @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
    private void ars_additions$doubleTapDismount(CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (!(player.getVehicle() instanceof MagicCarpetEntity carpet) || carpet.onGround()) {
            this.ars_additions$resetDismountInput();
            return;
        }
        if (!player.isShiftKeyDown()) {
            this.ars_additions$wasSneaking = false;
            return;
        }
        if (this.ars_additions$wasSneaking) {
            cir.setReturnValue(false);
            return;
        }

        this.ars_additions$wasSneaking = true;
        long tick = player.level().getGameTime();
        if (this.ars_additions$lastTapTick >= 0 && tick - this.ars_additions$lastTapTick <= ARS_ADDITIONS_DOUBLE_TAP_TICKS) {
            this.ars_additions$resetDismountInput();
            cir.setReturnValue(true);
            return;
        }

        this.ars_additions$lastTapTick = tick;
        if (!player.level().isClientSide()) {
            player.displayClientMessage(
                    Component.translatable("chat.ars_additions.magic_carpet.dismount_confirm", Component.keybind("key.sneak")),
                    true
            );
        }
        cir.setReturnValue(false);
    }

    @Inject(method = "rideTick", at = @At("TAIL"))
    private void ars_additions$stopSprintingOnCarpet(CallbackInfo ci) {
        Player player = (Player) (Object) this;
        if (player.getVehicle() instanceof MagicCarpetEntity && player.isSprinting()) {
            player.setSprinting(false);
        }
    }

    @Inject(method = "removeVehicle", at = @At("TAIL"))
    private void ars_additions$clearDismountOnLeave(CallbackInfo ci) {
        this.ars_additions$resetDismountInput();
    }

    @Unique
    private void ars_additions$resetDismountInput() {
        this.ars_additions$wasSneaking = false;
        this.ars_additions$lastTapTick = -1;
    }
}
