package com.github.jarva.arsadditions.mixin.worldgen;

import com.github.jarva.arsadditions.common.worldgen.BiomeDecorationRegion;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkGenerator.class)
public class ChunkGeneratorMixin {
    @WrapOperation(method = "applyBiomeDecoration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/placement/PlacedFeature;placeWithBiomeCheck(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean ars_additions$placeBiomeFeature(PlacedFeature feature, WorldGenLevel level, ChunkGenerator generator,
                                                   RandomSource random, BlockPos origin, Operation<Boolean> original) {
        if (!(level instanceof BiomeDecorationRegion region)) {
            return original.call(feature, level, generator, random, origin);
        }

        boolean previous = region.ars_additions$setPlacingBiomeFeature(true);
        try {
            return original.call(feature, level, generator, random, origin);
        } finally {
            region.ars_additions$setPlacingBiomeFeature(previous);
        }
    }
}
