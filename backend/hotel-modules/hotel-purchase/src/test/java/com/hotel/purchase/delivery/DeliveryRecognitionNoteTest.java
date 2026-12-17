package com.hotel.purchase.delivery;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DeliveryRecognitionNoteTest {

    @Test
    void hidesOnlyTheObsoleteMissingModelNoticeButKeepsActionableNotes() {
        assertNull(DeliveryRecognitionNote.normalize(DeliveryRecognitionNote.LEGACY_MOCK_NOTE));
        assertNull(DeliveryRecognitionNote.normalize(null));
        assertNull(DeliveryRecognitionNote.normalize("  "));
        assertEquals("识别失败，请手工补录明细",
                DeliveryRecognitionNote.normalize(" 识别失败，请手工补录明细 "));
        assertEquals("人工补录说明", DeliveryRecognitionNote.normalize("人工补录说明"));
    }
}
