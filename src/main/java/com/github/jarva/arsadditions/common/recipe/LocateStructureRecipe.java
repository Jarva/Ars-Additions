package com.github.jarva.arsadditions.common.recipe;

import com.github.jarva.arsadditions.common.item.data.ExplorationScrollData;
import com.github.jarva.arsadditions.common.util.LangUtil;
import com.github.jarva.arsadditions.common.util.codec.ResourceOrTag;
import com.github.jarva.arsadditions.setup.registry.AddonRecipeRegistry;
import com.hollingsworth.arsnouveau.common.crafting.recipes.CheatSerializer;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class LocateStructureRecipe implements Recipe<RecipeInput> {
    public static final int MAX_SEARCH_RADIUS = 128;
    public static final int BLOCKS_PER_RADIUS = 512;

    private final NonNullList<Ingredient> ingredients;
    private final ResourceLocation id;
    private final List<ResourceOrTag<Item>> augments;
    private final ResourceOrTag<Structure> structure;
    private final boolean skipKnownStructures;
    private final int radius;

    public LocateStructureRecipe(ResourceLocation id, List<ResourceOrTag<Item>> augments, ResourceOrTag<Structure> structure, int radius, boolean skipKnownStructures) {
        this.id = id;
        this.augments = augments;
        this.structure = structure;
        this.radius = radius;
        this.skipKnownStructures = skipKnownStructures;

        this.ingredients = NonNullList.of(Ingredient.EMPTY, augments.stream()
                .map(augment -> augment.map(Ingredient::of, key -> Ingredient.of(BuiltInRegistries.ITEM.get(key))).orElseThrow())
                .toArray(Ingredient[]::new));
    }

    public boolean matches(List<ItemStack> input) {
        return input.size() == ingredients.size() && matchesPartial(input);
    }

    public boolean matchesPartial(List<ItemStack> input) {
        if (input.size() > ingredients.size()) return false;
        int[] assigned = new int[ingredients.size()];
        Arrays.fill(assigned, -1);
        for (int i = 0; i < input.size(); i++) {
            if (!assign(input, i, assigned, new boolean[ingredients.size()])) return false;
        }
        return true;
    }

    private boolean assign(List<ItemStack> input, int item, int[] assigned, boolean[] visited) {
        for (int slot = 0; slot < ingredients.size(); slot++) {
            if (visited[slot] || !ingredients.get(slot).test(input.get(item))) continue;
            visited[slot] = true;
            if (assigned[slot] < 0 || assign(input, assigned[slot], assigned, visited)) {
                assigned[slot] = item;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean matches(RecipeInput recipeInput, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(RecipeInput recipeInput, HolderLookup.Provider provider) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int i, int i1) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider provider) {
        return ItemStack.EMPTY;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return ingredients;
    }

    private List<ResourceOrTag<Item>> getAugments() {
        return augments;
    }

    public ResourceOrTag<Structure> getStructure() {
        return structure;
    }

    public Component getName() {
        return structure.map(key -> key.location().getPath(), tag -> tag.location().getPath())
            .map(LangUtil::toTitleCase)
            .orElse(Component.empty());
    }

    public Optional<HolderSet<Structure>> getStructureHolder(ServerLevel level) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return structure.tag().<HolderSet<Structure>>flatMap(registry::getTag)
                .or(() -> structure.key().flatMap(registry::getHolder).map(HolderSet::direct))
                .filter(holders -> holders.size() > 0);
    }

    private static <T> DataResult<ResourceOrTag<T>> validateReference(ResourceOrTag<T> reference) {
        return reference.key().isPresent() == reference.tag().isPresent()
                ? DataResult.error(() -> "Expected exactly one of 'key' or 'tag'")
                : DataResult.success(reference);
    }

    private static DataResult<ResourceOrTag<Item>> validateAugment(ResourceOrTag<Item> reference) {
        return validateReference(reference).flatMap(augment ->
                augment.key().filter(key -> BuiltInRegistries.ITEM.getOptional(key.location()).isEmpty()).isPresent()
                        ? DataResult.error(() -> "Unknown augment item: " + augment.key().orElseThrow().location())
                        : DataResult.success(augment));
    }

    public ResourceLocation getId() {
        return id;
    }

    public int getRadius() {
        return radius;
    }

    public boolean getSkipExisting() {
        return skipKnownStructures;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return AddonRecipeRegistry.LOCATE_STRUCTURE_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return AddonRecipeRegistry.LOCATE_STRUCTURE_TYPE.get();
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    public static class Serializer implements RecipeSerializer<LocateStructureRecipe> {
        public static final MapCodec<LocateStructureRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(LocateStructureRecipe::getId),
                ResourceOrTag.ITEM_CODEC.codec().validate(LocateStructureRecipe::validateAugment).listOf().fieldOf("augments").forGetter(LocateStructureRecipe::getAugments),
                ResourceOrTag.STRUCTURE_CODEC.codec().validate(LocateStructureRecipe::validateReference).fieldOf("structure").forGetter(LocateStructureRecipe::getStructure),
                Codec.intRange(1, MAX_SEARCH_RADIUS).optionalFieldOf("radius", ExplorationScrollData.DEFAULT_SEARCH_RADIUS).forGetter(LocateStructureRecipe::getRadius),
                Codec.BOOL.optionalFieldOf("skip_known_structures", ExplorationScrollData.DEFAULT_SKIP_EXISTING).forGetter(LocateStructureRecipe::getSkipExisting)
        ).apply(instance, LocateStructureRecipe::new));

        @Override
        public MapCodec<LocateStructureRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, LocateStructureRecipe> streamCodec() {
            return CheatSerializer.create(CODEC);
        }
    }
}
