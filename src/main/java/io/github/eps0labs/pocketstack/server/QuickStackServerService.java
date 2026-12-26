package io.github.eps0labs.pocketstack.server;

import io.github.eps0labs.pocketstack.config.PocketStackConfig;
import io.github.eps0labs.pocketstack.domain.ContainerSnapshot;
import io.github.eps0labs.pocketstack.domain.ItemKey;
import io.github.eps0labs.pocketstack.domain.QuickStackPlanner;
import io.github.eps0labs.pocketstack.domain.QuickStackRuleConfig;
import io.github.eps0labs.pocketstack.domain.SlotSnapshot;
import io.github.eps0labs.pocketstack.domain.TransferOperation;
import io.github.eps0labs.pocketstack.domain.TransferPlan;
import io.github.eps0labs.pocketstack.network.QuickStackFeedbackPayload;
import io.github.eps0labs.pocketstack.network.QuickStackRequestPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

public final class QuickStackServerService {
    private static final int PLAYER_MAIN_INVENTORY_SIZE = 36;

    private final QuickStackPlanner planner;
    private final NearbyContainerScanner scanner;
    private final PlayerCooldownGuard cooldownGuard;
    private final Supplier<PocketStackConfig> configSupplier;

    public QuickStackServerService(
        QuickStackPlanner planner,
        NearbyContainerScanner scanner,
        PlayerCooldownGuard cooldownGuard,
        Supplier<PocketStackConfig> configSupplier
    ) {
        this.planner = Objects.requireNonNull(planner, "planner");
        this.scanner = Objects.requireNonNull(scanner, "scanner");
        this.cooldownGuard = Objects.requireNonNull(cooldownGuard, "cooldownGuard");
        this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier");
    }

    public void handleQuickStackRequest(ServerPlayer player, QuickStackRequestPayload payload) {
        if (player == null || payload == null) {
            return;
        }
        if (player.isRemoved() || !player.isAlive() || player.isDeadOrDying() || player.isSpectator()) {
            return;
        }

        PocketStackConfig config = configSupplier.get();
        if (!cooldownGuard.tryAcquire(player.getUUID(), config.cooldownMs())) {
            return;
        }

        RegistryOps<Tag> registryOps = ItemComponentSignature.createOps(player.level().registryAccess());
        Inventory inventory = player.getInventory();
        List<SlotSnapshot> playerSlots = snapshotPlayerInventory(inventory, registryOps);

        List<NearbyContainerScanner.DiscoveredContainer> discoveredContainers =
            scanner.scan(player, config.searchRadius(), registryOps);
        if (discoveredContainers.isEmpty()) {
            sendFeedback(player, QuickStackFeedbackPayload.empty());
            return;
        }

        List<ContainerSnapshot> containerSnapshots = new ArrayList<>(discoveredContainers.size());
        Map<String, NearbyContainerScanner.DiscoveredContainer> containerById =
            new HashMap<>(discoveredContainers.size());
        for (NearbyContainerScanner.DiscoveredContainer discovered : discoveredContainers) {
            containerSnapshots.add(discovered.snapshot());
            containerById.put(discovered.containerId(), discovered);
        }

        long sanitizedPins = QuickStackRequestPayload.sanitizeBitmask(payload.pinnedSlotBitmask());
        QuickStackRuleConfig rules = new QuickStackRuleConfig(
            config.matchComponentsStrict(),
            config.includeHotbar()
        );
        TransferPlan plan = planner.plan(playerSlots, containerSnapshots, rules, sanitizedPins);
        if (plan.isEmpty()) {
            sendFeedback(player, QuickStackFeedbackPayload.empty());
            return;
        }

        int totalItemsMoved = 0;
        Set<String> affectedContainerIds = new HashSet<>();
        Set<BlockEntity> dirtyBlockEntities = new HashSet<>();
        VisualTrailCollector<ItemKey, BlockPos, QuickStackFeedbackPayload.VisualTrailEntry> trailCollector =
            new VisualTrailCollector<>(config.maxVisualTrails());

        for (TransferOperation op : plan.operations()) {
            NearbyContainerScanner.DiscoveredContainer target = containerById.get(op.targetContainerId());
            if (target == null) {
                continue;
            }

            int slotIndex = op.sourcePlayerSlot();
            if (slotIndex < 0 || slotIndex >= PLAYER_MAIN_INVENTORY_SIZE || slotIndex >= inventory.getContainerSize()) {
                continue;
            }

            ItemStack liveStack = inventory.getItem(slotIndex);
            if (liveStack.isEmpty()) {
                continue;
            }

            ItemKey liveKey = ItemComponentSignature.toItemKey(liveStack, registryOps);
            if (!liveKey.equals(op.item())) {
                continue;
            }

            int requestedAmount = Math.min(op.quantity(), liveStack.getCount());
            if (requestedAmount <= 0) {
                continue;
            }

            ItemVariant variant = ItemVariant.of(liveStack);
            long inserted;
            try (Transaction transaction = Transaction.openOuter()) {
                inserted = insertIntoPlannedSlot(
                    target.storage(),
                    op.targetContainerSlot(),
                    variant,
                    requestedAmount,
                    transaction
                );
                if (inserted > 0L) {
                    transaction.commit();
                }
            }

            int committed = (int) Math.min(Math.max(0L, inserted), requestedAmount);
            if (committed <= 0) {
                continue;
            }

            ItemStack displayStack = liveStack.copyWithCount(1);
            liveStack.shrink(committed);
            if (liveStack.isEmpty()) {
                inventory.setItem(slotIndex, ItemStack.EMPTY);
            }

            totalItemsMoved += committed;
            affectedContainerIds.add(target.containerId());
            dirtyBlockEntities.addAll(target.blockEntitiesToMarkDirty());
            trailCollector.offer(
                op.item(),
                target.visualTargetPos(),
                () -> new QuickStackFeedbackPayload.VisualTrailEntry(displayStack, target.visualTargetPos())
            );
        }

        if (totalItemsMoved > 0) {
            for (BlockEntity blockEntity : dirtyBlockEntities) {
                if (!blockEntity.isRemoved()) {
                    blockEntity.setChanged();
                }
            }
            inventory.setChanged();
            player.inventoryMenu.broadcastChanges();
        }

        QuickStackFeedbackPayload feedback = new QuickStackFeedbackPayload(
            totalItemsMoved,
            affectedContainerIds.size(),
            trailCollector.build()
        );
        sendFeedback(player, feedback);
    }

