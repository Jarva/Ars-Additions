package com.github.jarva.arsadditions.mixin.worldgen;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.common.worldgen.BiomeDecorationRegion;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(WorldGenRegion.class)
public class WorldGenRegionMixin implements BiomeDecorationRegion {
    @Unique
    private static final ResourceKey<Structure> ars_additions$NEXUS_TOWER =
            ResourceKey.create(Registries.STRUCTURE, ArsAdditions.prefix("nexus_tower"));

    @Shadow @Final private ServerLevel level;
    @Unique private boolean ars_additions$placingBiomeFeature;
    @Unique private Long2ObjectMap<List<BoundingBox>> ars_additions$towerPiecesByChunk;

    @Override
    public boolean ars_additions$setPlacingBiomeFeature(boolean placingBiomeFeature) {
        boolean previous = ars_additions$placingBiomeFeature;
        ars_additions$placingBiomeFeature = placingBiomeFeature;
        return previous;
    }

    @ModifyExpressionValue(method = "setBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/WorldGenRegion;ensureCanWrite(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean ars_additions$protectNexusTower(boolean canWrite, @Local(argsOnly = true) BlockPos pos) {
        if (!canWrite || !ars_additions$placingBiomeFeature) {
            return canWrite;
        }

        if (ars_additions$towerPiecesByChunk == null) {
            ars_additions$towerPiecesByChunk = new Long2ObjectOpenHashMap<>();
        }
        List<BoundingBox> pieces = ars_additions$towerPiecesByChunk.computeIfAbsent(ChunkPos.asLong(pos),
                this::ars_additions$findTowerPieces);
        for (BoundingBox box : pieces) {
            if (box.isInside(pos)) {
                return false;
            }
        }
        return true;
    }

    @Unique
    private List<BoundingBox> ars_additions$findTowerPieces(long chunkKey) {
        Structure tower = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ars_additions$NEXUS_TOWER);
        StructureManager structures = level.structureManager().forWorldGenRegion((WorldGenRegion) (Object) this);
        if (tower == null || !structures.shouldGenerateStructures()) {
            return List.of();
        }

        return structures.startsForStructure(SectionPos.of(new ChunkPos(chunkKey), 0), tower).stream()
                .flatMap(start -> start.getPieces().stream())
                .map(StructurePiece::getBoundingBox)
                .toList();
    }
}
