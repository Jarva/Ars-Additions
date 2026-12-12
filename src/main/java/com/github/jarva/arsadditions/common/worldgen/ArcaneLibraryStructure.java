package com.github.jarva.arsadditions.common.worldgen;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.setup.registry.AddonStructureRegistry;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

import java.util.Optional;

public final class ArcaneLibraryStructure extends Structure {
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ArsAdditions.prefix("arcane_library"));
    public static final MapCodec<ArcaneLibraryStructure> CODEC = JigsawStructure.CODEC.xmap(ArcaneLibraryStructure::new, structure -> structure.jigsaw);

    private static final int SAMPLE_SPACING = 4;
    private static final int MAX_RISE = 6;
    private static final int MAX_DROP = 8;
    private static final int VILLAGE_SEARCH_MARGIN = 104;
    private static final int VILLAGE_CLEARANCE = 8;
    private static final int[][] NEARBY_ANCHORS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private final JigsawStructure jigsaw;

    private ArcaneLibraryStructure(JigsawStructure jigsaw) {
        super(jigsaw.modifiableStructureInfo().getOriginalStructureInfo().structureSettings());
        this.jigsaw = jigsaw;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        return jigsaw.findGenerationPoint(context);
    }

    @Override
    public Optional<GenerationStub> findValidGenerationPoint(GenerationContext context) {
        var original = super.findValidGenerationPoint(context);
        if (original.isEmpty()) return Optional.empty();

        var accepted = original.flatMap(stub -> checkTerrain(context, stub));
        if (accepted.isPresent()) return accepted;

        for (int[] offset : NEARBY_ANCHORS) {
            var anchor = new ChunkPos(context.chunkPos().x + offset[0], context.chunkPos().z + offset[1]);
            var nearby = contextAt(context, anchor, this);
            accepted = super.findValidGenerationPoint(nearby).flatMap(stub -> checkTerrain(nearby, stub));
            if (accepted.isPresent()) return accepted;
        }
        return Optional.empty();
    }

    private static Optional<GenerationStub> checkTerrain(GenerationContext context, GenerationStub stub) {
        var builder = stub.getPiecesBuilder();
        if (builder.isEmpty()) return Optional.empty();
        var bounds = builder.getBoundingBox();
        if (!fitsTerrain(context, bounds, stub.position().getY()) || overlapsVillage(context, bounds)) {
            return Optional.empty();
        }
        return Optional.of(new GenerationStub(stub.position(), Either.right(builder)));
    }

    private static GenerationContext contextAt(GenerationContext context, ChunkPos chunk, Structure structure) {
        return new GenerationContext(context.registryAccess(), context.chunkGenerator(), context.biomeSource(),
                context.randomState(), context.structureTemplateManager(), context.seed(), chunk,
                context.heightAccessor(), structure.biomes()::contains);
    }

    private static boolean overlapsVillage(GenerationContext context, BoundingBox library) {
        var villageSet = context.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(BuiltinStructureSets.VILLAGES);
        if (villageSet == null || !(villageSet.placement() instanceof RandomSpreadStructurePlacement placement)) return false;

        var search = library.inflatedBy(VILLAGE_SEARCH_MARGIN, 0, VILLAGE_SEARCH_MARGIN);
        int minX = SectionPos.blockToSectionCoord(search.minX());
        int minZ = SectionPos.blockToSectionCoord(search.minZ());
        int maxX = SectionPos.blockToSectionCoord(search.maxX());
        int maxZ = SectionPos.blockToSectionCoord(search.maxZ());
        var clearance = library.inflatedBy(VILLAGE_CLEARANCE, 0, VILLAGE_CLEARANCE);
        int spacing = placement.spacing();
        for (int regionX = Math.floorDiv(minX, spacing) * spacing; regionX <= maxX; regionX += spacing) {
            for (int regionZ = Math.floorDiv(minZ, spacing) * spacing; regionZ <= maxZ; regionZ += spacing) {
                var chunk = placement.getPotentialStructureChunk(context.seed(), regionX, regionZ);
                if (chunk.x < minX || chunk.x > maxX || chunk.z < minZ || chunk.z > maxZ
                        || !placement.applyAdditionalChunkRestrictions(chunk.x, chunk.z, context.seed())) continue;

                for (var entry : villageSet.structures()) {
                    var village = entry.structure().value();
                    var start = village.findValidGenerationPoint(contextAt(context, chunk, village));
                    if (start.isEmpty()) continue;
                    var pieces = start.get().getPiecesBuilder();
                    if (!pieces.isEmpty() && village.adjustBoundingBox(pieces.getBoundingBox()).intersects(
                            clearance.minX(), clearance.minZ(), clearance.maxX(), clearance.maxZ())) return true;
                }
            }
        }
        return false;
    }

    private static boolean fitsTerrain(GenerationContext context, BoundingBox bounds, int groundY) {
        for (int x = bounds.minX(); ; x = Math.min(x + SAMPLE_SPACING, bounds.maxX())) {
            for (int z = bounds.minZ(); ; z = Math.min(z + SAMPLE_SPACING, bounds.maxZ())) {
                int surfaceY = context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                        context.heightAccessor(), context.randomState());
                if (surfaceY > groundY + MAX_RISE || surfaceY < groundY - MAX_DROP) {
                    return false;
                }
                int floorY = context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                        context.heightAccessor(), context.randomState());
                if (floorY < surfaceY) {
                    var column = context.chunkGenerator().getBaseColumn(x, z, context.heightAccessor(), context.randomState());
                    for (int y = floorY; y < surfaceY; y++) {
                        if (!column.getBlock(y).getFluidState().isEmpty()) return false;
                    }
                }
                if (z == bounds.maxZ()) break;
            }
            if (x == bounds.maxX()) break;
        }
        return true;
    }

    @Override
    public StructureType<?> type() {
        return AddonStructureRegistry.ARCANE_LIBRARY.get();
    }
}
