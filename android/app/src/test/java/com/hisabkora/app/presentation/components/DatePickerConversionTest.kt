package com.hisabkora.app.presentation.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class DatePickerConversionTest {

    private val dhakaZone: ZoneId = ZoneId.of("Asia/Dhaka") // UTC+6

    @Test
    fun `late night Dhaka instant maps to same calendar date in picker UTC millis`() {
        val lateNight = LocalDate.of(2026, 12, 6).atTime(23, 30).atZone(dhakaZone).toInstant().toEpochMilli()
        val utcMillis = DatePickerConversion.toPickerUtcMillis(lateNight, dhakaZone)
        val utcDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 6), utcDate)
    }

    @Test
    fun `early morning Dhaka instant maps to same calendar date without shifting backward`() {
        val earlyMorning = LocalDate.of(2026, 12, 6).atTime(1, 0).atZone(dhakaZone).toInstant().toEpochMilli()
        val utcMillis = DatePickerConversion.toPickerUtcMillis(earlyMorning, dhakaZone)
        val roundTripped = DatePickerConversion.fromPickerUtcMillis(utcMillis, earlyMorning, dhakaZone)
        val roundTrippedDate = Instant.ofEpochMilli(roundTripped).atZone(dhakaZone).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 6), roundTrippedDate)
    }

    @Test
    fun `fromPickerUtcMillis preserves calendar date even with null previous instant`() {
        val selectedUtc = LocalDate.of(2026, 12, 15).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val localMillis = DatePickerConversion.fromPickerUtcMillis(selectedUtc, preserveTimeOfMillis = null, zone = dhakaZone)
        val actualDate = Instant.ofEpochMilli(localMillis).atZone(dhakaZone).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 15), actualDate)
    }
}
