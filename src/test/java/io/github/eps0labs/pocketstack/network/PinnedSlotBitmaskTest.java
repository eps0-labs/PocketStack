package io.github.eps0labs.pocketstack.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PinnedSlotBitmaskTest {
    @Test
    void preservesAllValidSlotBitsZeroThroughThirtyFive() {
        long validMask = (1L << 0) | (1L << 8) | (1L << 9) | (1L << 35);
        assertEquals(validMask, QuickStackRequestPayload.sanitizeBitmask(validMask));
        assertEquals(QuickStackRequestPayload.VALID_PIN_MASK, QuickStackRequestPayload.sanitizeBitmask(QuickStackRequestPayload.VALID_PIN_MASK));
    }

    @Test
    void stripsOutOfRangeHighBitsAndNegativeSignBits() {
        long validBits = (1L << 0) | (1L << 15) | (1L << 35);
        long tainted = validBits | (1L << 36) | (1L << 48) | (1L << 63);

        assertEquals(validBits, QuickStackRequestPayload.sanitizeBitmask(tainted));
        assertEquals(0L, QuickStackRequestPayload.sanitizeBitmask(1L << 36));
        assertEquals(0L, QuickStackRequestPayload.sanitizeBitmask(Long.MIN_VALUE));
        assertEquals(QuickStackRequestPayload.VALID_PIN_MASK, QuickStackRequestPayload.sanitizeBitmask(-1L));
    }

    @Test
    void requestPayloadConstructorAlwaysSanitizesBitmask() {
        long expected = (1L << 2) | (1L << 35);
        QuickStackRequestPayload payload = new QuickStackRequestPayload(expected | (1L << 37) | (1L << 62));

        assertEquals(expected, payload.pinnedSlotBitmask());
    }
}
