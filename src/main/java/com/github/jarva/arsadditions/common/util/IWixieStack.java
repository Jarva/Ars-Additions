package com.github.jarva.arsadditions.common.util;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.List;

public interface IWixieStack {
    List<ItemStack> ars_additions$getHelpers();

    List<Ingredient> ars_additions$getBatchIngredients();

    int ars_additions$getBatchLimit();

    int ars_additions$getBatchCrafts();

    void ars_additions$finishBatchFetch(int crafts, List<ItemStack> remainders);
}
