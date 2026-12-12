package com.github.jarva.arsadditions.gametest;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.common.util.IWixieOutputStorage;
import com.github.jarva.arsadditions.common.util.IWixieStack;
import com.github.jarva.arsadditions.setup.config.ServerConfig;
import com.github.jarva.arsadditions.setup.registry.AddonBlockRegistry;
import com.hollingsworth.arsnouveau.common.block.tile.ArcanePedestalTile;
import com.hollingsworth.arsnouveau.common.block.tile.SourceJarTile;
import com.hollingsworth.arsnouveau.common.block.tile.WixieCauldronTile;
import com.hollingsworth.arsnouveau.common.entity.EntityWixie;
import com.hollingsworth.arsnouveau.common.entity.goal.wixie.FindNextItemGoal;
import com.hollingsworth.arsnouveau.setup.registry.BlockRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ArsAdditions.MODID)
@PrefixGameTestTemplate(false)
public class WixieStackTests {
    private static final BlockPos CAULDRON = new BlockPos(3, 1, 3);
    private static final BlockPos INPUT = new BlockPos(1, 1, 3);
    private static final BlockPos OUTPUT = new BlockPos(5, 1, 3);
    private static final BlockPos PEDESTAL = CAULDRON.north();
    private static final BlockPos SOURCE = CAULDRON.south();

