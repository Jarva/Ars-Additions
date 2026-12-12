package com.github.jarva.arsadditions.mixin.worldgen;

import com.github.jarva.arsadditions.common.worldgen.ArcaneLibraryStructure;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TreeFeature.class)
public class TreeFeatureMixin {
    private static final int arsAdditions$TREE_CLEARANCE = 8;

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void arsAdditions$keepTreesClearOfLibrary(FeaturePlaceContext<TreeConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
        if (!(context.level() instanceof WorldGenRegion region)) return;

        var library = region.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ArcaneLibraryStructure.KEY);
        if (library == null) return;

        var origin = context.origin();
        int x = origin.getX();
        int z = origin.getZ();
        int chunkX = SectionPos.blockToSectionCoord(x);
        int chunkZ = SectionPos.blockToSectionCoord(z);
        if (region.getCenter().getChessboardDistance(chunkX, chunkZ) > 1) return;

        int clearance = arsAdditions$TREE_CLEARANCE;
        var references = region.getChunk(chunkX, chunkZ, ChunkStatus.STRUCTURE_REFERENCES).getReferencesForStructure(library);
        for (long reference : references) {
            int startX = ChunkPos.getX(reference);
            int startZ = ChunkPos.getZ(reference);
            if (!region.hasChunk(startX, startZ)) {
                cir.setReturnValue(false);
                return;
            }
            var start = region.getChunk(startX, startZ, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(library);
            if (start == null || !start.isValid()) continue;
            for (var piece : start.getPieces()) {
                if (piece.getBoundingBox().intersects(x - clearance, z - clearance, x + clearance, z + clearance)) {
                    cir.setReturnValue(false);
                    return;
                }
            }
        }
    }
}
