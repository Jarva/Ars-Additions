package com.github.jarva.arsadditions.common.worldgen;

import com.github.jarva.arsadditions.setup.registry.AddonStructureRegistry;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pools.EmptyPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;

import java.util.Optional;
import java.util.OptionalInt;

public class NexusTowerStructure extends Structure {
    public static final MapCodec<NexusTowerStructure> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            settingsCodec(instance),
            StructureTemplatePool.CODEC.fieldOf("start_pool").forGetter(structure -> structure.startPool)
    ).apply(instance, NexusTowerStructure::new));

    private static final int MAX_GROUND_VARIATION = 3;
    private static final int FOUNDATION_SAMPLE_RADIUS = 2;
    private final Holder<StructureTemplatePool> startPool;

    public NexusTowerStructure(StructureSettings settings, Holder<StructureTemplatePool> startPool) {
        super(settings);
        this.startPool = startPool;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        BlockPos origin = new BlockPos(context.chunkPos().getMinBlockX(), 0, context.chunkPos().getMinBlockZ());
        Rotation rotation = Rotation.getRandom(context.random());
        StructurePoolElement template = startPool.value().getRandomTemplate(context.random());
        if (template == EmptyPoolElement.INSTANCE) {
            return Optional.empty();
        }

        BoundingBox bounds = template.getBoundingBox(context.structureTemplateManager(), origin, rotation);
        BlockPos center = bounds.getCenter();
        int seaLevel = context.chunkGenerator().getSeaLevel();
        boolean nether = biomeAt(context, center.getX(), seaLevel, center.getZ()).is(BiomeTags.IS_NETHER);
        int groundDelta = template.getGroundLevelDelta();
        OptionalInt ground = nether ? findNetherGround(context, bounds, center, groundDelta)
                : findSurfaceGround(context, bounds, center, groundDelta);
        if (ground.isEmpty()) {
            return Optional.empty();
        }

        int groundY = ground.getAsInt();
        int offsetY = groundY - groundDelta - bounds.minY();
        return Optional.of(new GenerationStub(new BlockPos(center.getX(), groundY, center.getZ()), builder ->
                builder.addPiece(new PoolElementStructurePiece(context.structureTemplateManager(), template,
                        origin.above(offsetY), groundDelta, rotation, bounds.moved(0, offsetY, 0),
                        LiquidSettings.APPLY_WATERLOGGING))));
    }

    private static OptionalInt findSurfaceGround(GenerationContext context, BoundingBox bounds, BlockPos center, int groundDelta) {
        int groundY = surfaceHeight(context, center.getX(), center.getZ(), Heightmap.Types.WORLD_SURFACE_WG);
        Holder<Biome> biome = biomeAt(context, center.getX(), groundY, center.getZ());
        if (biome.is(BiomeTags.IS_OCEAN) || !context.validBiome().test(biome)
                || groundY - groundDelta < context.heightAccessor().getMinBuildHeight()
                || groundY - groundDelta + bounds.getYSpan() > context.heightAccessor().getMaxBuildHeight()) {
            return OptionalInt.empty();
        }

        int[] sampleXs = {bounds.minX(), center.getX(), bounds.maxX()};
        int[] sampleZs = {bounds.minZ(), center.getZ(), bounds.maxZ()};
        for (int x : sampleXs) {
            for (int z : sampleZs) {
                int surfaceY = x == center.getX() && z == center.getZ() ? groundY
                        : surfaceHeight(context, x, z, Heightmap.Types.WORLD_SURFACE_WG);
                if (Math.abs(surfaceY - groundY) > MAX_GROUND_VARIATION
                        || surfaceY != surfaceHeight(context, x, z, Heightmap.Types.OCEAN_FLOOR_WG)) {
                    return OptionalInt.empty();
                }
            }
        }
        return OptionalInt.of(groundY);
    }

    private static OptionalInt findNetherGround(GenerationContext context, BoundingBox bounds, BlockPos center, int groundDelta) {
        int bottom = Math.max(context.heightAccessor().getMinBuildHeight(), context.chunkGenerator().getMinY());
        int top = Math.min(context.heightAccessor().getMaxBuildHeight(), context.chunkGenerator().getMinY() + context.chunkGenerator().getGenDepth());
        int firstGroundY = Math.max(bottom + Math.max(1, groundDelta), context.chunkGenerator().getSeaLevel() + 1);
        int lastGroundY = top - bounds.getYSpan() + groundDelta;
        TerrainColumns columns = new TerrainColumns(context, bounds);
        NoiseColumn middle = columns.get(center.getX(), center.getZ());

        for (int groundY = firstGroundY; groundY <= lastGroundY; groundY++) {
            int towerTop = groundY - groundDelta + bounds.getYSpan() - 1;
            if (isDryGround(middle.getBlock(groundY - 1)) && hasClearance(middle, groundY, towerTop)
                    && context.validBiome().test(biomeAt(context, center.getX(), groundY, center.getZ()))
                    && hasNetherFoundation(columns, center, groundY, bottom)
                    && hasNetherClearance(columns, bounds, groundY, towerTop)) {
                return OptionalInt.of(groundY);
            }
        }
        return OptionalInt.empty();
    }

    private static boolean hasNetherFoundation(TerrainColumns columns, BlockPos center, int groundY, int bottom) {
        for (int dx = -FOUNDATION_SAMPLE_RADIUS; dx <= FOUNDATION_SAMPLE_RADIUS; dx += FOUNDATION_SAMPLE_RADIUS) {
            for (int dz = -FOUNDATION_SAMPLE_RADIUS; dz <= FOUNDATION_SAMPLE_RADIUS; dz += FOUNDATION_SAMPLE_RADIUS) {
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (x < columns.bounds.minX() || x > columns.bounds.maxX() || z < columns.bounds.minZ() || z > columns.bounds.maxZ()) {
                    continue;
                }
                NoiseColumn column = columns.get(x, z);
                boolean supported = false;
                for (int y = groundY + MAX_GROUND_VARIATION - 1; y >= Math.max(bottom, groundY - MAX_GROUND_VARIATION - 1); y--) {
                    BlockState state = column.getBlock(y);
                    if (!state.isAir()) {
                        supported = isDryGround(state);
                        break;
                    }
                }
                if (!supported) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean hasNetherClearance(TerrainColumns columns, BoundingBox bounds, int groundY, int towerTop) {
        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                if (!hasClearance(columns.get(x, z), groundY, towerTop)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean hasClearance(NoiseColumn column, int groundY, int towerTop) {
        for (int y = groundY; y <= towerTop; y++) {
            BlockState state = column.getBlock(y);
            if (!state.isAir() && (y >= groundY + MAX_GROUND_VARIATION || !isDryGround(state))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isDryGround(BlockState state) {
        return state.getFluidState().isEmpty() && state.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.UP);
    }

    private static Holder<Biome> biomeAt(GenerationContext context, int x, int y, int z) {
        return context.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), context.randomState().sampler());
    }

    private static int surfaceHeight(GenerationContext context, int x, int z, Heightmap.Types type) {
        return context.chunkGenerator().getFirstFreeHeight(x, z, type, context.heightAccessor(), context.randomState());
    }

    @Override
    public StructureType<?> type() {
        return AddonStructureRegistry.NEXUS_TOWER.get();
    }

    private static class TerrainColumns {
        private final GenerationContext context;
        private final BoundingBox bounds;
        private final NoiseColumn[][] columns;

        private TerrainColumns(GenerationContext context, BoundingBox bounds) {
            this.context = context;
            this.bounds = bounds;
            this.columns = new NoiseColumn[bounds.getXSpan()][bounds.getZSpan()];
        }

        private NoiseColumn get(int x, int z) {
            int dx = x - bounds.minX();
            int dz = z - bounds.minZ();
            if (columns[dx][dz] == null) {
                columns[dx][dz] = context.chunkGenerator().getBaseColumn(x, z, context.heightAccessor(), context.randomState());
            }
            return columns[dx][dz];
        }
    }
}
