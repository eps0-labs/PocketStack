package io.github.eps0labs.pocketstack.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class QuickStackPlanner {
    private static final Comparator<ContainerSnapshot> CONTAINER_ORDER =
        Comparator.comparingDouble(ContainerSnapshot::distanceSquared)
            .thenComparing(ContainerSnapshot::containerId);

    public TransferPlan plan(
        List<SlotSnapshot> playerSlots,
        List<ContainerSnapshot> containers,
        QuickStackRuleConfig rules,
        long pinnedSlotBitmask
    ) {
        Objects.requireNonNull(rules, "rules");
        return plan(
            playerSlots,
            containers,
            rules,
            SlotProtectionPolicy.standard(rules.includeHotbar(), pinnedSlotBitmask)
        );
    }

    public TransferPlan plan(
        List<SlotSnapshot> playerSlots,
        List<ContainerSnapshot> containers,
        QuickStackRuleConfig rules,
        SlotProtectionPolicy protectionPolicy
    ) {
        Objects.requireNonNull(playerSlots, "playerSlots");
        Objects.requireNonNull(containers, "containers");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(protectionPolicy, "protectionPolicy");

        SlotProtectionPolicy effectivePolicy = rules.includeHotbar()
            ? protectionPolicy
            : SlotProtectionPolicy.hotbarExcluded().or(protectionPolicy);

        List<WorkingSlot> movablePlayerSlots = buildMovablePlayerSlots(playerSlots, effectivePolicy);
        List<WorkingContainer> sortedContainers = buildSortedContainers(containers);

        if (movablePlayerSlots.isEmpty() || sortedContainers.isEmpty()) {
            return TransferPlan.empty();
        }

        List<TransferOperation> operations = new ArrayList<>();
        Set<String> affectedContainerIds = new HashSet<>();
        int totalItemsMoved = 0;

        for (WorkingContainer container : sortedContainers) {
            if (!container.hasAnyInitialItems()) {
                continue;
            }

            // Pass 1: Top off existing partial stacks using strict ItemKey equality
            for (WorkingSlot targetSlot : container.slots) {
                if (targetSlot.isEmpty() || targetSlot.remainingCapacity() == 0) {
                    continue;
                }
                for (WorkingSlot sourceSlot : movablePlayerSlots) {
                    if (sourceSlot.isEmpty()) {
                        continue;
                    }
                    if (!sourceSlot.item.canStackWith(targetSlot.item)) {
                        continue;
                    }

                    int quantity = Math.min(sourceSlot.count, targetSlot.remainingCapacity());
                    ItemKey movedItem = sourceSlot.item;
                    sourceSlot.remove(quantity);
                    targetSlot.add(quantity);

                    operations.add(new TransferOperation(
                        sourceSlot.slotIndex,
                        container.containerId,
                        targetSlot.slotIndex,
                        movedItem,
                        quantity,
                        true
                    ));
                    totalItemsMoved += quantity;
                    affectedContainerIds.add(container.containerId);

                    if (targetSlot.remainingCapacity() == 0) {
                        break;
                    }
                }
            }

            // Pass 2: Place remaining matching items into empty slots (consolidating into
            // newly filled strict-matching slots in this container before claiming new ones)
            for (WorkingSlot sourceSlot : movablePlayerSlots) {
                if (sourceSlot.isEmpty()) {
                    continue;
                }
                if (!container.initiallyMatches(sourceSlot.item, rules.matchComponentsStrict())) {
                    continue;
                }

                while (!sourceSlot.isEmpty()) {
                    WorkingSlot targetSlot = findPartialStrictMatch(container.slots, sourceSlot.item);
                    boolean toppedExisting = true;
                    if (targetSlot == null) {
                        targetSlot = findFirstEmptySlot(container.slots);
                        toppedExisting = false;
                    }
                    if (targetSlot == null) {
                        break;
                    }

                    ItemKey movedItem = sourceSlot.item;
                    int quantity;
                    if (toppedExisting) {
                        quantity = Math.min(sourceSlot.count, targetSlot.remainingCapacity());
                        sourceSlot.remove(quantity);
                        targetSlot.add(quantity);
                    } else {
                        int maxStack = sourceSlot.maxStackSize;
                        quantity = Math.min(sourceSlot.count, maxStack);
                        sourceSlot.remove(quantity);
                        targetSlot.placeIntoEmpty(movedItem, quantity, maxStack);
                    }

                    operations.add(new TransferOperation(
                        sourceSlot.slotIndex,
                        container.containerId,
                        targetSlot.slotIndex,
                        movedItem,
                        quantity,
                        toppedExisting
                    ));
                    totalItemsMoved += quantity;
                    affectedContainerIds.add(container.containerId);
                }
            }
        }

        if (operations.isEmpty()) {
            return TransferPlan.empty();
        }
        return new TransferPlan(operations, totalItemsMoved, affectedContainerIds.size());
    }

    private static List<WorkingSlot> buildMovablePlayerSlots(
        List<SlotSnapshot> playerSlots,
        SlotProtectionPolicy effectivePolicy
    ) {
        Set<Integer> seenIndices = new HashSet<>(playerSlots.size());
        List<SlotSnapshot> normalized = new ArrayList<>(playerSlots.size());
        for (SlotSnapshot slot : playerSlots) {
            Objects.requireNonNull(slot, "playerSlots must not contain null elements");
            if (!seenIndices.add(slot.slotIndex())) {
                throw new IllegalArgumentException(
                    "Duplicate player slotIndex " + slot.slotIndex() + " in playerSlots"
                );
            }
            normalized.add(slot);
        }
        normalized.sort(Comparator.comparingInt(SlotSnapshot::slotIndex));

        List<WorkingSlot> movable = new ArrayList<>(normalized.size());
        for (SlotSnapshot slot : normalized) {
            if (slot.isEmpty()) {
                continue;
            }
            if (effectivePolicy.isProtected(slot.slotIndex(), slot)) {
                continue;
            }
            movable.add(WorkingSlot.fromSnapshot(slot));
        }
        return movable;
    }

    private static List<WorkingContainer> buildSortedContainers(List<ContainerSnapshot> containers) {
        Set<String> seenIds = new HashSet<>(containers.size());
        List<ContainerSnapshot> sorted = new ArrayList<>(containers.size());
        for (ContainerSnapshot container : containers) {
            Objects.requireNonNull(container, "containers must not contain null elements");
            if (!seenIds.add(container.containerId())) {
                throw new IllegalArgumentException(
                    "Duplicate containerId '" + container.containerId() + "' in containers"
                );
            }
            sorted.add(container);
        }
        sorted.sort(CONTAINER_ORDER);

        List<WorkingContainer> working = new ArrayList<>(sorted.size());
        for (ContainerSnapshot snapshot : sorted) {
            working.add(WorkingContainer.fromSnapshot(snapshot));
        }
        return working;
    }

    private static WorkingSlot findPartialStrictMatch(List<WorkingSlot> slots, ItemKey item) {
        for (WorkingSlot slot : slots) {
            if (!slot.isEmpty() && slot.remainingCapacity() > 0 && slot.item.canStackWith(item)) {
                return slot;
            }
        }
        return null;
    }

    private static WorkingSlot findFirstEmptySlot(List<WorkingSlot> slots) {
        for (WorkingSlot slot : slots) {
            if (slot.isEmpty()) {
                return slot;
            }
        }
        return null;
    }

    private static final class WorkingSlot {
        final int slotIndex;
        ItemKey item;
        int count;
        int maxStackSize;

        private WorkingSlot(int slotIndex, ItemKey item, int count, int maxStackSize) {
            this.slotIndex = slotIndex;
            this.item = item;
            this.count = count;
            this.maxStackSize = maxStackSize;
        }

        static WorkingSlot fromSnapshot(SlotSnapshot snapshot) {
            return new WorkingSlot(snapshot.slotIndex(), snapshot.item(), snapshot.count(), snapshot.maxStackSize());
        }

        boolean isEmpty() {
            return item == null || count == 0;
        }

        int remainingCapacity() {
            return isEmpty() ? 0 : maxStackSize - count;
        }

        void remove(int quantity) {
            count -= quantity;
            if (count == 0) {
                item = null;
                maxStackSize = 0;
            }
        }

        void add(int quantity) {
            count += quantity;
        }

        void placeIntoEmpty(ItemKey newItem, int quantity, int newMaxStackSize) {
            this.item = newItem;
            this.count = quantity;
            this.maxStackSize = newMaxStackSize;
        }
    }

    private static final class WorkingContainer {
        final String containerId;
        final List<WorkingSlot> slots;
        final Set<ItemKey> initialExactItems;
        final Set<String> initialItemIds;

        private WorkingContainer(
            String containerId,
            List<WorkingSlot> slots,
            Set<ItemKey> initialExactItems,
            Set<String> initialItemIds
        ) {
            this.containerId = containerId;
            this.slots = slots;
            this.initialExactItems = initialExactItems;
            this.initialItemIds = initialItemIds;
        }

        static WorkingContainer fromSnapshot(ContainerSnapshot snapshot) {
            List<WorkingSlot> workingSlots = new ArrayList<>(snapshot.slots().size());
            Set<ItemKey> exactItems = new HashSet<>();
            Set<String> itemIds = new HashSet<>();
            for (SlotSnapshot slot : snapshot.slots()) {
                workingSlots.add(WorkingSlot.fromSnapshot(slot));
                if (!slot.isEmpty()) {
                    exactItems.add(slot.item());
                    itemIds.add(slot.item().itemId());
                }
            }
            return new WorkingContainer(snapshot.containerId(), workingSlots, exactItems, itemIds);
        }

        boolean hasAnyInitialItems() {
            return !initialExactItems.isEmpty();
        }

        boolean initiallyMatches(ItemKey candidate, boolean matchComponentsStrict) {
            return matchComponentsStrict
                ? initialExactItems.contains(candidate)
                : initialItemIds.contains(candidate.itemId());
        }
    }
}
