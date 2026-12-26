package io.github.eps0labs.pocketstack.server;

import io.github.eps0labs.pocketstack.domain.ContainerSnapshot;
import io.github.eps0labs.pocketstack.domain.ItemKey;
import io.github.eps0labs.pocketstack.domain.QuickStackPlanner;
import io.github.eps0labs.pocketstack.domain.QuickStackRuleConfig;
import io.github.eps0labs.pocketstack.domain.SlotSnapshot;
import io.github.eps0labs.pocketstack.domain.TransferOperation;
import io.github.eps0labs.pocketstack.domain.TransferPlan;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetedSlotTransferTest {
    private static final ItemKey OAK_PLANKS = ItemKey.of("minecraft:oak_planks");
    private final QuickStackPlanner planner = new QuickStackPlanner();

    @Test
    void topsOffMiddlePartialStackInsteadOfDumpingIntoEmptySlotZero() {
        FakeSlottedChest chest = new FakeSlottedChest(54, 64);
        chest.setInitial(30, OAK_PLANKS, 2);

        List<SlotSnapshot> playerSlots = List.of(SlotSnapshot.of(9, OAK_PLANKS, 60, 64));
        ContainerSnapshot containerSnapshot = chest.toSnapshot("large_chest", 4.0);

        TransferPlan plan = planner.plan(
            playerSlots,
            List.of(containerSnapshot),
            QuickStackRuleConfig.defaults(),
            0L
        );

        long totalInserted = executePlan(plan, chest);

        assertEquals(60L, totalInserted);
        assertEquals(62L, chest.getSlot(30).getAmount());
        assertEquals(OAK_PLANKS, chest.getSlot(30).getResource());
        assertTrue(chest.getSlot(0).isResourceBlank());
        assertEquals(0L, chest.getSlot(0).getAmount());
    }

    @Test
    void topsOffPartialMiddleSlotThenSpillsRemainderIntoEmptySlotZero() {
        FakeSlottedChest chest = new FakeSlottedChest(54, 64);
        chest.setInitial(30, OAK_PLANKS, 2);

        List<SlotSnapshot> playerSlots = List.of(SlotSnapshot.of(9, OAK_PLANKS, 64, 64));
        ContainerSnapshot containerSnapshot = chest.toSnapshot("large_chest", 4.0);

        TransferPlan plan = planner.plan(
            playerSlots,
            List.of(containerSnapshot),
            QuickStackRuleConfig.defaults(),
            0L
        );

        long totalInserted = executePlan(plan, chest);

        assertEquals(64L, totalInserted);
        assertEquals(64L, chest.getSlot(30).getAmount());
        assertEquals(2L, chest.getSlot(0).getAmount());
        assertEquals(OAK_PLANKS, chest.getSlot(0).getResource());
    }

    @Test
    void fallsBackToWholeStorageForNonSlottedStorageAndOutOfRangeSlotIndex() {
        FakeSlottedChest slotted = new FakeSlottedChest(54, 64);
        try (Transaction tx = Transaction.openOuter()) {
            long inserted = QuickStackServerService.insertIntoPlannedSlot(slotted, 99, OAK_PLANKS, 10, tx);
            tx.commit();
            assertEquals(10L, inserted);
        }
        assertEquals(10L, slotted.getSlot(0).getAmount());

        FakeNonSlottedStorage nonSlotted = new FakeNonSlottedStorage(64);
        try (Transaction tx = Transaction.openOuter()) {
            long inserted = QuickStackServerService.insertIntoPlannedSlot(nonSlotted, 12, OAK_PLANKS, 15, tx);
            tx.commit();
            assertEquals(15L, inserted);
        }
        assertEquals(15L, nonSlotted.totalStored);
    }

    private static long executePlan(TransferPlan plan, FakeSlottedChest chest) {
        long moved = 0L;
        for (TransferOperation op : plan.operations()) {
            try (Transaction tx = Transaction.openOuter()) {
                long inserted = QuickStackServerService.insertIntoPlannedSlot(
                    chest,
                    op.targetContainerSlot(),
                    op.item(),
                    op.quantity(),
                    tx
                );
                if (inserted > 0L) {
                    tx.commit();
                    moved += inserted;
                }
            }
        }
        return moved;
    }

    private static final class FakeSlottedChest implements SlottedStorage<ItemKey> {
        private final List<FakeSlot> slots;

        FakeSlottedChest(int size, int maxStack) {
            this.slots = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                this.slots.add(new FakeSlot(maxStack));
            }
        }

        void setInitial(int slotIndex, ItemKey key, long amount) {
            FakeSlot slot = slots.get(slotIndex);
            slot.resource = key;
            slot.amount = amount;
        }

        ContainerSnapshot toSnapshot(String id, double distSq) {
            List<SlotSnapshot> snapshots = new ArrayList<>(slots.size());
            for (int i = 0; i < slots.size(); i++) {
                FakeSlot slot = slots.get(i);
                if (slot.isResourceBlank()) {
                    snapshots.add(SlotSnapshot.empty(i));
                } else {
                    snapshots.add(SlotSnapshot.of(i, slot.resource, (int) slot.amount, (int) slot.capacity));
                }
            }
            return new ContainerSnapshot(id, distSq, snapshots);
        }

        @Override
        public int getSlotCount() {
            return slots.size();
        }

        @Override
        public SingleSlotStorage<ItemKey> getSlot(int slot) {
            return slots.get(slot);
        }

        @Override
        public long insert(ItemKey resource, long maxAmount, TransactionContext transaction) {
            // Mirrors vanilla ContainerStorage: scans slots starting from index 0
            long remaining = maxAmount;
            for (FakeSlot slot : slots) {
                if (remaining <= 0L) {
                    break;
                }
                remaining -= slot.insert(resource, remaining, transaction);
            }
            return maxAmount - remaining;
        }

        @Override
        public long extract(ItemKey resource, long maxAmount, TransactionContext transaction) {
            return 0L;
        }

        @Override
        public Iterator<StorageView<ItemKey>> iterator() {
            return Collections.<StorageView<ItemKey>>unmodifiableList(slots).iterator();
        }
    }

    private static final class FakeSlot extends SnapshotParticipant<FakeSlot.State> implements SingleSlotStorage<ItemKey> {
        private final long capacity;
        private ItemKey resource;
        private long amount;

        FakeSlot(long capacity) {
            this.capacity = capacity;
        }

        @Override
        public long insert(ItemKey candidate, long maxAmount, TransactionContext transaction) {
            if (candidate == null || maxAmount <= 0L) {
                return 0L;
            }
            if (resource != null && !resource.equals(candidate)) {
                return 0L;
            }
            long room = capacity - amount;
            long toInsert = Math.min(room, maxAmount);
            if (toInsert <= 0L) {
                return 0L;
            }
            updateSnapshots(transaction);
            resource = candidate;
            amount += toInsert;
            return toInsert;
        }

        @Override
        public long extract(ItemKey candidate, long maxAmount, TransactionContext transaction) {
            return 0L;
        }

        @Override
        public boolean isResourceBlank() {
            return resource == null || amount <= 0L;
        }

        @Override
        public ItemKey getResource() {
            return resource;
        }

        @Override
        public long getAmount() {
            return amount;
        }

        @Override
        public long getCapacity() {
            return capacity;
        }

        @Override
        protected State createSnapshot() {
            return new State(resource, amount);
        }

        @Override
        protected void readSnapshot(State snapshot) {
            this.resource = snapshot.resource;
            this.amount = snapshot.amount;
        }

        private record State(ItemKey resource, long amount) {
        }
    }

    private static final class FakeNonSlottedStorage extends SnapshotParticipant<Long> implements Storage<ItemKey> {
        private final long capacity;
        private long totalStored;

        FakeNonSlottedStorage(long capacity) {
            this.capacity = capacity;
        }

        @Override
        public long insert(ItemKey resource, long maxAmount, TransactionContext transaction) {
            long toInsert = Math.min(capacity - totalStored, maxAmount);
            if (toInsert <= 0L) {
                return 0L;
            }
            updateSnapshots(transaction);
            totalStored += toInsert;
            return toInsert;
        }

        @Override
        public long extract(ItemKey resource, long maxAmount, TransactionContext transaction) {
            return 0L;
        }

        @Override
        public Iterator<StorageView<ItemKey>> iterator() {
            return Collections.emptyIterator();
        }

        @Override
        protected Long createSnapshot() {
            return totalStored;
        }

        @Override
        protected void readSnapshot(Long snapshot) {
            this.totalStored = snapshot;
        }
    }
}
