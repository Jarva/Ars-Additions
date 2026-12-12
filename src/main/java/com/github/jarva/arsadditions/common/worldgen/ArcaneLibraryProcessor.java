package com.github.jarva.arsadditions.common.worldgen;

import com.github.jarva.arsadditions.common.block.tile.EnderSourceJarTile;
import com.github.jarva.arsadditions.setup.registry.AddonBlockRegistry;
import com.github.jarva.arsadditions.setup.registry.AddonStructureProcessorRegistry;
import com.hollingsworth.arsnouveau.common.block.SourceJar;
import com.hollingsworth.arsnouveau.setup.registry.BlockRegistry;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class ArcaneLibraryProcessor extends StructureProcessor {
    public static final ArcaneLibraryProcessor INSTANCE = new ArcaneLibraryProcessor();
    public static final MapCodec<ArcaneLibraryProcessor> CODEC = MapCodec.unit(INSTANCE);

    private ArcaneLibraryProcessor() {}

    @Override
    protected StructureProcessorType<?> getType() {
        return AddonStructureProcessorRegistry.ARCANE_LIBRARY.get();
    }

    @Override
    public StructureTemplate.StructureBlockInfo process(LevelReader level, BlockPos origin, BlockPos pivot,
                                                        StructureTemplate.StructureBlockInfo original,
                                                        StructureTemplate.StructureBlockInfo placed,
                                                        StructurePlaceSettings settings, StructureTemplate template) {
        if (placed.nbt() == null) {
            return placed;
        }
        if (placed.state().is(BlockRegistry.SOURCE_JAR.get())) {
            if (placed.nbt().getInt("source") > 0) {
                return placed;
            }
            int buckets = settings.getRandom(placed.pos()).nextInt(11);
            var tag = placed.nbt().copy();
            tag.putInt("source", buckets * 1000);
            var state = placed.state().setValue(SourceJar.fill, buckets == 0 ? 0 : buckets + 1);
            return new StructureTemplate.StructureBlockInfo(placed.pos(), state, tag);
        }
        if (!placed.state().is(AddonBlockRegistry.ENDER_SOURCE_JAR.get())
                || !(level instanceof ServerLevelAccessor serverLevel)) {
            return placed;
        }

        String pool = "ars_additions:arcane_library/" + serverLevel.getLevel().dimension().location() + "/" + origin.asLong();
        var tag = placed.nbt().copy();
        tag.putUUID(EnderSourceJarTile.OWNER_UUID_TAG, UUID.nameUUIDFromBytes(pool.getBytes(StandardCharsets.UTF_8)));
        return new StructureTemplate.StructureBlockInfo(placed.pos(), placed.state(), tag);
    }

    @Override
    public StructureTemplate.StructureEntityInfo processEntity(LevelReader level, BlockPos origin,
                                                                StructureTemplate.StructureEntityInfo original,
                                                                StructureTemplate.StructureEntityInfo placed,
                                                                StructurePlaceSettings settings, StructureTemplate template) {
        if (!placed.nbt.getString("id").equals("minecraft:item_frame")) {
            return placed;
        }

        var tag = placed.nbt.copy();
        tag.putInt("TileX", placed.blockPos.getX());
        tag.putInt("TileY", placed.blockPos.getY());
        tag.putInt("TileZ", placed.blockPos.getZ());
        return new StructureTemplate.StructureEntityInfo(placed.pos, placed.blockPos, tag);
    }
}
