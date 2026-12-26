package io.github.eps0labs.pocketstack.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.eps0labs.pocketstack.PocketStack;
import io.github.eps0labs.pocketstack.config.PinnedSlotsStore;
import io.github.eps0labs.pocketstack.domain.FlyingItemAnimationTracker;
import io.github.eps0labs.pocketstack.network.QuickStackFeedbackPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;

public class PocketStackClient implements ClientModInitializer {
    private static PinnedSlotsStore pinnedSlotsStore;
    private static PocketStackClientController controller;
    private static KeyMapping quickStackKey;

    @Override
    public void onInitializeClient() {
        Path pinsPath = FabricLoader.getInstance().getConfigDir().resolve(PinnedSlotsStore.FILE_NAME);
        pinnedSlotsStore = new PinnedSlotsStore(pinsPath, PocketStack.LOGGER);
        pinnedSlotsStore.load();

        controller = new PocketStackClientController(
            pinnedSlotsStore,
            new FlyingItemAnimationTracker<ItemStack>(),
            PocketStack::getConfig
        );

        KeyMapping.Category keyCategory = KeyMapping.Category.register(PocketStack.id("general"));
        quickStackKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.pocketstack.quick_stack",
            InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(),
            keyCategory
        ));

        ClientPlayNetworking.registerGlobalReceiver(
            QuickStackFeedbackPayload.TYPE,
            (payload, context) -> context.client().execute(
                () -> controller.handleFeedback(context.client(), payload)
            )
        );

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> controller.onDisconnect());

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.gui.screen() != null || client.player == null) {
                while (quickStackKey.consumeClick()) {
                    // Drain clicks captured while a screen is open to prevent double-firing
                }
                return;
            }
            if (quickStackKey.consumeClick()) {
                while (quickStackKey.consumeClick()) {
                    // Collapse rapid repeat clicks within the same tick
                }
                controller.requestQuickStack(client);
            }
        });

        PocketStackScreenHandler.register(controller, quickStackKey);
        FlyingItemWorldRenderer.register(controller);

        PocketStack.LOGGER.info(
            "PocketStack client initialized ({} pinned slot(s) loaded)",
            pinnedSlotsStore.getPinnedSlots().size()
        );
    }

    public static PinnedSlotsStore getPinnedSlotsStore() {
        return pinnedSlotsStore;
    }

    public static PocketStackClientController getController() {
        return controller;
    }
}
