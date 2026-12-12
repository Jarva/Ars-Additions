package com.github.jarva.arsadditions.mixin.wixie;

import com.github.jarva.arsadditions.common.util.IWixieStack;
import com.hollingsworth.arsnouveau.common.block.SummonBlock;
import com.hollingsworth.arsnouveau.common.block.WixieCauldron;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(WixieCauldron.class)
public abstract class WixieCauldronBlockMixin extends SummonBlock {
    protected WixieCauldronBlockMixin(Properties properties) {
        super(properties);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean movedByPiston) {
        if (!level.isClientSide() && state.getBlock() != replacement.getBlock()
                && level.getBlockEntity(pos) instanceof IWixieStack stack) {
            var helpers = stack.ars_additions$getHelpers();
            while (!helpers.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, helpers.removeLast());
            }
        }
        super.onRemove(state, level, pos, replacement, movedByPiston);
    }
}
