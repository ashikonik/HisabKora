package com.hisabkora.app.presentation.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats an [Instant] for display on the dashboard.
 *
 * Renders dates the way a person would read them in a ledger:
 * "Today", "Yesterday", "Mon 14 Oct", "14 Oct 2025". The year is suppressed
 * for the current year to keep rows compact — the full year remains visible
 * the first time a transaction crosses into a new one.
 *
 * Kept presentation-only on purpose, the same way [Money] is. Localisation
 * lives here; the domain [Instant] never learns how the UI talks.
 */
object TimestampFormat {

    /**
     * Formats using the device's local time zone. Pass [zone] explicitly from
     * tests to keep them deterministic.
     */
    fun format(
        instant: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val date = instant.atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when {
            date == today -> "Today"
            date == today.minusDays(1) -> "Yesterday"
            date.year == today.year ->
                date.format(DateTimeFormatter.ofPattern("d MMM", locale))
            else ->
                date.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
        }
    }
}
