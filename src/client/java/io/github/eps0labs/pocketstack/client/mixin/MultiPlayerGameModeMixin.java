package io.github.eps0labs.pocketstack.client.mixin;

import io.github.eps0labs.pocketstack.client.PocketStackClient;
import io.github.eps0labs.pocketstack.client.PocketStackClientController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void pocketstack$guardPinnedHotbarDrop(LocalPlayer player, boolean dropFullStack, CallbackInfo ci) {
        PocketStackClientController controller = PocketStackClient.getController();
        if (controller != null && controller.shouldBlockHotbarDrop(Minecraft.getInstance(), player)) {
            ci.cancel();
        }
    }
}
