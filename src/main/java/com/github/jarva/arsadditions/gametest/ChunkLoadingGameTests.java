package com.github.jarva.arsadditions.gametest;

import com.github.jarva.arsadditions.common.ritual.RitualChunkLoading;
import com.github.jarva.arsadditions.server.storage.ChunkLoadingData;
import com.github.jarva.arsadditions.setup.config.ServerConfig;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import com.hollingsworth.arsnouveau.common.block.tile.SourceJarTile;
import com.hollingsworth.arsnouveau.setup.registry.BlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ars_additions")
@PrefixGameTestTemplate(false)
public class ChunkLoadingGameTests {
    @GameTest(template = "chunk_loading_test")
    public static void sourceAndRedstone(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        BlockPos power = pos.north();
        BlockPos source = pos.south();
        var config = ServerConfig.SERVER;
        boolean wasOnlineRequired = config.chunkloading_require_online.get();
        boolean hadCost = config.chunkloading_has_cost.get();
        boolean hadRepeatCost = config.chunkloading_repeat_cost.get();
        config.chunkloading_require_online.set(false);
        config.chunkloading_has_cost.set(true);
        config.chunkloading_repeat_cost.set(false);
        try {
            RitualBrazierTile brazier = startBrazier(helper, pos, helper.makeMockPlayer(GameType.SURVIVAL));
            helper.setBlock(power, Blocks.REDSTONE_BLOCK);
            helper.setBlock(power, Blocks.AIR);
            assertTickets(helper, pos, 0, "Redstone resume must not bypass the first payment");

            helper.setBlock(source, BlockRegistry.SOURCE_JAR.get());
            SourceJarTile jar = (SourceJarTile) helper.getBlockEntity(source);
            jar.setSource(jar.getMaxSource());
            brazier.tick();
            assertTickets(helper, pos, 1, "The first payment must install a ticking ticket");

            helper.setBlock(power, Blocks.REDSTONE_BLOCK);
            assertTickets(helper, pos, 0, "Disabling the brazier must release its ticket");
            helper.setBlock(power, Blocks.AIR);
            assertTickets(helper, pos, 1, "Resuming a paid ritual must restore its ticket");

            jar.setSource(0);
            brazier.ritual.setNeedsSource(true);
            brazier.tick();
            assertTickets(helper, pos, 0, "A failed Source collection must release the ticket");
            jar.setSource(jar.getMaxSource());
            for (int i = 0; i <= 20; i++) brazier.tick();
            assertTickets(helper, pos, 1, "Paying after backoff must restore the ticket");
        } finally {
            helper.setBlock(pos, Blocks.AIR);
            config.chunkloading_require_online.set(wasOnlineRequired);
            config.chunkloading_has_cost.set(hadCost);
            config.chunkloading_repeat_cost.set(hadRepeatCost);
        }
        helper.succeed();
    }

    @GameTest(template = "chunk_loading_test")
    public static void overlappingBraziersAndStableOwner(GameTestHelper helper) {
        BlockPos first = new BlockPos(2, 1, 2);
        BlockPos second = (helper.absolutePos(first).getX() & 15) == 15 ? first.west() : first.east();
        var config = ServerConfig.SERVER;
        boolean wasOnlineRequired = config.chunkloading_require_online.get();
        boolean hadCost = config.chunkloading_has_cost.get();
        config.chunkloading_require_online.set(false);
        config.chunkloading_has_cost.set(false);
        try {
            Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
            Player other = helper.makeMockPlayer(GameType.CREATIVE);
            RitualBrazierTile a = startBrazier(helper, first, owner);
            RitualBrazierTile b = startBrazier(helper, second, owner);
            a.tick();
            b.tick();
            assertTickets(helper, first, 2, "Two same-player braziers must hold independent tickets for a shared chunk");

            a.startRitual(other);
            helper.assertTrue(owner.getUUID().equals(((RitualChunkLoading) a.ritual).getActivatedPlayer()),
                    "Trying to start a running ritual must not change its owner");
            a.setRitual(RitualChunkLoading.RESOURCE_LOCATION);
            assertTickets(helper, first, 1, "Tablet replacement must release only the first brazier's ticket");
            helper.setBlock(second, Blocks.AIR);
            assertTickets(helper, first, 0, "Block replacement must release the last ticket without a player break");
        } finally {
            helper.setBlock(first, Blocks.AIR);
            helper.setBlock(second, Blocks.AIR);
            config.chunkloading_require_online.set(wasOnlineRequired);
            config.chunkloading_has_cost.set(hadCost);
        }
        helper.succeed();
    }

