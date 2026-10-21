package com.hisabkora.app.domain.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The confidence aggregation rules. These matter because the Review screen's
 * "Retake / Enter manually" fallback is driven by [FieldConfidence.overall] —
 * get this wrong and the user either loses a readable receipt or is shown an
 * empty form for a scan that worked.
 */
class FieldConfidenceTest {

    @Test
    fun `all HIGH yields HIGH overall`() {
        val c = FieldConfidence(Confidence.HIGH, Confidence.HIGH, Confidence.HIGH)
        assertEquals(Confidence.HIGH, c.overall)
        assertTrue(c.anyExtracted)
        assertEquals(3, c.recognisedCount)
    }

    @Test
    fun `overall is the weakest field not the average`() {
        // Two perfect fields must not paper over one bad one — averaging would
        // let a confident merchant hide a wrong total.
        val c = FieldConfidence(Confidence.HIGH, Confidence.HIGH, Confidence.LOW)
        assertEquals(Confidence.LOW, c.overall)
        assertTrue(c.anyExtracted)
    }

    @Test
    fun `single NONE makes overall NONE`() {
        val c = FieldConfidence(Confidence.HIGH, Confidence.NONE, Confidence.HIGH)
        assertEquals(Confidence.NONE, c.overall)
        assertFalse(c.anyExtracted)
    }

    @Test
    fun `NOTHING reports zero recognised fields`() {
        assertEquals(0, FieldConfidence.NOTHING.recognisedCount)
        assertFalse(FieldConfidence.NOTHING.anyExtracted)
    }

    @Test
    fun `recognisedCount counts every non-NONE field`() {
        assertEquals(1, FieldConfidence(Confidence.LOW, Confidence.NONE, Confidence.NONE).recognisedCount)
        assertEquals(2, FieldConfidence(Confidence.MEDIUM, Confidence.HIGH, Confidence.NONE).recognisedCount)
        // NONE is not recognised — only two of three are.
        assertEquals(2, FieldConfidence(Confidence.NONE, Confidence.HIGH, Confidence.MEDIUM).recognisedCount)
    }

    @Test
    fun `confidence enum orders from most to least trustworthy`() {
        // The enum is declared in trust order (HIGH first). Because [overall]
        // uses maxOf-by-ordinal, that ordering IS the ranking the UI relies
        // on. Reordering the constants would silently flip which aggregate
        // wins — this test guards against that.
        assertTrue(Confidence.HIGH.ordinal < Confidence.MEDIUM.ordinal)
        assertTrue(Confidence.MEDIUM.ordinal < Confidence.LOW.ordinal)
        assertTrue(Confidence.LOW.ordinal < Confidence.NONE.ordinal)
    }
}