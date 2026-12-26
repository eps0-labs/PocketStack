package io.github.eps0labs.pocketstack.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuickStackPlannerTest {
    private static final ItemKey COBBLE = ItemKey.of("minecraft:cobblestone");
    private static final ItemKey IRON = ItemKey.of("minecraft:iron_ingot");
    private static final ItemKey DIAMOND = ItemKey.of("minecraft:diamond");
    private static final ItemKey DIAMOND_NAMED = new ItemKey("minecraft:diamond", "custom_name=Lucky");
    private static final ItemKey ENDER_PEARL = ItemKey.of("minecraft:ender_pearl");
    private static final ItemKey SWORD_PLAIN = ItemKey.of("minecraft:iron_sword");
    private static final ItemKey SWORD_SHARP = new ItemKey("minecraft:iron_sword", "enchantments=[sharpness:5]");

    private final QuickStackPlanner planner = new QuickStackPlanner();

    @Test
    void emptyInventoryNoContainersAndNoMatchingContainersReturnEmptyPlan() {
        ContainerSnapshot chestWithIron = new ContainerSnapshot(
            "chest_iron",
            4.0,
            List.of(SlotSnapshot.of(0, IRON, 10, 64), SlotSnapshot.empty(1))
        );
        ContainerSnapshot emptyChest = new ContainerSnapshot(
            "chest_empty",
            1.0,
            List.of(SlotSnapshot.empty(0), SlotSnapshot.empty(1))
        );
        List<SlotSnapshot> playerCobble = List.of(SlotSnapshot.of(9, COBBLE, 32, 64));

        assertTrue(planner.plan(List.of(), List.of(chestWithIron), QuickStackRuleConfig.defaults(), 0L).isEmpty());
        assertTrue(planner.plan(playerCobble, List.of(), QuickStackRuleConfig.defaults(), 0L).isEmpty());
        assertTrue(planner.plan(playerCobble, List.of(emptyChest, chestWithIron), QuickStackRuleConfig.defaults(), 0L).isEmpty());
    }

    @Test
    void rejectsDuplicatePlayerSlotsDuplicateContainerSlotsAndDuplicateContainerIds() {
        List<SlotSnapshot> duplicatePlayerSlots = List.of(
            SlotSnapshot.of(9, COBBLE, 16, 64),
            SlotSnapshot.of(9, IRON, 8, 64)
        );
        assertThrows(
            IllegalArgumentException.class,
            () -> planner.plan(duplicatePlayerSlots, List.of(), QuickStackRuleConfig.defaults(), 0L)
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> new ContainerSnapshot(
                "bad_chest",
                2.0,
                List.of(SlotSnapshot.empty(0), SlotSnapshot.of(0, COBBLE, 4, 64))
            )
        );

        ContainerSnapshot c1 = new ContainerSnapshot("dup_id", 1.0, List.of(SlotSnapshot.of(0, COBBLE, 4, 64)));
        ContainerSnapshot c2 = new ContainerSnapshot("dup_id", 3.0, List.of(SlotSnapshot.of(0, COBBLE, 4, 64)));
        assertThrows(
            IllegalArgumentException.class,
            () -> planner.plan(List.of(SlotSnapshot.of(9, COBBLE, 8, 64)), List.of(c1, c2), QuickStackRuleConfig.defaults(), 0L)
        );
    }

    @Test
    void neverMutatesInputSnapshots() {
        List<SlotSnapshot> playerSlots = new ArrayList<>(List.of(
            SlotSnapshot.of(9, COBBLE, 30, 64)
        ));
        ContainerSnapshot chest = new ContainerSnapshot(
            "chest_a",
            2.0,
            List.of(SlotSnapshot.of(0, COBBLE, 50, 64), SlotSnapshot.empty(1))
        );
        List<ContainerSnapshot> containers = new ArrayList<>(List.of(chest));

        TransferPlan plan = planner.plan(playerSlots, containers, QuickStackRuleConfig.defaults(), 0L);

        assertEquals(30, plan.totalItemsMoved());
        assertEquals(30, playerSlots.get(0).count());
        assertEquals(50, chest.slots().get(0).count());
        assertTrue(chest.slots().get(1).isEmpty());
    }

    @Test
    void enforcesHotbarExclusionPinnedSlotsAndCustomProtectionPolicy() {
        List<SlotSnapshot> playerSlots = List.of(
            SlotSnapshot.of(0, COBBLE, 10, 64),  // hotbar unpinned
            SlotSnapshot.of(1, COBBLE, 11, 64),  // hotbar pinned
            SlotSnapshot.of(9, COBBLE, 12, 64),  // main pinned
            SlotSnapshot.of(10, COBBLE, 13, 64), // main unpinned
            SlotSnapshot.of(11, IRON, 5, 64)     // main unpinned, blocked by custom policy
        );
        ContainerSnapshot chest = new ContainerSnapshot(
            "chest_main",
            2.0,
            List.of(
                SlotSnapshot.of(0, COBBLE, 1, 64),
                SlotSnapshot.of(1, IRON, 1, 64),
                SlotSnapshot.empty(2)
            )
        );
        long pinnedMask = (1L << 1) | (1L << 9);

        // includeHotbar = false: only slot 10 (13 cobble) and slot 11 (5 iron) move
        TransferPlan excludeHotbarPlan = planner.plan(
            playerSlots,
            List.of(chest),
            new QuickStackRuleConfig(true, false),
            pinnedMask
        );
        assertEquals(18, excludeHotbarPlan.totalItemsMoved());
        assertEquals(List.of(10, 11), excludeHotbarPlan.operations().stream().map(TransferOperation::sourcePlayerSlot).toList());

        // includeHotbar = true: slot 0 (hotbar unpinned) moves too, while pinned hotbar slot 1 & pinned main slot 9 stay protected
        TransferPlan includeHotbarPlan = planner.plan(
            playerSlots,
            List.of(chest),
            new QuickStackRuleConfig(true, true),
            pinnedMask
        );
        assertEquals(28, includeHotbarPlan.totalItemsMoved());
        assertEquals(
            List.of(0, 10, 11),
            includeHotbarPlan.operations().stream().map(TransferOperation::sourcePlayerSlot).toList()
        );

        // Custom suite policy protecting iron ingots still honors includeHotbar = false
        SlotProtectionPolicy customPolicy = SlotProtectionPolicy.pinnedBitmask(pinnedMask)
            .or((slotIdx, slot) -> !slot.isEmpty() && slot.item().equals(IRON));
        TransferPlan customPlan = planner.plan(
            playerSlots,
            List.of(chest),
            new QuickStackRuleConfig(true, false),
            customPolicy
        );
        assertEquals(13, customPlan.totalItemsMoved());
        assertEquals(List.of(10), customPlan.operations().stream().map(TransferOperation::sourcePlayerSlot).toList());
    }

    @Test
    void strictVsRelaxedComponentMatchingNeverMergesIncompatibleStacks() {
        List<SlotSnapshot> playerSlots = List.of(
            SlotSnapshot.of(9, DIAMOND, 10, 64),
            SlotSnapshot.of(10, DIAMOND_NAMED, 12, 64),
            SlotSnapshot.of(11, SWORD_SHARP, 1, 1)
        );
        ContainerSnapshot chest = new ContainerSnapshot(
            "chest_gear",
            3.0,
            List.of(
                SlotSnapshot.of(0, DIAMOND, 20, 64),
                SlotSnapshot.of(1, SWORD_PLAIN, 1, 1),
                SlotSnapshot.empty(2),
                SlotSnapshot.empty(3)
            )
        );

        // Strict mode: only plain diamonds match and top off slot 0
        TransferPlan strictPlan = planner.plan(
            playerSlots,
            List.of(chest),
            new QuickStackRuleConfig(true, false),
            0L
        );
        assertEquals(1, strictPlan.operations().size());
        assertEquals(new TransferOperation(9, "chest_gear", 0, DIAMOND, 10, true), strictPlan.operations().get(0));

        // Relaxed mode: plain diamonds top off slot 0; named diamonds & sharp sword go into EMPTY slots 2 and 3,
        // NEVER merging into slot 0 (plain diamonds) or slot 1 (plain sword).
        TransferPlan relaxedPlan = planner.plan(
            playerSlots,
            List.of(chest),
            new QuickStackRuleConfig(false, false),
            0L
        );
        assertEquals(3, relaxedPlan.operations().size());
        assertEquals(23, relaxedPlan.totalItemsMoved());
        assertEquals(new TransferOperation(9, "chest_gear", 0, DIAMOND, 10, true), relaxedPlan.operations().get(0));
        assertEquals(new TransferOperation(10, "chest_gear", 2, DIAMOND_NAMED, 12, false), relaxedPlan.operations().get(1));
        assertEquals(new TransferOperation(11, "chest_gear", 3, SWORD_SHARP, 1, false), relaxedPlan.operations().get(2));
    }

    @Test
    void supportsNon64MaxStackSizes16And1() {
        List<SlotSnapshot> playerSlots = List.of(
            SlotSnapshot.of(9, ENDER_PEARL, 16, 16),
            SlotSnapshot.of(10, ENDER_PEARL, 12, 16),
            SlotSnapshot.of(11, SWORD_PLAIN, 1, 1),
            SlotSnapshot.of(12, SWORD_PLAIN, 1, 1)
        );
        ContainerSnapshot chest = new ContainerSnapshot(
            "chest_mixed",
            2.0,
            List.of(
                SlotSnapshot.of(0, ENDER_PEARL, 10, 16),
                SlotSnapshot.of(1, SWORD_PLAIN, 1, 1),
                SlotSnapshot.empty(2),
                SlotSnapshot.empty(3),
                SlotSnapshot.empty(4)
            )
        );

        TransferPlan plan = planner.plan(playerSlots, List.of(chest), QuickStackRuleConfig.defaults(), 0L);

        // Pearls: 6 top off slot 0 (to 16/16), 10 from slot 9 go to empty slot 2, 6 from slot 10 consolidate into slot 2 (to 16/16),
        // remaining 6 from slot 10 go to empty slot 3.
        // Swords: slot 11 goes to empty slot 4 (1/1); slot 12 has no empty slot left and stays in player inventory!
        assertEquals(29, plan.totalItemsMoved());
        assertEquals(1, plan.affectedContainerCount());
        assertEquals(
            List.of(
                new TransferOperation(9, "chest_mixed", 0, ENDER_PEARL, 6, true),
                new TransferOperation(9, "chest_mixed", 2, ENDER_PEARL, 10, false),
                new TransferOperation(10, "chest_mixed", 2, ENDER_PEARL, 6, true),
                new TransferOperation(10, "chest_mixed", 3, ENDER_PEARL, 6, false),
                new TransferOperation(11, "chest_mixed", 4, SWORD_PLAIN, 1, false)
            ),
            plan.operations()
        );
    }

    @Test
    void prioritizesClosestContainerWithDeterministicTieBreakingAndSpillsOverCleanly() {
        List<SlotSnapshot> playerSlots = List.of(
            SlotSnapshot.of(9, COBBLE, 64, 64),
            SlotSnapshot.of(10, COBBLE, 64, 64) // 128 total
        );

        // Intentionally supply containers out of order; chest_a and chest_b tie at distanceSquared = 4.0
        ContainerSnapshot farChest = new ContainerSnapshot(
            "chest_far",
            16.0,
            List.of(SlotSnapshot.of(0, COBBLE, 60, 64)) // capacity: 4
        );
        ContainerSnapshot tieChestB = new ContainerSnapshot(
            "chest_b",
            4.0,
            List.of(SlotSnapshot.of(0, COBBLE, 44, 64)) // capacity: 20
        );
        ContainerSnapshot tieChestA = new ContainerSnapshot(
            "chest_a",
            4.0,
            List.of(SlotSnapshot.of(0, COBBLE, 54, 64), SlotSnapshot.empty(1)) // capacity: 10 + 64 = 74
        );

        TransferPlan plan = planner.plan(
            playerSlots,
            List.of(farChest, tieChestB, tieChestA),
            QuickStackRuleConfig.defaults(),
            0L
        );

        // Total container capacity = 74 (chest_a) + 20 (chest_b) + 4 (chest_far) = 98; 30 stays in player slot 10.
        assertEquals(98, plan.totalItemsMoved());
        assertEquals(3, plan.affectedContainerCount());
        assertEquals(
            List.of(
                new TransferOperation(9, "chest_a", 0, COBBLE, 10, true),
                new TransferOperation(9, "chest_a", 1, COBBLE, 54, false),
                new TransferOperation(10, "chest_a", 1, COBBLE, 10, true),
                new TransferOperation(10, "chest_b", 0, COBBLE, 20, true),
                new TransferOperation(10, "chest_far", 0, COBBLE, 4, true)
            ),
            plan.operations()
        );
    }

    @Test
    void conservationInvariantHoldsAcrossMixedMultiChestStrictAndRelaxedScenarios() {
        List<SlotSnapshot> playerSlots = List.of(
            SlotSnapshot.of(0, COBBLE, 40, 64),         // hotbar unpinned
            SlotSnapshot.of(2, DIAMOND, 8, 64),         // hotbar pinned
            SlotSnapshot.of(9, COBBLE, 50, 64),
            SlotSnapshot.of(10, COBBLE, 45, 64),
            SlotSnapshot.of(11, DIAMOND, 30, 64),
            SlotSnapshot.of(12, DIAMOND_NAMED, 15, 64),
            SlotSnapshot.of(13, ENDER_PEARL, 14, 16),
            SlotSnapshot.of(14, ENDER_PEARL, 12, 16),
            SlotSnapshot.of(15, SWORD_PLAIN, 1, 1),
            SlotSnapshot.of(16, SWORD_SHARP, 1, 1),
            SlotSnapshot.of(17, IRON, 20, 64)           // main pinned
        );
        List<ContainerSnapshot> containers = List.of(
            new ContainerSnapshot(
                "chest_2",
                9.0,
                List.of(
                    SlotSnapshot.of(0, COBBLE, 32, 64),
                    SlotSnapshot.of(1, ENDER_PEARL, 12, 16),
                    SlotSnapshot.empty(2),
                    SlotSnapshot.empty(3)
                )
            ),
            new ContainerSnapshot(
                "chest_1",
                4.0,
                List.of(
                    SlotSnapshot.of(0, COBBLE, 50, 64),
                    SlotSnapshot.of(1, DIAMOND, 58, 64),
                    SlotSnapshot.of(2, SWORD_PLAIN, 1, 1),
                    SlotSnapshot.empty(3),
                    SlotSnapshot.empty(4)
                )
            ),
            new ContainerSnapshot(
                "chest_3",
                12.0,
                List.of(
                    SlotSnapshot.of(0, IRON, 10, 64),
                    SlotSnapshot.of(1, DIAMOND, 4, 64),
                    SlotSnapshot.empty(2)
                )
            )
        );
        long pinnedMask = (1L << 2) | (1L << 17);

        for (boolean strict : new boolean[] { true, false }) {
            for (boolean includeHotbar : new boolean[] { false, true }) {
                TransferPlan plan = planner.plan(
                    playerSlots,
                    containers,
                    new QuickStackRuleConfig(strict, includeHotbar),
                    pinnedMask
                );
                assertConservationAndValidity(playerSlots, containers, plan);
            }
        }
    }

    private static void assertConservationAndValidity(
        List<SlotSnapshot> initialPlayerSlots,
        List<ContainerSnapshot> initialContainers,
        TransferPlan plan
    ) {
        Map<ItemKey, Integer> countsBefore = totalCountsByItemKey(initialPlayerSlots, initialContainers);

        // Mutable simulation state to execute TransferPlan operations end-to-end
        Map<Integer, SimSlot> playerState = new HashMap<>();
        for (SlotSnapshot slot : initialPlayerSlots) {
            playerState.put(slot.slotIndex(), SimSlot.from(slot));
        }
        Map<String, Map<Integer, SimSlot>> containerState = new HashMap<>();
        for (ContainerSnapshot container : initialContainers) {
            Map<Integer, SimSlot> slots = new HashMap<>();
            for (SlotSnapshot slot : container.slots()) {
                slots.put(slot.slotIndex(), SimSlot.from(slot));
            }
            containerState.put(container.containerId(), slots);
        }

        int executedTotal = 0;
        Set<String> touchedContainers = new HashSet<>();

        for (TransferOperation op : plan.operations()) {
            SimSlot source = playerState.get(op.sourcePlayerSlot());
            assertNotNull(source, "Missing source player slot " + op.sourcePlayerSlot());
            assertEquals(op.item(), source.item, "Source item mismatch");
            assertTrue(source.count >= op.quantity(), "Source underflow");

            Map<Integer, SimSlot> targetContainer = containerState.get(op.targetContainerId());
            assertNotNull(targetContainer, "Missing target container " + op.targetContainerId());
            SimSlot target = targetContainer.get(op.targetContainerSlot());
            assertNotNull(target, "Missing target slot " + op.targetContainerSlot());

            int sourceMaxStack = source.maxStackSize;
            source.count -= op.quantity();
            if (source.count == 0) {
                source.item = null;
                source.maxStackSize = 0;
            }

            if (target.item == null) {
                assertFalse(op.toppedExistingStack(), "Expected empty slot placement flag to be false");
                target.item = op.item();
                target.count = op.quantity();
                target.maxStackSize = sourceMaxStack;
            } else {
                assertTrue(op.toppedExistingStack(), "Expected existing stack top-off flag to be true");
                assertEquals(op.item(), target.item, "Incompatible ItemKey merged into occupied slot");
                target.count += op.quantity();
            }

            assertTrue(source.count >= 0 && (source.item == null || source.count <= source.maxStackSize));
            assertTrue(target.count >= 1 && target.count <= target.maxStackSize);

            executedTotal += op.quantity();
            touchedContainers.add(op.targetContainerId());
        }

        assertEquals(executedTotal, plan.totalItemsMoved());
        assertEquals(touchedContainers.size(), plan.affectedContainerCount());

        Map<ItemKey, Integer> countsAfter = new HashMap<>();
        for (SimSlot slot : playerState.values()) {
            assertTrue(slot.count >= 0);
            if (slot.item != null) {
                assertTrue(slot.count <= slot.maxStackSize);
                countsAfter.merge(slot.item, slot.count, Integer::sum);
            }
        }
        for (Map<Integer, SimSlot> slots : containerState.values()) {
            for (SimSlot slot : slots.values()) {
                assertTrue(slot.count >= 0);
                if (slot.item != null) {
                    assertTrue(slot.count <= slot.maxStackSize);
                    countsAfter.merge(slot.item, slot.count, Integer::sum);
                }
            }
        }

        assertEquals(countsBefore, countsAfter, "Total item counts per (itemId, componentSignature) must be conserved");
    }

    private static Map<ItemKey, Integer> totalCountsByItemKey(
        List<SlotSnapshot> playerSlots,
        List<ContainerSnapshot> containers
    ) {
        Map<ItemKey, Integer> totals = new HashMap<>();
        for (SlotSnapshot slot : playerSlots) {
            if (!slot.isEmpty()) {
                totals.merge(slot.item(), slot.count(), Integer::sum);
            }
        }
        for (ContainerSnapshot container : containers) {
            for (SlotSnapshot slot : container.slots()) {
                if (!slot.isEmpty()) {
                    totals.merge(slot.item(), slot.count(), Integer::sum);
                }
            }
        }
        return totals;
    }

    private static final class SimSlot {
        ItemKey item;
        int count;
        int maxStackSize;

        static SimSlot from(SlotSnapshot snapshot) {
            SimSlot slot = new SimSlot();
            slot.item = snapshot.item();
            slot.count = snapshot.count();
            slot.maxStackSize = snapshot.maxStackSize();
            return slot;
        }
    }
}
