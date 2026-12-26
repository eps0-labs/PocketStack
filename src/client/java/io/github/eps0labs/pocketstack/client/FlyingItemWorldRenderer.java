package io.github.eps0labs.pocketstack.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.eps0labs.pocketstack.domain.BezierPoint;
import io.github.eps0labs.pocketstack.domain.FlyingItemAnimationTracker;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class FlyingItemWorldRenderer {
    private static final RenderStateDataKey<List<ExtractedFlyingItem>> FLYING_ITEMS_KEY =
        RenderStateDataKey.create(() -> "pocketstack:flying_items");

    private FlyingItemWorldRenderer() {
    }

    public static void register(PocketStackClientController controller) {
        Objects.requireNonNull(controller, "controller");

        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            List<FlyingItemAnimationTracker.ActiveSample<ItemStack>> samples = controller.sampleActiveAnimations();
            if (samples.isEmpty()) {
                return;
            }

            ClientLevel level = context.level();
            ItemModelResolver resolver = Minecraft.getInstance().getItemModelResolver();
            List<ExtractedFlyingItem> extracted = new ArrayList<>(samples.size());

            for (int i = 0; i < samples.size(); i++) {
                FlyingItemAnimationTracker.ActiveSample<ItemStack> sample = samples.get(i);
                ItemStack stack = sample.payload();
                if (stack == null || stack.isEmpty()) {
                    continue;
                }

                ItemStackRenderState itemState = new ItemStackRenderState();
                resolver.updateForTopItem(itemState, stack, ItemDisplayContext.GROUND, level, null, i);
                if (itemState.isEmpty()) {
                    continue;
                }

                BezierPoint worldPos = sample.position();
                int lightCoords = LightCoordsUtil.getLightCoords(
                    level,
                    BlockPos.containing(worldPos.x(), worldPos.y(), worldPos.z())
                );
                extracted.add(new ExtractedFlyingItem(
                    itemState,
                    worldPos,
                    sample.scale(),
                    sample.spinDegrees(),
                    lightCoords
                ));
            }

            if (!extracted.isEmpty()) {
                context.levelState().setData(FLYING_ITEMS_KEY, extracted);
            }
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            List<ExtractedFlyingItem> items = context.levelState().getData(FLYING_ITEMS_KEY);
            if (items == null || items.isEmpty()) {
                return;
            }

            Vec3 cameraPos = context.levelState().cameraRenderState.pos;
            PoseStack poseStack = context.poseStack();
            SubmitNodeCollector submitCollector = context.submitNodeCollector();

            for (ExtractedFlyingItem item : items) {
                poseStack.pushPose();
                poseStack.translate(
                    item.worldPos().x() - cameraPos.x,
                    item.worldPos().y() - cameraPos.y,
                    item.worldPos().z() - cameraPos.z
                );
                poseStack.rotateDegrees(Axis.YP, item.spinDegrees());
                poseStack.scale(item.scale(), item.scale(), item.scale());
                item.itemState().submit(
                    poseStack,
                    submitCollector,
                    item.lightCoords(),
                    OverlayTexture.NO_OVERLAY,
                    0
                );
                poseStack.popPose();
            }
        });
    }

    private record ExtractedFlyingItem(
        ItemStackRenderState itemState,
        BezierPoint worldPos,
        float scale,
        float spinDegrees,
        int lightCoords
    ) {
    }
}
