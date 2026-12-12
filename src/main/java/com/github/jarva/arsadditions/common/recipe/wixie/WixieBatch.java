package com.github.jarva.arsadditions.common.recipe.wixie;

import com.hollingsworth.arsnouveau.api.util.SourceUtil;
import com.hollingsworth.arsnouveau.common.block.tile.WixieCauldronTile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

public final class WixieBatch {
    private static final int SOURCE_PER_CRAFT = 50;
    private static final int SOURCE_RANGE = 6;

    private WixieBatch() {}

    public static Result fetch(ServerLevel level, WixieCauldronTile tile, List<Ingredient> ingredients, int limit) {
        List<Visual> visuals = new ArrayList<>();
        List<ItemStack> remainders = new ArrayList<>();
        int crafts = 0;
        for (List<Slot> craft : plan(level, tile, ingredients, limit)) {
            List<PaidInput> taken = new ArrayList<>();
            for (Slot slot : craft) {
                ItemStack extracted = slot.handler.extractItem(slot.index, 1, false);
                if (!extracted.isEmpty()) taken.add(new PaidInput(slot, extracted));
                if (extracted.getCount() != 1 || !ItemStack.isSameItemSameComponents(extracted, slot.stack)) break;
            }
            boolean complete = taken.size() == ingredients.size() && taken.stream().allMatch(input ->
                    input.stack.getCount() == 1 && ItemStack.isSameItemSameComponents(input.stack, input.slot.stack));
            if (!complete || (crafts > 0 && SourceUtil.takeSourceMultipleWithParticles(tile.getBlockPos(), level, SOURCE_RANGE, SOURCE_PER_CRAFT) == null)) {
                refund(level, tile.getBlockPos(), taken);
                break;
            }
            crafts++;
            for (PaidInput input : taken) {
                ItemStack remainder = input.stack.getCraftingRemainingItem();
                if (!remainder.isEmpty()) remainders.add(remainder);
            }
            PaidInput first = taken.getFirst();
            visuals.add(new Visual(first.slot.pos, first.stack));
        }
        return new Result(crafts, remainders, visuals);
    }

    public static @Nullable BlockPos findFirstInput(ServerLevel level, WixieCauldronTile tile, List<Ingredient> ingredients) {
        var crafts = plan(level, tile, ingredients, 1);
        return crafts.isEmpty() ? null : crafts.getFirst().getFirst().pos;
    }

    private static List<List<Slot>> plan(ServerLevel level, WixieCauldronTile tile, List<Ingredient> ingredients, int limit) {
        if (ingredients.isEmpty() || limit < 1) return List.of();
        int perCraft = ingredients.size();
        int maxUnits = perCraft * limit;
        List<Slot> units = new ArrayList<>();
        for (BlockPos pos : new LinkedHashSet<>(tile.getInventories())) {
            if (!level.hasChunkAt(pos) || level.getBlockEntity(pos) == null) continue;
            IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
            if (handler == null) continue;
            for (int i = 0; i < handler.getSlots(); i++) {
                ItemStack stack = handler.getStackInSlot(i);
                if (stack.isEmpty() || ingredients.stream().noneMatch(ingredient -> ingredient.test(stack))) continue;
                ItemStack simulated = handler.extractItem(i, maxUnits, true);
                if (simulated.isEmpty() || !ItemStack.isSameItemSameComponents(stack, simulated)) continue;
                Slot slot = new Slot(pos.immutable(), handler, i, simulated.copyWithCount(1));
                for (int count = 0; count < Math.min(simulated.getCount(), maxUnits); count++) units.add(slot);
            }
        }

        int[] assigned = new int[units.size()];
        Arrays.fill(assigned, -1);
        int matched = 0;
        while (matched < maxUnits && match(matched, ingredients, units, assigned, new boolean[units.size()])) {
            matched++;
        }
        List<List<Slot>> crafts = new ArrayList<>();
        for (int i = 0; i < matched / perCraft; i++) crafts.add(new ArrayList<>(perCraft));
        for (int i = 0; i < units.size(); i++) {
            if (assigned[i] >= 0 && assigned[i] / perCraft < crafts.size()) {
                crafts.get(assigned[i] / perCraft).add(units.get(i));
            }
        }
        return crafts;
    }

    private static boolean match(int ingredient, List<Ingredient> ingredients, List<Slot> units, int[] assigned, boolean[] visited) {
        Ingredient required = ingredients.get(ingredient % ingredients.size());
        for (int i = 0; i < units.size(); i++) {
            if (visited[i] || !required.test(units.get(i).stack)) continue;
            visited[i] = true;
            if (assigned[i] < 0 || match(assigned[i], ingredients, units, assigned, visited)) {
                assigned[i] = ingredient;
                return true;
            }
        }
        return false;
    }

    private static void refund(ServerLevel level, BlockPos cauldron, List<PaidInput> taken) {
        for (PaidInput input : taken.reversed()) {
            ItemStack left = input.slot.handler.insertItem(input.slot.index, input.stack, false);
            if (!left.isEmpty()) Containers.dropItemStack(level, cauldron.getX() + 0.5, cauldron.getY() + 1, cauldron.getZ() + 0.5, left);
        }
    }

    private record Slot(BlockPos pos, IItemHandler handler, int index, ItemStack stack) {}

    private record PaidInput(Slot slot, ItemStack stack) {}

    public record Visual(BlockPos pos, ItemStack stack) {}

    public record Result(int crafts, List<ItemStack> remainders, List<Visual> visuals) {}
}
