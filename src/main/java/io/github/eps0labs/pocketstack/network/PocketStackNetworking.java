package io.github.eps0labs.pocketstack.network;

import io.github.eps0labs.pocketstack.server.QuickStackServerService;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;

public final class PocketStackNetworking {
    private PocketStackNetworking() {
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.serverboundPlay().register(
            QuickStackRequestPayload.TYPE,
            QuickStackRequestPayload.STREAM_CODEC
        );
        PayloadTypeRegistry.clientboundPlay().register(
            QuickStackFeedbackPayload.TYPE,
            QuickStackFeedbackPayload.STREAM_CODEC
        );
    }

    public static void registerServerReceivers(QuickStackServerService service) {
        Objects.requireNonNull(service, "service");

        ServerPlayNetworking.registerGlobalReceiver(
            QuickStackRequestPayload.TYPE,
            (payload, context) -> {
                ServerPlayer player = context.player();
                context.server().execute(() -> service.handleQuickStackRequest(player, payload));
            }
        );

        ServerPlayConnectionEvents.DISCONNECT.register(
            (handler, server) -> service.onPlayerDisconnect(handler.player.getUUID())
        );
    }
}
