package com.github.jarva.arsadditions.mixin.wixie;

import com.github.jarva.arsadditions.common.util.IWixieStack;
import com.github.jarva.arsadditions.common.util.IWixieStackVisuals;
import com.github.jarva.arsadditions.setup.config.ServerConfig;
import com.hollingsworth.arsnouveau.common.block.tile.WixieCauldronTile;
import com.hollingsworth.arsnouveau.common.entity.EntityWixie;
import com.hollingsworth.arsnouveau.common.items.data.PersistentFamiliarData;
import com.hollingsworth.arsnouveau.setup.registry.DataComponentRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Mixin(EntityWixie.class)
public abstract class EntityWixieMixin implements IWixieStackVisuals {
    @Unique private static final EntityDataAccessor<String> ars_additions$HELPER_COLORS =
            SynchedEntityData.defineId(EntityWixie.class, EntityDataSerializers.STRING);

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void defineHelperColors(SynchedEntityData.Builder builder, CallbackInfo ci) {
        builder.define(ars_additions$HELPER_COLORS, "");
    }

    @Override
    public String ars_additions$getHelperColors() {
        return ((EntityWixie) (Object) this).getEntityData().get(ars_additions$HELPER_COLORS);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void syncHelpers(CallbackInfo ci) {
        EntityWixie wixie = (EntityWixie) (Object) this;
        if (!wixie.level().isClientSide() && wixie.tickCount % 20 == 0 && wixie.cauldronPos != null
                && wixie.level().getBlockEntity(wixie.cauldronPos) instanceof IWixieStack stack) {
            ars_additions$syncColors(wixie, stack.ars_additions$getHelpers());
        }
    }

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void handleStacking(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (hand != InteractionHand.MAIN_HAND) return;
        ItemStack held = player.getItemInHand(hand);
        boolean install = held.is(ItemsRegistry.WIXIE_CHARM.get());
        boolean remove = held.isEmpty() && player.isShiftKeyDown();
        if (!install && !remove) return;

        EntityWixie wixie = (EntityWixie) (Object) this;
        if (wixie.level().isClientSide() || wixie.cauldronPos == null
                || !(wixie.level().getBlockEntity(wixie.cauldronPos) instanceof WixieCauldronTile tile)
                || !(tile instanceof IWixieStack stack)) return;

        List<ItemStack> helpers = stack.ars_additions$getHelpers();
        if (install) {
            int maxBatchSize = ServerConfig.SERVER.wixie_max_batch_size.get();
            if (helpers.size() >= maxBatchSize - 1) {
                player.displayClientMessage(Component.translatable("chat.ars_additions.wixie_stack.full", maxBatchSize), true);
                cir.setReturnValue(InteractionResult.CONSUME);
                return;
            }
            helpers.add(player.hasInfiniteMaterials() ? held.copyWithCount(1) : held.split(1));
        } else {
            if (helpers.isEmpty()) return;
            ItemStack charm = helpers.removeLast();
            if (!player.addItem(charm)) player.drop(charm, false);
        }
        tile.updateBlock();
        ars_additions$syncColors(wixie, helpers);
        cir.setReturnValue(InteractionResult.SUCCESS);
    }

    @Unique
    private static void ars_additions$syncColors(EntityWixie wixie, List<ItemStack> helpers) {
        String colors = helpers.stream().map(charm -> {
            String color = charm.getOrDefault(DataComponentRegistry.PERSISTENT_FAMILIAR_DATA, new PersistentFamiliarData()).color();
            if (color == null) return "blue";
            color = color.toLowerCase(Locale.ROOT);
            return Arrays.asList(EntityWixie.COLORS).contains(color) ? color : "blue";
        }).collect(Collectors.joining(","));
        wixie.getEntityData().set(ars_additions$HELPER_COLORS, colors);
    }
}
