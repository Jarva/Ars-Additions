package com.github.jarva.arsadditions.server.util;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.common.recipe.LocateStructureRecipe;
import com.github.jarva.arsadditions.common.ritual.RitualLocateStructure;
import com.google.gson.JsonParser;
import com.hollingsworth.arsnouveau.api.registry.RitualRegistry;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import com.hollingsworth.arsnouveau.setup.registry.BlockRegistry;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(ArsAdditions.MODID)
@PrefixGameTestTemplate(false)
public class LocateStructureGameTests {
    private static final String TEMPLATE = "gametest/locate_structure";

    @GameTest(template = TEMPLATE)
    public static void recipeValidation(GameTestHelper helper) {
        var json = JsonParser.parseString("""
                {"id":"ars_additions:test", "augments":[], "structure":{}}
                """).getAsJsonObject();
        var codec = LocateStructureRecipe.Serializer.CODEC.codec();
        helper.assertTrue(codec.parse(JsonOps.INSTANCE, json).result().isEmpty(), "Accepted a recipe without a structure reference");
        var structure = json.getAsJsonObject("structure");
        structure.addProperty("key", "ars_additions:missing_test_structure");
        structure.addProperty("tag", "ars_additions:missing_test_tag");
        helper.assertTrue(codec.parse(JsonOps.INSTANCE, json).result().isEmpty(), "Accepted a recipe with a key and a tag");
        structure.remove("tag");
        var recipe = codec.parse(JsonOps.INSTANCE, json).getOrThrow();
        helper.assertTrue(recipe.getRadius() == 50, "Changed the default search radius");
        helper.assertTrue(recipe.getStructureHolder(helper.getLevel()).isEmpty(), "Resolved a missing structure key");
        structure.remove("key");
        structure.addProperty("tag", "ars_additions:missing_test_tag");
        helper.assertTrue(codec.parse(JsonOps.INSTANCE, json).getOrThrow().getStructureHolder(helper.getLevel()).isEmpty(),
                "Resolved a missing structure tag");
        for (int radius : new int[]{0, 129}) {
            json.addProperty("radius", radius);
            helper.assertTrue(codec.parse(JsonOps.INSTANCE, json).result().isEmpty(), "Accepted an out-of-bounds radius: " + radius);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void overlappingAugments(GameTestHelper helper) {
        var recipe = LocateStructureRecipe.Serializer.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"id":"ars_additions:test", "augments":[{"tag":"minecraft:planks"},{"key":"minecraft:oak_planks"}],
                 "structure":{"key":"minecraft:village_plains"}}
                """)).getOrThrow();
        var oak = new ItemStack(Items.OAK_PLANKS);
        var birch = new ItemStack(Items.BIRCH_PLANKS);
        helper.assertTrue(recipe.matchesPartial(List.of(oak)), "Rejected a valid first augment");
        helper.assertTrue(recipe.matches(List.of(oak, birch)), "Oak was not reassigned to its exact slot");
        helper.assertTrue(recipe.matches(List.of(birch, oak)), "Matching depends on input order");
        helper.assertFalse(recipe.matchesPartial(List.of(birch, birch)), "Accepted an augment that prevents completion");
        helper.assertFalse(recipe.matchesPartial(List.of(oak, birch, oak)), "Accepted an extra augment");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void restoredSearchRefundsOnce(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, BlockRegistry.RITUAL_BLOCK.get());
        RitualBrazierTile brazier = helper.getBlockEntity(pos);
        var registry = helper.getLevel().registryAccess();

        var previous = new RitualLocateStructure();
        previous.getContext().isStarted = true;
        previous.getConsumedItems().add(new ItemStack(Items.OAK_PLANKS));
        CompoundTag saved = new CompoundTag();
        previous.write(registry, saved);

        var restored = new RitualLocateStructure();
        brazier.ritual = restored;
        restored.tile = brazier;
        restored.read(registry, saved);
        restored.tryTick(brazier);
        restored.tryTick(brazier);
        helper.assertTrue(restored.isDone() && restored.getConsumedItems().isEmpty(), "Restored search did not finish and clear its augments");
        helper.assertItemEntityCountIs(Items.OAK_PLANKS, pos, 2, 1);
        helper.assertItemEntityCountIs(RitualRegistry.getRitualItemMap().get(RitualLocateStructure.RESOURCE_LOCATION), pos, 2, 1);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void locateWorkerPropagatesFailure(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var unexpected = new IllegalStateException("Test locate failure");
        var result = AsyncLocator.submit(server, () -> {
            if (server.isSameThread()) throw new AssertionError("Search ran on the server thread");
            throw unexpected;
        }).completableFuture().handle((value, error) -> error);
        helper.succeedWhen(() -> helper.assertTrue(result.isDone() && result.getNow(null) == unexpected,
                "The worker exception did not reach the completion handler"));
    }
}