    static <T> long insertIntoPlannedSlot(
        Storage<T> storage,
        int targetContainerSlot,
        T resource,
        long requestedAmount,
        TransactionContext transaction
    ) {
        if (storage instanceof SlottedStorage<T> slotted
            && targetContainerSlot >= 0
            && targetContainerSlot < slotted.getSlotCount()) {
            long inserted = slotted.getSlot(targetContainerSlot).insert(resource, requestedAmount, transaction);
            if (inserted > 0L) {
                return inserted;
            }
        }
        return storage.insert(resource, requestedAmount, transaction);
    }

    public void onPlayerDisconnect(UUID playerId) {
        cooldownGuard.clear(playerId);
    }

    private static List<SlotSnapshot> snapshotPlayerInventory(Inventory inventory, RegistryOps<Tag> registryOps) {
        int slotCount = Math.min(PLAYER_MAIN_INVENTORY_SIZE, inventory.getContainerSize());
        List<SlotSnapshot> snapshots = new ArrayList<>(slotCount);
        for (int slotIndex = 0; slotIndex < slotCount; slotIndex++) {
            ItemStack stack = inventory.getItem(slotIndex);
            if (stack.isEmpty()) {
                snapshots.add(SlotSnapshot.empty(slotIndex));
                continue;
            }
            ItemKey key = ItemComponentSignature.toItemKey(stack, registryOps);
            int count = stack.getCount();
            int maxStackSize = Math.max(count, stack.getMaxStackSize());
            snapshots.add(SlotSnapshot.of(slotIndex, key, count, maxStackSize));
        }
        return snapshots;
    }

    private static void sendFeedback(ServerPlayer player, QuickStackFeedbackPayload feedback) {
        if (ServerPlayNetworking.canSend(player, QuickStackFeedbackPayload.TYPE)) {
            ServerPlayNetworking.send(player, feedback);
        }
    }
}
