package com.github.jarva.arsadditions.common.ritual;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.common.item.data.WayfinderData;
import com.github.jarva.arsadditions.common.recipe.LocateStructureRecipe;
import com.github.jarva.arsadditions.common.util.LangUtil;
import com.github.jarva.arsadditions.server.util.AsyncLocator;
import com.github.jarva.arsadditions.server.util.RitualStructureSearch;
import com.github.jarva.arsadditions.setup.registry.AddonDataComponentRegistry;
import com.github.jarva.arsadditions.setup.registry.AddonItemRegistry;
import com.github.jarva.arsadditions.setup.registry.recipes.LocateStructureRegistry;
import com.hollingsworth.arsnouveau.api.registry.RitualRegistry;
import com.hollingsworth.arsnouveau.api.ritual.AbstractRitual;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import com.hollingsworth.arsnouveau.common.util.PortUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Optional;
import java.util.concurrent.CancellationException;

public class RitualLocateStructure extends AbstractRitual {
    private static final String FAILED = "chat.ars_additions.ritual_locate_structure.failed";
    private static final String NOT_FOUND = "chat.ars_additions.ritual_locate_structure.not_found";
    public static final ResourceLocation RESOURCE_LOCATION = ArsAdditions.prefix("ritual_locate_structure");

    private RitualBrazierTile owner;
    private AsyncLocator.LocateTask<Boolean> lookup;

    private Optional<LocateStructureRecipe> getRecipe() {
        return LocateStructureRegistry.INSTANCE.getRecipes().stream()
                .filter(recipe -> recipe.value().matches(getConsumedItems())).findFirst().map(RecipeHolder::value);
    }

    private boolean isActive(ServerLevel level) {
        return owner != null && owner.getLevel() == level && !owner.isRemoved() && owner.ritual == this && isRunning();
    }

    private boolean dispenseItem(ServerLevel level, ItemStack stack) {
        BlockPos pos = owner.getBlockPos();
        ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, stack);
        entity.setDefaultPickUpDelay();
        return level.addFreshEntity(entity);
    }

    private void finish() {
        setFinished();
        getConsumedItems().clear();
        owner.setChanged();
    }

    private void fail(ServerLevel level, @Nullable Player player, String reason) {
        var refund = new ArrayList<>(getConsumedItems());
        finish();
        for (ItemStack augment : refund) dispenseItem(level, augment);
        dispenseItem(level, new ItemStack(RitualRegistry.getRitualItemMap().get(getRegistryName())));
        PortUtil.sendMessageNoSpam(player, Component.translatable(reason));
    }

    @Override
    public void onStart(@Nullable Player player) {
        if (tile == null || !(tile.getLevel() instanceof ServerLevel level)) return;
        owner = tile;
        try {
            var recipe = getRecipe().orElse(null);
            if (recipe == null) {
                fail(level, player, FAILED);
                return;
            }
            var targets = recipe.getStructureHolder(level).orElse(null);
            if (targets == null) {
                fail(level, player, NOT_FOUND);
                return;
            }

            super.onStart(player);
            owner.setChanged();
            lookup = RitualStructureSearch.locate(level, targets, owner.getBlockPos(), recipe.getRadius(), recipe.getSkipExisting(),
                    () -> isActive(level), (pos, structure) -> deliver(level, pos, structure));
        } catch (RuntimeException error) {
            ArsAdditions.LOGGER.warn("Unable to start Locate Structure ritual at {}", owner.getBlockPos(), error);
            if (!isDone()) fail(level, player, FAILED);
            return;
        }
        lookup.completableFuture().whenComplete((delivered, error) -> {
            if (Boolean.TRUE.equals(delivered) || error instanceof CancellationException) return;
            level.getServer().execute(() -> {
                if (!isActive(level)) return;
                if (error != null) {
                    ArsAdditions.LOGGER.warn("Locate Structure ritual failed at {}", owner.getBlockPos(), error);
                }
                Player recipient = playerUUID == null ? null : level.getServer().getPlayerList().getPlayer(playerUUID);
                fail(level, recipient, error == null ? NOT_FOUND : FAILED);
            });
        });
    }

    private boolean deliver(ServerLevel level, BlockPos pos, Holder<Structure> structure) {
        ItemStack wayfinder = new ItemStack(AddonItemRegistry.WAYFINDER.get());
        structure.unwrapKey().ifPresent(key -> wayfinder.set(AddonDataComponentRegistry.WAYFINDER_DATA,
                new WayfinderData(LangUtil.toTitleCase(key.location().getPath()))));
        wayfinder.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(level.dimension(), pos)), false));
        if (!dispenseItem(level, wayfinder)) return false;
        finish();
        return true;
    }

    @Override
    public void read(HolderLookup.Provider provider, CompoundTag tag) {
        super.read(provider, tag);
        owner = tile;
    }

    @Override
    protected void tick() {
        if (lookup == null && owner != null && owner.getLevel() instanceof ServerLevel level && isActive(level)) {
            fail(level, null, FAILED);
        }
    }

    public void cancelPendingSearch() {
        if (lookup != null) {
            lookup.cancel();
            lookup = null;
        }
    }

    @Override
    public void onDestroy() {
        if (owner != null && owner.getLevel() instanceof ServerLevel level && isActive(level)) {
            cancelPendingSearch();
            fail(level, null, FAILED);
        }
    }

    @Override
    public boolean canStart(@Nullable Player player) {
        return !isDone() && getRecipe().isPresent();
    }

    @Override
    public boolean canConsumeItem(ItemStack stack) {
        if (isDone() || stack.isEmpty()) return false;
        var candidate = new ArrayList<>(getConsumedItems());
        candidate.add(stack);
        return LocateStructureRegistry.INSTANCE.getRecipes().stream()
                .anyMatch(recipe -> recipe.value().matchesPartial(candidate));
    }

    @Override
    public String getLangName() {
        return "Locate Structure";
    }

    @Override
    public String getLangDescription() {
        return "Locate a nearby structure based on the augments.";
    }

    @Override
    public ResourceLocation getRegistryName() {
        return RESOURCE_LOCATION;
    }
}