    @GameTest(template = "wixie_test")
    public static void fullBatchSurvivesSaveAndKeepsRemainders(GameTestHelper test) {
        var setup = setup(test, Items.CAKE, 150);
        for (int i = 0; i < 12; i++) setup.inputs.setItem(i, new ItemStack(Items.MILK_BUCKET));
        setup.inputs.setItem(12, new ItemStack(Items.SUGAR, 8));
        setup.inputs.setItem(13, new ItemStack(Items.EGG, 4));
        setup.inputs.setItem(14, new ItemStack(Items.WHEAT, 12));
        for (int i = 1; i < setup.outputs.getContainerSize(); i++) {
            setup.outputs.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        setup.tile.rotateCraft();
        roundTrip(test, setup.tile);
        fetch(test, setup, 4);
        roundTrip(test, setup.tile);
        setup.tile.attemptFinish();
        test.assertTrue(setup.jar.getSource() == 0 && !setup.tile.hasSource, "Expected four Source payments including the prepaid craft");
        test.assertTrue(setup.outputs.getItem(0).is(Items.CAKE), "Expected the first cake in output storage");
        test.assertTrue(dropped(test, Items.CAKE) == 3, "Expected three unstackable cakes in overflow");
        test.assertTrue(dropped(test, Items.BUCKET) == 12, "Expected exactly one bucket per consumed milk bucket");
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void shortSourceRefundsUnpaidInputs(GameTestHelper test) {
        var setup = setup(test, Items.STICK, 75);
        setup.inputs.setItem(0, new ItemStack(Items.OAK_PLANKS, 8));
        setup.tile.rotateCraft();
        fetch(test, setup, 2);
        setup.tile.attemptFinish();
        test.assertTrue(setup.jar.getSource() == 25, "Expected exactly one extra Source payment");
        test.assertTrue(setup.inputs.getItem(0).getCount() == 4, "Expected unpaid planks to be left in storage");
        test.assertTrue(setup.outputs.getItem(0).getCount() == 8, "Expected two stick crafts in one completion");
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void shortInputsUseAvailableVariants(GameTestHelper test) {
        var setup = setup(test, Items.STICK, 150);
        setup.inputs.setItem(0, new ItemStack(Items.OAK_PLANKS, 2));
        setup.tile.rotateCraft();
        setup.inputs.setItem(0, new ItemStack(Items.SPRUCE_PLANKS, 2));
        setup.inputs.setItem(1, new ItemStack(Items.BIRCH_PLANKS, 3));
        fetch(test, setup, 2);
        setup.tile.attemptFinish();
        test.assertTrue(setup.jar.getSource() == 100, "Expected no Source charge for incomplete crafts");
        test.assertTrue(setup.inputs.getItem(0).getCount() + setup.inputs.getItem(1).getCount() == 1, "Expected four planks consumed across both variants");
        test.assertTrue(setup.outputs.getItem(0).getCount() == 8, "Expected two stick crafts in one completion");
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void ordinaryApparatusRecipesBatch(GameTestHelper test) {
        var result = BlockRegistry.BRAZIER_RELAY.get().asItem();
        var setup = setup(test, new ItemStack(result), 150, AddonBlockRegistry.WIXIE_ENCHANTING.get());
        setup.inputs.setItem(0, new ItemStack(ItemsRegistry.MANIPULATION_ESSENCE.get(), 12));
        setup.inputs.setItem(1, new ItemStack(BlockRegistry.RITUAL_BLOCK.get(), 4));
        setup.tile.rotateCraft();
        fetch(test, setup, 4);
        setup.tile.attemptFinish();
        test.assertTrue(setup.jar.getSource() == 0, "Expected three extra Source payments");
        test.assertTrue(setup.outputs.getItem(0).is(result) && setup.outputs.getItem(0).getCount() == 4, "Expected four apparatus recipe outputs");
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void applyingEnchantmentsStaysSingleCraft(GameTestHelper test) {
        var fortune = test.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.FORTUNE);
        var sample = new ItemStack(Items.ENCHANTED_BOOK);
        sample.enchant(fortune, 1);
        var setup = setup(test, sample, 150, AddonBlockRegistry.WIXIE_ENCHANTING.get());
        setup.inputs.setItem(0, new ItemStack(Items.BOOK, 4));
        setup.inputs.setItem(1, new ItemStack(ItemsRegistry.EARTH_ESSENCE.get(), 4));
        setup.inputs.setItem(2, new ItemStack(Items.DIAMOND, 4));
        setup.inputs.setItem(3, new ItemStack(BlockRegistry.SOURCE_GEM_BLOCK.get(), 24));
        setup.tile.rotateCraft();
        fetch(test, setup, 1);
        setup.tile.attemptFinish();
        test.assertTrue(setup.jar.getSource() == 150 && setup.inputs.getItem(0).getCount() == 3, "Expected exactly one book enchanted");
        test.assertTrue(EnchantmentHelper.getEnchantmentsForCrafting(setup.outputs.getItem(0)).getLevel(fortune) == 1, "Expected a Fortune I book");
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void noHelpersKeepsSingleCraft(GameTestHelper test) {
        var setup = setup(test, Items.STICK, 150);
        ((IWixieStack) setup.tile).ars_additions$getHelpers().clear();
        setup.inputs.setItem(0, new ItemStack(Items.OAK_PLANKS, 8));
        setup.tile.rotateCraft();
        fetch(test, setup, 1);
        setup.tile.attemptFinish();
        test.assertTrue(setup.jar.getSource() == 150, "Expected only the prepaid craft to use Source");
        test.assertTrue(setup.inputs.getItem(0).getCount() == 6, "Expected exactly two planks to be used");
        test.assertTrue(setup.outputs.getItem(0).getCount() == 4, "Expected one stick craft");
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void charmStackCapsAndReturnsOriginalCharms(GameTestHelper test) {
        var setup = setup(test, Items.STICK, 0);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var helpers = ((IWixieStack) setup.tile).ars_additions$getHelpers();
        int maxHelpers = ServerConfig.SERVER.wixie_max_batch_size.get() - 1;
        while (helpers.size() < maxHelpers) helpers.add(new ItemStack(ItemsRegistry.WIXIE_CHARM.get()));
        var named = new ItemStack(ItemsRegistry.WIXIE_CHARM.get());
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Helper"));
        helpers.set(maxHelpers - 1, named.copy());
        var held = new ItemStack(ItemsRegistry.WIXIE_CHARM.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        setup.wixie.interact(player, InteractionHand.MAIN_HAND);
        test.assertTrue(!held.isEmpty() && helpers.size() == maxHelpers, "Expected excess helpers to be rejected without consuming a charm");
        roundTrip(test, setup.tile);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        setup.wixie.interact(player, InteractionHand.MAIN_HAND);
        test.assertTrue(helpers.size() == maxHelpers - 1 && player.getInventory().contains(named), "Expected the original named charm back");
        player.setShiftKeyDown(false);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        setup.wixie.interact(player, InteractionHand.MAIN_HAND);
        test.assertTrue(helpers.size() == maxHelpers && held.isEmpty(), "Expected a new charm to be installed and consumed");
        test.setBlock(CAULDRON, Blocks.AIR);
        test.assertTrue(dropped(test, ItemsRegistry.WIXIE_CHARM.get()) == maxHelpers, "Expected breaking the cauldron to release every helper");
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void configuredBatchLimitPreservesCharmsAndPaidCrafts(GameTestHelper test) {
        var limit = ServerConfig.SERVER.wixie_max_batch_size;
        int previous = limit.get();
        try {
            limit.set(5);
            var setup = setup(test, Items.STICK, 250);
            var player = test.makeMockPlayer(GameType.SURVIVAL);
            var held = new ItemStack(ItemsRegistry.WIXIE_CHARM.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            setup.wixie.interact(player, InteractionHand.MAIN_HAND);
            var stack = (IWixieStack) setup.tile;
            test.assertTrue(held.isEmpty() && stack.ars_additions$getHelpers().size() == 4, "Expected the fifth Wixie to be accepted");

            setup.inputs.setItem(0, new ItemStack(Items.OAK_PLANKS, 20));
            setup.tile.rotateCraft();
            fetch(test, setup, 5);
            limit.set(2);
            roundTrip(test, setup.tile);
            test.assertTrue(stack.ars_additions$getHelpers().size() == 4, "Expected all helper charms to survive lowering the cap");
            setup.tile.attemptFinish();
            test.assertTrue(setup.outputs.getItem(0).getCount() == 20, "Expected all five paid crafts to finish after lowering the cap");

            setup.tile.hasSource = true;
            setup.wixie.inventoryBackoff = 0;
            setup.tile.rotateCraft();
            fetch(test, setup, 2);
            setup.tile.attemptFinish();
            test.assertTrue(setup.outputs.getItem(0).getCount() == 28, "Expected the next batch to use the new cap");
        } finally {
            limit.set(previous);
        }
        test.succeed();
    }

    @GameTest(template = "wixie_test")
    public static void acceptsAndCompletes64Crafts(GameTestHelper test) {
        var limit = ServerConfig.SERVER.wixie_max_batch_size;
        int previous = limit.get();
        try {
            limit.set(64);
            var setup = setup(test, Items.OAK_PLANKS, 3150);
            var helpers = ((IWixieStack) setup.tile).ars_additions$getHelpers();
            while (helpers.size() < 63) helpers.add(new ItemStack(ItemsRegistry.WIXIE_CHARM.get()));
            setup.inputs.setItem(0, new ItemStack(Items.OAK_LOG, 64));
            setup.tile.rotateCraft();
            fetch(test, setup, 64);
            roundTrip(test, setup.tile);
            setup.tile.attemptFinish();
            for (int slot = 0; slot < 4; slot++) {
                var output = setup.outputs.getItem(slot);
                test.assertTrue(output.is(Items.OAK_PLANKS) && output.getCount() == 64, "Expected four full stacks of planks");
            }
            test.assertTrue(setup.jar.getSource() == 0 && setup.inputs.getItem(0).isEmpty(), "Expected all 64 crafts to use ingredients and Source");
        } finally {
            limit.set(previous);
        }
        test.succeed();
    }

    private static Setup setup(GameTestHelper test, Item result, int extraSource) {
        return setup(test, new ItemStack(result), extraSource, BlockRegistry.WIXIE_CAULDRON.get());
    }

    private static Setup setup(GameTestHelper test, ItemStack sample, int extraSource, Block cauldron) {
        test.setBlock(CAULDRON, cauldron);
        test.setBlock(INPUT, Blocks.CHEST);
        test.setBlock(OUTPUT, Blocks.CHEST);
        test.setBlock(PEDESTAL, BlockRegistry.ARCANE_PEDESTAL.get());
        test.setBlock(SOURCE, BlockRegistry.SOURCE_JAR.get());
        var tile = (WixieCauldronTile) test.getBlockEntity(CAULDRON);
        var jar = (SourceJarTile) test.getBlockEntity(SOURCE);
        ((ArcanePedestalTile) test.getBlockEntity(PEDESTAL)).setStack(sample);
        tile.getInventories().add(test.absolutePos(INPUT));
        ((IWixieOutputStorage) tile).ars_additions$setOutputStorage(test.absolutePos(OUTPUT));
        for (int i = 0; i < 3; i++) {
            ((IWixieStack) tile).ars_additions$getHelpers().add(new ItemStack(ItemsRegistry.WIXIE_CHARM.get()));
        }
        tile.hasSource = true;
        jar.setSource(extraSource);
        var wixie = new EntityWixie(test.getLevel(), test.absolutePos(CAULDRON));
        wixie.setPos(Vec3.atCenterOf(test.absolutePos(INPUT)));
        return new Setup(tile, jar, wixie, (ChestBlockEntity) test.getBlockEntity(INPUT), (ChestBlockEntity) test.getBlockEntity(OUTPUT));
    }

    private static void fetch(GameTestHelper test, Setup setup, int crafts) {
        var goal = new FindNextItemGoal(setup.wixie);
        test.assertTrue(goal.canUse(), "Expected the pedestal recipe to be selected");
        goal.start();
        goal.tick();
        test.assertTrue(setup.tile.isCraftingDone(), "Expected one ingredient trip to prepare the whole batch");
        test.assertTrue(((IWixieStack) setup.tile).ars_additions$getBatchCrafts() == crafts, "Unexpected batch size");
    }

    private static void roundTrip(GameTestHelper test, WixieCauldronTile tile) {
        var registries = test.getLevel().registryAccess();
        tile.loadWithComponents(tile.saveWithoutMetadata(registries), registries);
    }

    private static int dropped(GameTestHelper test, Item item) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(CAULDRON)).inflate(2),
                entity -> entity.getItem().is(item)).stream().mapToInt(entity -> entity.getItem().getCount()).sum();
    }

    private record Setup(WixieCauldronTile tile, SourceJarTile jar, EntityWixie wixie, ChestBlockEntity inputs, ChestBlockEntity outputs) {}
}
