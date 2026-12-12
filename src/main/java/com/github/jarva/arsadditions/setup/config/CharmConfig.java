package com.github.jarva.arsadditions.setup.config;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.setup.registry.CharmRegistry.CharmType;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;
import java.util.Map;

public final class CharmConfig {
    private static final Map<CharmType, ModConfigSpec.IntValue> CHARGES = new EnumMap<>(CharmType.class);

    private CharmConfig() {}

    public static void register(ModContainer container) {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        for (CharmType charm : CharmType.values()) {
            CHARGES.put(charm, builder.defineInRange(charm.getSerializedName(), charm.getCharges(), 1, Integer.MAX_VALUE));
        }

        container.registerConfig(ModConfig.Type.STARTUP, builder.build(), ArsAdditions.MODID + "/charms.toml");
    }

    public static int getCharges(CharmType charm) {
        return CHARGES.get(charm).get();
    }
}
