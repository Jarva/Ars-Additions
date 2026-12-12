package com.github.jarva.arsadditions.client.renderers.item;

import com.github.jarva.arsadditions.common.entity.MagicCarpetEntity;
import com.github.jarva.arsadditions.setup.registry.AddonEntityRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.lang.ref.WeakReference;

public class MagicCarpetItemRenderer extends BlockEntityWithoutLevelRenderer {
    private final Minecraft minecraft;
    private WeakReference<MagicCarpetEntity> preview = new WeakReference<>(null);

    public MagicCarpetItemRenderer(Minecraft minecraft) {
        super(minecraft.getBlockEntityRenderDispatcher(), minecraft.getEntityModels());
        this.minecraft = minecraft;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        var level = this.minecraft.level;
        if (level == null) {
            return;
        }

        MagicCarpetEntity carpet = this.preview.get();
        if (carpet == null || carpet.level() != level) {
            carpet = new MagicCarpetEntity(AddonEntityRegistry.MAGIC_CARPET_ENTITY.get(), level);
            this.preview = new WeakReference<>(carpet);
        }

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.45F, 0.5F);
        this.minecraft.getEntityRenderDispatcher().getRenderer(carpet).render(carpet, 0.0F, 0.0F, poseStack, buffers, packedLight);
        poseStack.popPose();
    }
}