    @GameTest(template = "chunk_loading_test")
    public static void migratesVanillaTicketWithoutNeoForgeCallback(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(2, 1, 2);
        ChunkPos chunk = new ChunkPos(helper.absolutePos(pos));
        var config = ServerConfig.SERVER;
        boolean wasOnlineRequired = config.chunkloading_require_online.get();
        boolean hadCost = config.chunkloading_has_cost.get();
        config.chunkloading_require_online.set(false);
        config.chunkloading_has_cost.set(false);
        ChunkLoadingData originalData = ChunkLoadingData.getData(level);
        try {
            Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
            startBrazier(helper, pos, owner);
            ChunkLoadingData.removeRitual(level, helper.absolutePos(pos));
            CompoundTag legacy = new CompoundTag();
            ListTag chunks = new ListTag();
            chunks.add(LongTag.valueOf(chunk.toLong()));
            legacy.put(owner.getUUID().toString(), chunks);
            level.getDataStorage().set("chunkloading_data", ChunkLoadingData.load(legacy, level.registryAccess()));
            level.setChunkForced(chunk.x, chunk.z, true);
            assertTickets(helper, pos, 0, "Legacy saves did not have a NeoForge block ticket");

            ChunkLoadingData.initializeLevel(level);
            helper.assertTrue(level.getForcedChunks().contains(chunk.toLong()), "The ambiguous vanilla force flag must be preserved");
            assertTickets(helper, pos, 1, "Startup must rebuild the ticket without a NeoForge validation callback");
            CompoundTag upgraded = ChunkLoadingData.getData(level).save(new CompoundTag(), level.registryAccess());
            helper.assertTrue(ChunkLoadingData.load(upgraded, level.registryAccess())
                            .save(new CompoundTag(), level.registryAccess()).equals(upgraded),
                    "The migrated registration must survive a saved-data round trip");
        } finally {
            helper.setBlock(pos, Blocks.AIR);
            level.setChunkForced(chunk.x, chunk.z, false);
            level.getDataStorage().set("chunkloading_data", originalData);
            config.chunkloading_require_online.set(wasOnlineRequired);
            config.chunkloading_has_cost.set(hadCost);
        }
        helper.succeed();
    }

    private static RitualBrazierTile startBrazier(GameTestHelper helper, BlockPos pos, Player owner) {
        helper.setBlock(pos, BlockRegistry.RITUAL_BLOCK.get());
        RitualBrazierTile brazier = (RitualBrazierTile) helper.getBlockEntity(pos);
        brazier.setRitual(RitualChunkLoading.RESOURCE_LOCATION);
        brazier.startRitual(owner);
        helper.assertTrue(brazier.ritual.isRunning(), "Expected a running brazier");
        return brazier;
    }

    private static void assertTickets(GameTestHelper helper, BlockPos pos, long expected, String message) {
        var data = helper.getLevel().getDataStorage().computeIfAbsent(ForcedChunksSavedData.factory(), ForcedChunksSavedData.FILE_ID);
        long chunk = ChunkPos.asLong(helper.absolutePos(pos));
        long actual = data.getBlockForcedChunks().getTickingChunks().values().stream().filter(chunks -> chunks.contains(chunk)).count();
        helper.assertTrue(actual == expected, message + " (expected " + expected + ", got " + actual + ")");
    }
}
