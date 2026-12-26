package io.github.eps0labs.pocketstack.client;

import io.github.eps0labs.pocketstack.config.PinnedSlotsStore;
import io.github.eps0labs.pocketstack.config.PocketStackConfig;
import io.github.eps0labs.pocketstack.domain.BezierPoint;
import io.github.eps0labs.pocketstack.domain.FlyingItemAnimationTracker;
import io.github.eps0labs.pocketstack.network.QuickStackFeedbackPayload;
import io.github.eps0labs.pocketstack.network.QuickStackRequestPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class PocketStackClientController {
    private static final double PLAYER_CHEST_HEIGHT_OFFSET = 0.9;

    private final PinnedSlotsStore pinnedSlotsStore;
    private final FlyingItemAnimationTracker<ItemStack> animationTracker;
    private final Supplier<PocketStackConfig> configSupplier;
    private final LongSupplier clockMs;

    private volatile long cooldownUntilMs;

    public PocketStackClientController(
        PinnedSlotsStore pinnedSlotsStore,
        FlyingItemAnimationTracker<ItemStack> animationTracker,
        Supplier<PocketStackConfig> configSupplier
    ) {
        this(pinnedSlotsStore, animationTracker, configSupplier, () -> System.nanoTime() / 1_000_000L);
    }

    public PocketStackClientController(
        PinnedSlotsStore pinnedSlotsStore,
        FlyingItemAnimationTracker<ItemStack> animationTracker,
        Supplier<PocketStackConfig> configSupplier,
        LongSupplier clockMs
    ) {
        this.pinnedSlotsStore = Objects.requireNonNull(pinnedSlotsStore, "pinnedSlotsStore");
        this.animationTracker = Objects.requireNonNull(animationTracker, "animationTracker");
        this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier");
        this.clockMs = Objects.requireNonNull(clockMs, "clockMs");
    }

    public PinnedSlotsStore getPinnedSlotsStore() {
        return pinnedSlotsStore;
    }

    public boolean isOnCooldown() {
        return clockMs.getAsLong() < cooldownUntilMs;
    }

    public boolean canSendQuickStack(Minecraft minecraft) {
        return minecraft != null
            && minecraft.player != null
            && !minecraft.player.isSpectator()
            && ClientPlayNetworking.canSend(QuickStackRequestPayload.TYPE);
    }

    public boolean requestQuickStack(Minecraft minecraft) {
        if (!canSendQuickStack(minecraft)) {
            return false;
        }
        if (isOnCooldown()) {
            return false;
        }

        PocketStackConfig config = configSupplier.get();
        cooldownUntilMs = clockMs.getAsLong() + config.cooldownMs();
        ClientPlayNetworking.send(new QuickStackRequestPayload(pinnedSlotsStore.toBitmask()));
        return true;
    }

    public void handleFeedback(Minecraft minecraft, QuickStackFeedbackPayload payload) {
        if (minecraft == null || payload == null) {
            return;
        }

        PocketStackConfig config = configSupplier.get();
        if (payload.totalItemsMoved() > 0) {
            PocketStackClientSounds.playTransferSuccess(minecraft, config);
        } else {
            PocketStackClientSounds.playNothingMatched(minecraft, config);
        }

        if (!config.enableFlyingVisuals() || payload.trails().isEmpty() || minecraft.player == null) {
            return;
        }

        Vec3 playerPos = minecraft.player.position();
        BezierPoint origin = new BezierPoint(
            playerPos.x,
            playerPos.y + PLAYER_CHEST_HEIGHT_OFFSET,
            playerPos.z
        );

        List<FlyingItemAnimationTracker.SpawnSpec<ItemStack>> specs = new ArrayList<>(payload.trails().size());
        for (QuickStackFeedbackPayload.VisualTrailEntry entry : payload.trails()) {
            BlockPos targetPos = entry.targetPos();
            BezierPoint targetCenter = new BezierPoint(
                targetPos.getX() + 0.5,
                targetPos.getY() + 0.5,
                targetPos.getZ() + 0.5
            );
            specs.add(new FlyingItemAnimationTracker.SpawnSpec<>(entry.displayStack().copyWithCount(1), targetCenter));
        }

        animationTracker.spawnBatch(origin, specs, clockMs.getAsLong());
    }

    public boolean togglePin(Minecraft minecraft, int containerSlot) {
        if (!PinnedSlotsStore.isValidSlotIndex(containerSlot)) {
            return false;
        }
        boolean nowPinned = pinnedSlotsStore.toggle(containerSlot);
        pinnedSlotsStore.save();
        PocketStackClientSounds.playPinToggle(minecraft, configSupplier.get(), nowPinned);
        return true;
    }

    public boolean isSlotPinned(int containerSlot) {
        return PinnedSlotsStore.isValidSlotIndex(containerSlot) && pinnedSlotsStore.isPinned(containerSlot);
    }

    public boolean shouldBlockHotbarDrop(Minecraft minecraft, LocalPlayer player) {
        if (player == null || player.isSpectator()) {
            return false;
        }
        PocketStackConfig config = configSupplier.get();
        if (!config.blockDropOnPinnedSlots()) {
            return false;
        }
        if (player.getInventory().getSelectedItem().isEmpty()) {
            return false;
        }
        int selectedSlot = player.getInventory().getSelectedSlot();
        if (!isSlotPinned(selectedSlot)) {
            return false;
        }
        PocketStackClientSounds.playDropBlocked(minecraft, config);
        return true;
    }

    public boolean shouldBlockContainerSlotDrop(Minecraft minecraft, int containerSlot, ItemStack stack) {
        PocketStackConfig config = configSupplier.get();
        if (!config.blockDropOnPinnedSlots() || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!isSlotPinned(containerSlot)) {
            return false;
        }
        PocketStackClientSounds.playDropBlocked(minecraft, config);
        return true;
    }

    public List<FlyingItemAnimationTracker.ActiveSample<ItemStack>> sampleActiveAnimations() {
        return animationTracker.sampleActive(clockMs.getAsLong());
    }

    public void onDisconnect() {
        animationTracker.clear();
        cooldownUntilMs = 0L;
    }
}
