package com.hisabkora.app.presentation.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class TimestampFormatTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    @Test
    fun `today's instant renders as Today`() {
        val noon = LocalDate.now(zone).atTime(12, 0).atZone(zone).toInstant()
        assertEquals("Today", TimestampFormat.format(noon, zone))
    }

    @Test
    fun `yesterday's instant renders as Yesterday`() {
        val yesterday = LocalDate.now(zone).minusDays(1).atTime(12, 0).atZone(zone).toInstant()
        assertEquals("Yesterday", TimestampFormat.format(yesterday, zone))
    }

    @Test
    fun `same year omits the year suffix`() {
        // The 15th of last month — always in the current year (Calendar
        // arithmetic), always in the past, always outside the Today/Yesterday
        // window. This works whether the test runs in January or December.
        val today = LocalDate.now(zone)
        val lastMonth = today.minusMonths(1).withDayOfMonth(15)
        val instant = lastMonth.atStartOfDay(zone).toInstant()
        val expected = lastMonth.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
        assertEquals(expected, TimestampFormat.format(instant, zone))
    }

    @Test
    fun `prior year includes the year suffix`() {
        // A specific prior year regardless of when the test runs.
        val oldDay = LocalDate.of(2020, 6, 15)
        val instant = oldDay.atStartOfDay(zone).toInstant()
        assertEquals("15 Jun 2020", TimestampFormat.format(instant, zone))
    }
}
