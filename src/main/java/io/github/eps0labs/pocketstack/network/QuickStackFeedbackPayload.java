package io.github.eps0labs.pocketstack.network;

import io.github.eps0labs.pocketstack.PocketStack;
import io.github.eps0labs.pocketstack.config.PocketStackConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record QuickStackFeedbackPayload(
    int totalItemsMoved,
    int affectedContainerCount,
    List<VisualTrailEntry> trails
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<QuickStackFeedbackPayload> TYPE =
        new CustomPacketPayload.Type<>(PocketStack.id("quick_stack_feedback"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuickStackFeedbackPayload> STREAM_CODEC =
        StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            QuickStackFeedbackPayload::totalItemsMoved,
            ByteBufCodecs.VAR_INT,
            QuickStackFeedbackPayload::affectedContainerCount,
            VisualTrailEntry.STREAM_CODEC.apply(ByteBufCodecs.list(PocketStackConfig.MAX_VISUAL_TRAILS)),
            QuickStackFeedbackPayload::trails,
            QuickStackFeedbackPayload::new
        );

    public QuickStackFeedbackPayload {
        totalItemsMoved = Math.max(0, totalItemsMoved);
        affectedContainerCount = Math.max(0, affectedContainerCount);
        Objects.requireNonNull(trails, "trails");

        int limit = Math.min(trails.size(), PocketStackConfig.MAX_VISUAL_TRAILS);
        List<VisualTrailEntry> normalized = new ArrayList<>(limit);
        for (VisualTrailEntry entry : trails) {
            if (normalized.size() >= limit) {
                break;
            }
            if (entry != null && !entry.displayStack().isEmpty()) {
                normalized.add(entry);
            }
        }
        trails = List.copyOf(normalized);
    }

    public static QuickStackFeedbackPayload empty() {
        return new QuickStackFeedbackPayload(0, 0, List.of());
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record VisualTrailEntry(ItemStack displayStack, BlockPos targetPos) {
        public static final StreamCodec<RegistryFriendlyByteBuf, VisualTrailEntry> STREAM_CODEC =
            StreamCodec.composite(
                ItemStack.STREAM_CODEC,
                VisualTrailEntry::displayStack,
                BlockPos.STREAM_CODEC,
                VisualTrailEntry::targetPos,
                VisualTrailEntry::new
            );

        public VisualTrailEntry {
            Objects.requireNonNull(displayStack, "displayStack");
            Objects.requireNonNull(targetPos, "targetPos");
            if (displayStack.isEmpty()) {
                throw new IllegalArgumentException("VisualTrailEntry displayStack must not be empty");
            }
            displayStack = displayStack.copyWithCount(1);
            targetPos = targetPos.immutable();
        }
    }
}
