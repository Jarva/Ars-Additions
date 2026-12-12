package com.github.jarva.arsadditions.mixin.wixie;

import com.github.jarva.arsadditions.common.util.IWixieOutputStorage;
import com.github.jarva.arsadditions.common.util.IWixieStack;
import com.github.jarva.arsadditions.setup.config.ServerConfig;
import com.hollingsworth.arsnouveau.api.recipe.CraftingManager;
import com.hollingsworth.arsnouveau.api.recipe.IRecipeWrapper;
import com.hollingsworth.arsnouveau.api.recipe.MultiRecipeWrapper;
import com.hollingsworth.arsnouveau.api.item.IWandable;
import com.hollingsworth.arsnouveau.client.particle.ColorPos;
import com.hollingsworth.arsnouveau.client.particle.ParticleColor;
import com.hollingsworth.arsnouveau.common.block.tile.SummoningTile;
import com.hollingsworth.arsnouveau.common.block.tile.WixieCauldronTile;
import com.hollingsworth.arsnouveau.common.crafting.recipes.EnchantingApparatusRecipe;
import com.hollingsworth.arsnouveau.common.util.PortUtil;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Debug(export = true)
@Mixin(WixieCauldronTile.class)
public abstract class WixieCauldronMixin extends SummoningTile implements IWandable, IWixieOutputStorage, IWixieStack {
    @Shadow private ItemStack stackBeingCrafted;
    @Shadow public CraftingManager craftManager;

    @Unique private BlockPos ars_additions$finishedStorage;
    @Unique private final List<ItemStack> ars_additions$helpers = new ArrayList<>();
    @Unique private List<Ingredient> ars_additions$batchIngredients = List.of();
    @Unique private int ars_additions$batchLimit = 1;
    @Unique private int ars_additions$batchCrafts = 1;

    public WixieCauldronMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Unique
    @Override
    public BlockPos ars_additions$getOutputStorage() {
        return ars_additions$finishedStorage;
    }

    @Override
    public void ars_additions$setOutputStorage(BlockPos pos) {
        ars_additions$finishedStorage = pos;
    }

    @Override
    public List<ItemStack> ars_additions$getHelpers() {
        return ars_additions$helpers;
    }

    @Override
    public List<Ingredient> ars_additions$getBatchIngredients() {
        return ars_additions$batchIngredients;
    }

    @Override
    public int ars_additions$getBatchLimit() {
        return Math.min(ars_additions$batchLimit, ars_additions$availableBatchSize());
    }

    @Unique
    private int ars_additions$availableBatchSize() {
        return Math.min(ServerConfig.SERVER.wixie_max_batch_size.get(), 1 + ars_additions$helpers.size());
    }

    @Override
    public int ars_additions$getBatchCrafts() {
        return ars_additions$batchCrafts;
    }

    @Override
    public void ars_additions$finishBatchFetch(int crafts, List<ItemStack> remainders) {
        ars_additions$batchCrafts = Math.max(1, crafts);
        ars_additions$batchIngredients = List.of();
        if (crafts == 0) {
            craftManager = new CraftingManager();
            stackBeingCrafted = ItemStack.EMPTY;
        } else {
            craftManager.neededItems = List.of();
            craftManager.remainingItems = remainders;
        }
        updateBlock();
    }

    @Inject(method = "rotateCraft", at = @At("HEAD"))
    private void resetBatch(CallbackInfo ci) {
        ars_additions$batchIngredients = List.of();
        ars_additions$batchLimit = 1;
        ars_additions$batchCrafts = 1;
    }

    @WrapOperation(method = "rotateCraft", at = @At(value = "INVOKE", target = "Lcom/hollingsworth/arsnouveau/api/recipe/MultiRecipeWrapper;canCraft(Ljava/util/Map;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Lcom/hollingsworth/arsnouveau/api/recipe/IRecipeWrapper$InstructionsForRecipe;"))
    private IRecipeWrapper.InstructionsForRecipe captureBatchRecipe(MultiRecipeWrapper wrapper, Map<Item, Integer> counts, Level world, BlockPos pos, Operation<IRecipeWrapper.InstructionsForRecipe> original) {
        var instructions = original.call(wrapper, counts, world, pos);
        int batchSize = instructions == null ? 1 : ars_additions$availableBatchSize();
        if (batchSize > 1) {
            var recipe = instructions.recipe();
            var type = recipe.iRecipe;
            if ((type instanceof ShapedRecipe || type instanceof ShapelessRecipe
                    || (type != null && type.getClass() == EnchantingApparatusRecipe.class))
                    && !recipe.recipeIngredients.isEmpty()
                    && recipe.recipeIngredients.size() == instructions.itemsNeeded().size()
                    && recipe.recipeIngredients.stream().allMatch(Ingredient::isSimple)) {
                ars_additions$batchIngredients = List.copyOf(recipe.recipeIngredients);
                ars_additions$batchLimit = batchSize;
            }
        }
        return instructions;
    }

