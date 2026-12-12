package com.github.jarva.arsadditions.mixin.wixie;

import com.github.jarva.arsadditions.common.recipe.wixie.WixieBatch;
import com.github.jarva.arsadditions.common.util.IWixieStack;
import com.hollingsworth.arsnouveau.common.block.tile.WixieCauldronTile;
import com.hollingsworth.arsnouveau.common.entity.EntityWixie;
import com.hollingsworth.arsnouveau.common.entity.goal.wixie.FindNextItemGoal;
import com.hollingsworth.arsnouveau.common.network.Networking;
import com.hollingsworth.arsnouveau.common.network.PacketAnimEntity;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(FindNextItemGoal.class)
public abstract class FindNextItemGoalMixin {
    @Shadow EntityWixie wixie;
    @Shadow BlockPos movePos;
    @Shadow boolean found;

    @Shadow public abstract void spawnFlyingItem(ServerLevel level, BlockPos worldPosition, BlockPos from, ItemStack stack, int delay);

    @Inject(method = "start", at = @At("TAIL"))
    private void findAlternateBatchInput(CallbackInfo ci) {
        if (movePos != null || wixie.cauldronPos == null || !(wixie.level() instanceof ServerLevel level)
                || !(level.getBlockEntity(wixie.cauldronPos) instanceof WixieCauldronTile tile)
                || !(tile instanceof IWixieStack stack) || stack.ars_additions$getBatchIngredients().isEmpty()) return;

        movePos = WixieBatch.findFirstInput(level, tile, stack.ars_additions$getBatchIngredients());
        found = movePos == null;
        if (found) {
            stack.ars_additions$finishBatchFetch(0, List.of());
        } else {
            ((FindNextItemGoal) (Object) this).startDistance = wixie.position().distanceTo(Vec3.atCenterOf(movePos));
        }
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lcom/hollingsworth/arsnouveau/common/block/tile/WixieCauldronTile;getInventories()Ljava/util/List;"), cancellable = true)
    private void collectBatch(CallbackInfo ci, @Local WixieCauldronTile tile) {
        if (!(tile instanceof IWixieStack stack) || stack.ars_additions$getBatchIngredients().isEmpty()
                || !(tile.getLevel() instanceof ServerLevel level)) return;
        found = true;
        ci.cancel();
        if (tile.isOff || !tile.hasSource) return;

        var result = WixieBatch.fetch(level, tile, stack.ars_additions$getBatchIngredients(), stack.ars_additions$getBatchLimit());
        stack.ars_additions$finishBatchFetch(result.crafts(), result.remainders());
        if (result.crafts() > 0) {
            int delay = 1;
            for (var visual : result.visuals()) {
                spawnFlyingItem(level, tile.getBlockPos(), visual.pos(), visual.stack(), delay);
                delay += 3;
            }
            Networking.sendToNearbyClient(level, wixie, new PacketAnimEntity(wixie.getId(), EntityWixie.Animations.SUMMON_ITEM.ordinal()));
            wixie.inventoryBackoff = 60;
        }
    }
}
