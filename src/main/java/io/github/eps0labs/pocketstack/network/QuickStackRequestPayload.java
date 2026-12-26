package io.github.eps0labs.pocketstack.network;

import io.github.eps0labs.pocketstack.PocketStack;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record QuickStackRequestPayload(long pinnedSlotBitmask) implements CustomPacketPayload {
    public static final long VALID_PIN_MASK = (1L << 36) - 1L;

    public static final CustomPacketPayload.Type<QuickStackRequestPayload> TYPE =
        new CustomPacketPayload.Type<>(PocketStack.id("quick_stack_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuickStackRequestPayload> STREAM_CODEC =
        StreamCodec.composite(
            ByteBufCodecs.VAR_LONG,
            QuickStackRequestPayload::pinnedSlotBitmask,
            QuickStackRequestPayload::new
        );

    public QuickStackRequestPayload {
        pinnedSlotBitmask = sanitizeBitmask(pinnedSlotBitmask);
    }

    public static long sanitizeBitmask(long rawBitmask) {
        return rawBitmask & VALID_PIN_MASK;
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
