package io.github.eps0labs.pocketstack.client.mixin;

import io.github.eps0labs.pocketstack.client.PocketStackScreenHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin {
    @Inject(method = "extractWidgetRenderState", at = @At("RETURN"))
    private void pocketstack$renderSlotPinOverlay(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        SlotWidget self = (SlotWidget) (Object) this;
        if (!self.isVisible() || !self.isActive()) {
            return;
        }
        PocketStackScreenHandler.renderSlotPinOverlay(
            Minecraft.getInstance(),
            self.slot(),
            graphics,
            self.getX() + 1,
            self.getY() + 1
        );
    }
}
