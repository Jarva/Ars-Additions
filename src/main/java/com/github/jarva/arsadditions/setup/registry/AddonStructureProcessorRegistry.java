package com.github.jarva.arsadditions.setup.registry;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.common.worldgen.ArcaneLibraryProcessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class AddonStructureProcessorRegistry {
    public static final DeferredRegister<StructureProcessorType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, ArsAdditions.MODID);
    public static final DeferredHolder<StructureProcessorType<?>, StructureProcessorType<ArcaneLibraryProcessor>> ARCANE_LIBRARY =
            TYPES.register("arcane_library", () -> () -> ArcaneLibraryProcessor.CODEC);

    private AddonStructureProcessorRegistry() {}
}
