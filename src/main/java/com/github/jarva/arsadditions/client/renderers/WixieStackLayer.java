package com.github.jarva.arsadditions.client.renderers;

import com.github.jarva.arsadditions.common.util.IWixieStackVisuals;
import com.hollingsworth.arsnouveau.ArsNouveau;
import com.hollingsworth.arsnouveau.common.entity.EntityWixie;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

public class WixieStackLayer extends GeoRenderLayer<EntityWixie> {
    public WixieStackLayer(GeoRenderer<EntityWixie> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack pose, EntityWixie wixie, BakedGeoModel model, RenderType renderType,
                       MultiBufferSource buffers, VertexConsumer vertices, float partialTick, int light, int overlay) {
        if (!(wixie instanceof IWixieStackVisuals stack) || wixie.isInvisible()) return;
        String colors = stack.ars_additions$getHelperColors();
        if (colors.isEmpty()) return;

        String[] helpers = colors.split(",");
        for (int i = 0; i < helpers.length; i++) {
            var texture = EntityWixie.TEXTURES.computeIfAbsent(helpers[i],
                    color -> ArsNouveau.prefix("textures/entity/wixie_" + color + ".png"));
            var helperType = getRenderer().getRenderType(wixie, texture, buffers, partialTick);
            if (helperType == null) continue;
            pose.pushPose();
            pose.translate(0, 0.48 * (i + 1), 0);
            getRenderer().reRender(model, pose, buffers, wixie, helperType, buffers.getBuffer(helperType), partialTick, light, overlay, -1);
            pose.popPose();
        }
    }
}