    @Override
    public void onFinishedConnectionFirst(@Nullable BlockPos storedPos, @Nullable LivingEntity storedEntity, Player playerEntity) {
        if (storedPos == null || level == null) return;

        IItemHandler itemHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, storedPos, null);
        if (itemHandler == null) return;

        if (storedPos.equals(ars_additions$finishedStorage)) {
            ars_additions$finishedStorage = null;
            PortUtil.sendMessage(playerEntity, Component.translatable("chat.ars_additions.wixie_cauldron.storage.cleared"));
        } else {
            ars_additions$finishedStorage = storedPos.immutable();
            PortUtil.sendMessage(playerEntity, Component.translatable("chat.ars_additions.wixie_cauldron.storage.set"));
        }
        updateBlock();
    }

    @Inject(method = "onWanded", at = @At(value = "HEAD"))
    private void clearStoragePosition(Player playerEntity, CallbackInfo ci) {
        if (ars_additions$finishedStorage != null) {
            ars_additions$finishedStorage = null;
            PortUtil.sendMessage(playerEntity, Component.translatable("chat.ars_additions.wixie_cauldron.storage.cleared"));
        }
    }

    @Inject(method = "getTooltip", at = @At(value = "TAIL"))
    private void addTooltipLine(List<Component> tooltip, CallbackInfo ci) {
        if (ars_additions$finishedStorage != null) {
            tooltip.add(Component.translatable("tooltip.ars_additions.wixie_cauldron.storage"));
        }
    }

    @Inject(method = "getWandHighlight", at = @At(value = "TAIL"))
    private void addWandHighlight(List<ColorPos> list, CallbackInfoReturnable<List<ColorPos>> cir) {
        if (ars_additions$finishedStorage != null) {
            list.add(ColorPos.centered(ars_additions$finishedStorage, ParticleColor.TO_HIGHLIGHT));
        }
    }

    @Inject(method = "saveAdditional", at = @At(value = "TAIL"))
    private void saveWixieAdditions(CompoundTag compound, HolderLookup.Provider pRegistries, CallbackInfo ci) {
        if (ars_additions$finishedStorage != null) {
            compound.put("FinishedStorage", NbtUtils.writeBlockPos(ars_additions$finishedStorage));
        }
        if (!ars_additions$helpers.isEmpty()) {
            ListTag helpers = new ListTag();
            for (ItemStack helper : ars_additions$helpers) {
                helpers.add(helper.save(pRegistries));
            }
            compound.put("ArsAdditionsWixieHelpers", helpers);
        }
        if (!ars_additions$batchIngredients.isEmpty()) {
            Ingredient.LIST_CODEC_NONEMPTY.encodeStart(pRegistries.createSerializationContext(NbtOps.INSTANCE), ars_additions$batchIngredients)
                    .result().ifPresent(tag -> compound.put("ArsAdditionsBatchIngredients", tag));
            compound.putInt("ArsAdditionsBatchLimit", ars_additions$batchLimit);
        }
        if (ars_additions$batchCrafts > 1) {
            compound.putInt("ArsAdditionsBatchCrafts", ars_additions$batchCrafts);
        }
    }

    @Inject(method = "loadAdditional", at = @At(value = "TAIL"))
    private void loadWixieAdditions(CompoundTag compound, HolderLookup.Provider pRegistries, CallbackInfo ci) {
        ars_additions$finishedStorage = NbtUtils.readBlockPos(compound, "FinishedStorage").orElse(null);
        ars_additions$helpers.clear();
        for (Tag tag : compound.getList("ArsAdditionsWixieHelpers", Tag.TAG_COMPOUND)) {
            ItemStack.parse(pRegistries, tag).filter(stack -> stack.is(ItemsRegistry.WIXIE_CHARM.get()))
                    .ifPresent(stack -> ars_additions$helpers.add(stack.copyWithCount(1)));
        }
        Tag ingredients = compound.get("ArsAdditionsBatchIngredients");
        ars_additions$batchIngredients = ingredients == null ? List.of()
                : Ingredient.LIST_CODEC_NONEMPTY.parse(pRegistries.createSerializationContext(NbtOps.INSTANCE), ingredients)
                        .result().orElseGet(List::of);
        ars_additions$batchLimit = Math.clamp(compound.getInt("ArsAdditionsBatchLimit"), 1, ServerConfig.MAX_WIXIE_BATCH_SIZE);
        ars_additions$batchCrafts = Math.clamp(compound.getInt("ArsAdditionsBatchCrafts"), 1, ServerConfig.MAX_WIXIE_BATCH_SIZE);
    }
}
