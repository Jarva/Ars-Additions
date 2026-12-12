package com.github.jarva.arsadditions.setup.registry;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.common.worldgen.ArcaneLibraryStructure;
import com.github.jarva.arsadditions.common.worldgen.NexusTowerStructure;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class AddonStructureRegistry {
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, ArsAdditions.MODID);
    public static final DeferredHolder<StructureType<?>, StructureType<NexusTowerStructure>> NEXUS_TOWER =
            STRUCTURE_TYPES.register("nexus_tower", () -> () -> NexusTowerStructure.CODEC);
    public static final DeferredHolder<StructureType<?>, StructureType<ArcaneLibraryStructure>> ARCANE_LIBRARY =
            STRUCTURE_TYPES.<StructureType<ArcaneLibraryStructure>>register("arcane_library", () -> () -> ArcaneLibraryStructure.CODEC);
}
