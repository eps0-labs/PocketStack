package io.github.eps0labs.pocketstack.server;

import io.github.eps0labs.pocketstack.config.PocketStackConfig;
import io.github.eps0labs.pocketstack.domain.ContainerSnapshot;
import io.github.eps0labs.pocketstack.domain.ItemKey;
import io.github.eps0labs.pocketstack.domain.SlotSnapshot;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class NearbyContainerScanner {
    public List<DiscoveredContainer> scan(ServerPlayer player, int configuredRadius, RegistryOps<Tag> registryOps) {
        ServerLevel level = player.level();
        int radius = PocketStackConfig.clampInt(
            configuredRadius,
            PocketStackConfig.MIN_SEARCH_RADIUS,
            PocketStackConfig.MAX_SEARCH_RADIUS
        );
        double maxDistSq = (double) radius * (double) radius;
        BlockPos origin = player.blockPosition();
        Vec3 playerPos = player.position();

        Set<Long> visitedPositions = new HashSet<>();
        List<DiscoveredContainer> discovered = new ArrayList<>();

        for (BlockPos mutablePos : BlockPos.betweenClosed(
            origin.offset(-radius, -radius, -radius),
            origin.offset(radius, radius, radius)
        )) {
            long posKey = mutablePos.asLong();
            if (visitedPositions.contains(posKey)) {
                continue;
            }

            double primaryDistSq = distanceSquaredToBlockCenter(playerPos, mutablePos);
            if (primaryDistSq > maxDistSq) {
                continue;
            }

            BlockPos pos = mutablePos.immutable();
            if (!level.isLoaded(pos)) {
                continue;
            }

            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity == null || blockEntity.isRemoved() || isExcludedUtilityBlockEntity(blockEntity)) {
                continue;
            }

            BlockState state = level.getBlockState(pos);
            visitedPositions.add(posKey);

            BlockPos canonicalPos = pos;
            BlockPos visualTargetPos = pos;
            double effectiveDistSq = primaryDistSq;
            List<BlockEntity> dirtyTargets;

            if (state.getBlock() instanceof ChestBlock) {
                ChestType chestType = state.hasProperty(ChestBlock.TYPE)
                    ? state.getValue(ChestBlock.TYPE)
                    : ChestType.SINGLE;

                if (chestType != ChestType.SINGLE) {
                    BlockPos otherPos = ChestBlock.getConnectedBlockPos(pos, state).immutable();
                    visitedPositions.add(otherPos.asLong());

                    if (!level.isLoaded(otherPos)) {
                        continue;
                    }
                    BlockState otherState = level.getBlockState(otherPos);
                    BlockEntity otherBe = level.getBlockEntity(otherPos);
                    if (!otherState.is(state.getBlock()) || otherBe == null || otherBe.isRemoved()) {
                        continue;
                    }
                    if (ChestBlock.isChestBlockedAt(level, pos) || ChestBlock.isChestBlockedAt(level, otherPos)) {
                        continue;
                    }
                    if (!canPlayerAccess(blockEntity, player) || !canPlayerAccess(otherBe, player)) {
                        continue;
                    }

                    canonicalPos = pos.asLong() <= otherPos.asLong() ? pos : otherPos;
                    double otherDistSq = distanceSquaredToBlockCenter(playerPos, otherPos);
                    if (otherDistSq < primaryDistSq) {
                        effectiveDistSq = otherDistSq;
                        visualTargetPos = otherPos;
                    }
                    dirtyTargets = List.of(blockEntity, otherBe);
                } else {
                    if (ChestBlock.isChestBlockedAt(level, pos) || !canPlayerAccess(blockEntity, player)) {
                        continue;
                    }
                    dirtyTargets = List.of(blockEntity);
                }
            } else {
                if (!canPlayerAccess(blockEntity, player)) {
                    continue;
                }
                dirtyTargets = List.of(blockEntity);
            }

            Storage<ItemVariant> storage = ItemStorage.SIDED.find(level, pos, state, blockEntity, null);
            if (storage == null || !storage.supportsInsertion()) {
                continue;
            }

            List<SlotSnapshot> slots = new ArrayList<>();
            boolean hasAnyItem = false;

            if (storage instanceof SlottedStorage<ItemVariant> slottedStorage) {
                int slotCount = slottedStorage.getSlotCount();
                for (int slotIndex = 0; slotIndex < slotCount; slotIndex++) {
                    SlotSnapshot snapshot = snapshotView(slotIndex, slottedStorage.getSlot(slotIndex), registryOps);
                    slots.add(snapshot);
                    if (!snapshot.isEmpty()) {
                        hasAnyItem = true;
                    }
                }
            } else {
                int slotIndex = 0;
                for (StorageView<ItemVariant> view : storage) {
                    SlotSnapshot snapshot = snapshotView(slotIndex++, view, registryOps);
                    slots.add(snapshot);
                    if (!snapshot.isEmpty()) {
                        hasAnyItem = true;
                    }
                }
            }

            if (!hasAnyItem) {
                continue;
            }

            String containerId = formatContainerId(canonicalPos);
            ContainerSnapshot snapshot = new ContainerSnapshot(containerId, effectiveDistSq, slots);
            discovered.add(new DiscoveredContainer(containerId, visualTargetPos, storage, dirtyTargets, snapshot));
        }

        return discovered;
    }

    private static SlotSnapshot snapshotView(
        int slotIndex,
        StorageView<ItemVariant> view,
        RegistryOps<Tag> registryOps
    ) {
        if (view.isResourceBlank() || view.getAmount() <= 0L) {
            return SlotSnapshot.empty(slotIndex);
        }

        ItemVariant variant = view.getResource();
        ItemKey itemKey = ItemComponentSignature.toItemKey(variant, registryOps);
        int count = (int) Math.min(view.getAmount(), Integer.MAX_VALUE);
        long rawCapacity = view.getCapacity();
        int capacity = rawCapacity > 0L
            ? (int) Math.min(rawCapacity, Integer.MAX_VALUE)
            : Math.max(count, variant.toStack().getMaxStackSize());
        int maxStackSize = Math.max(count, capacity);

        return SlotSnapshot.of(slotIndex, itemKey, count, maxStackSize);
    }

    static boolean isExcludedUtilityBlockEntity(BlockEntity blockEntity) {
        return blockEntity instanceof AbstractFurnaceBlockEntity
            || blockEntity instanceof BrewingStandBlockEntity
            || blockEntity instanceof HopperBlockEntity
            || blockEntity instanceof DispenserBlockEntity
            || blockEntity instanceof CrafterBlockEntity
            || blockEntity instanceof JukeboxBlockEntity
            || blockEntity instanceof ChiseledBookShelfBlockEntity;
    }

    private static boolean canPlayerAccess(BlockEntity blockEntity, ServerPlayer player) {
        return !(blockEntity instanceof BaseContainerBlockEntity containerBlockEntity)
            || containerBlockEntity.canOpen(player);
    }

    private static double distanceSquaredToBlockCenter(Vec3 playerPos, BlockPos pos) {
        double dx = (pos.getX() + 0.5) - playerPos.x;
        double dy = (pos.getY() + 0.5) - playerPos.y;
        double dz = (pos.getZ() + 0.5) - playerPos.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static String formatContainerId(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    public record DiscoveredContainer(
        String containerId,
        BlockPos visualTargetPos,
        Storage<ItemVariant> storage,
        List<BlockEntity> blockEntitiesToMarkDirty,
        ContainerSnapshot snapshot
    ) {
    }
}
