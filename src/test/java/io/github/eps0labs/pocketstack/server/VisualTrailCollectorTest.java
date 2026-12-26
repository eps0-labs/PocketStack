package io.github.eps0labs.pocketstack.server;

import io.github.eps0labs.pocketstack.domain.ItemKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisualTrailCollectorTest {
    private static final ItemKey COBBLE = ItemKey.of("minecraft:cobblestone");
    private static final ItemKey IRON = ItemKey.of("minecraft:iron_ingot");
    private static final ItemKey GOLD = ItemKey.of("minecraft:gold_ingot");

    @Test
    void zeroOrNegativeCapCollectsNothingWithoutInvokingFactory() {
        AtomicInteger factoryCalls = new AtomicInteger();
        VisualTrailCollector<ItemKey, String, String> zeroCap = new VisualTrailCollector<>(0);
        VisualTrailCollector<ItemKey, String, String> negativeCap = new VisualTrailCollector<>(-5);

        assertTrue(zeroCap.isFull());
        assertFalse(zeroCap.offer(COBBLE, "chest_a", () -> {
            factoryCalls.incrementAndGet();
            return "trail";
        }));
        assertFalse(negativeCap.offer(COBBLE, "chest_a", () -> {
            factoryCalls.incrementAndGet();
            return "trail";
        }));

        assertEquals(0, factoryCalls.get());
        assertTrue(zeroCap.build().isEmpty());
        assertTrue(negativeCap.build().isEmpty());
    }

    @Test
    void deduplicatesSameItemAndTargetAndEnforcesStrictCapInOrder() {
        AtomicInteger factoryCalls = new AtomicInteger();
        VisualTrailCollector<ItemKey, String, String> collector = new VisualTrailCollector<>(3);

        assertTrue(collector.offer(COBBLE, "chest_a", () -> {
            factoryCalls.incrementAndGet();
            return "cobble->a";
        }));
        // Duplicate (same item + same container) must be deduplicated without invoking factory
        assertFalse(collector.offer(COBBLE, "chest_a", () -> {
            factoryCalls.incrementAndGet();
            return "cobble->a-dup";
        }));
        // Same item to different container is kept
        assertTrue(collector.offer(COBBLE, "chest_b", () -> {
            factoryCalls.incrementAndGet();
            return "cobble->b";
        }));
        // Different item to same container is kept
        assertTrue(collector.offer(IRON, "chest_a", () -> {
            factoryCalls.incrementAndGet();
            return "iron->a";
        }));
        assertTrue(collector.isFull());

        // Exceeds cap -> rejected without invoking factory
        assertFalse(collector.offer(GOLD, "chest_c", () -> {
            factoryCalls.incrementAndGet();
            return "gold->c";
        }));

        assertEquals(3, factoryCalls.get());
        assertEquals(3, collector.size());
        assertEquals(List.of("cobble->a", "cobble->b", "iron->a"), collector.build());
    }

    @Test
    void canonicalizeTagIsDeterministicRegardlessOfCompoundKeyInsertionOrder() {
        CompoundTag tagA = new CompoundTag();
        tagA.putInt("b", 2);
        tagA.putString("a", "alpha");
        CompoundTag nestedA = new CompoundTag();
        nestedA.putInt("z", 9);
        nestedA.putInt("m", 3);
        tagA.put("nested", nestedA);
        ListTag listA = new ListTag();
        listA.add(StringTag.valueOf("first"));
        listA.add(StringTag.valueOf("second"));
        tagA.put("list", listA);

        CompoundTag tagB = new CompoundTag();
        ListTag listB = new ListTag();
        listB.add(StringTag.valueOf("first"));
        listB.add(StringTag.valueOf("second"));
        tagB.put("list", listB);
        CompoundTag nestedB = new CompoundTag();
        nestedB.putInt("m", 3);
        nestedB.putInt("z", 9);
        tagB.put("nested", nestedB);
        tagB.putString("a", "alpha");
        tagB.putInt("b", 2);

        CompoundTag tagDifferent = new CompoundTag();
        tagDifferent.putInt("b", 2);
        tagDifferent.putString("a", "beta");

        assertEquals(
            ItemComponentSignature.canonicalizeTag(tagA),
            ItemComponentSignature.canonicalizeTag(tagB)
        );
        assertNotEquals(
            ItemComponentSignature.canonicalizeTag(tagA),
            ItemComponentSignature.canonicalizeTag(tagDifferent)
        );
    }
}
