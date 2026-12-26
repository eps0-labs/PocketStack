package io.github.eps0labs.pocketstack.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlotProtectionPolicyTest {
    private static final ItemKey STONE = ItemKey.of("minecraft:stone");
    private static final ItemKey SWORD = ItemKey.of("minecraft:diamond_sword");

    @Test
    void noneProtectsNothing() {
        SlotProtectionPolicy policy = SlotProtectionPolicy.none();
        assertFalse(policy.isProtected(0, SlotSnapshot.of(0, STONE, 16, 64)));
        assertFalse(policy.isProtected(15, SlotSnapshot.of(15, STONE, 16, 64)));
        assertFalse(policy.isProtected(35, SlotSnapshot.empty(35)));
    }

    @Test
    void hotbarExcludedProtectsSlotsZeroThroughEightOnly() {
        SlotProtectionPolicy policy = SlotProtectionPolicy.hotbarExcluded();

        for (int slot = 0; slot <= 8; slot++) {
            assertTrue(policy.isProtected(slot, SlotSnapshot.of(slot, STONE, 1, 64)));
        }
        for (int slot = 9; slot <= 35; slot++) {
            assertFalse(policy.isProtected(slot, SlotSnapshot.of(slot, STONE, 1, 64)));
        }
        assertFalse(policy.isProtected(-1, SlotSnapshot.empty(0)));
    }

    @Test
    void pinnedBitmaskProtectsValidBitsAndIgnoresOutOfRangeSlots() {
        long mask = (1L << 0) | (1L << 8) | (1L << 9) | (1L << 35) | (1L << 40);
        SlotProtectionPolicy policy = SlotProtectionPolicy.pinnedBitmask(mask);

        assertTrue(policy.isProtected(0, SlotSnapshot.of(0, STONE, 1, 64)));
        assertTrue(policy.isProtected(8, SlotSnapshot.of(8, STONE, 1, 64)));
        assertTrue(policy.isProtected(9, SlotSnapshot.of(9, STONE, 1, 64)));
        assertTrue(policy.isProtected(35, SlotSnapshot.of(35, STONE, 1, 64)));

        assertFalse(policy.isProtected(1, SlotSnapshot.of(1, STONE, 1, 64)));
        assertFalse(policy.isProtected(20, SlotSnapshot.of(20, STONE, 1, 64)));
        assertFalse(policy.isProtected(-1, SlotSnapshot.empty(0)));
        assertFalse(policy.isProtected(36, SlotSnapshot.empty(36)));
        assertFalse(policy.isProtected(40, SlotSnapshot.empty(40)));
    }

    @Test
    void standardPolicyCombinesHotbarRuleAndPinnedBitmask() {
        long pinnedMask = (1L << 2) | (1L << 14);

        SlotProtectionPolicy excludeHotbar = SlotProtectionPolicy.standard(false, pinnedMask);
        assertTrue(excludeHotbar.isProtected(0, SlotSnapshot.of(0, STONE, 1, 64)));
        assertTrue(excludeHotbar.isProtected(2, SlotSnapshot.of(2, STONE, 1, 64)));
        assertTrue(excludeHotbar.isProtected(14, SlotSnapshot.of(14, STONE, 1, 64)));
        assertFalse(excludeHotbar.isProtected(15, SlotSnapshot.of(15, STONE, 1, 64)));

        SlotProtectionPolicy includeHotbar = SlotProtectionPolicy.standard(true, pinnedMask);
        assertFalse(includeHotbar.isProtected(0, SlotSnapshot.of(0, STONE, 1, 64)));
        assertTrue(includeHotbar.isProtected(2, SlotSnapshot.of(2, STONE, 1, 64)));
        assertTrue(includeHotbar.isProtected(14, SlotSnapshot.of(14, STONE, 1, 64)));
        assertFalse(includeHotbar.isProtected(15, SlotSnapshot.of(15, STONE, 1, 64)));
    }

    @Test
    void customSuitePolicyComposesWithOr() {
        SlotProtectionPolicy protectSwords = (index, slot) ->
            !slot.isEmpty() && slot.item().itemId().endsWith("_sword");
        SlotProtectionPolicy combined = SlotProtectionPolicy.standard(true, 1L << 10).or(protectSwords);

        assertTrue(combined.isProtected(10, SlotSnapshot.of(10, STONE, 8, 64)));
        assertTrue(combined.isProtected(12, SlotSnapshot.of(12, SWORD, 1, 1)));
        assertFalse(combined.isProtected(12, SlotSnapshot.of(12, STONE, 8, 64)));
    }
}
