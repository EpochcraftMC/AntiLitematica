package icu.epochcraft.antilitematica.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DurationParserTest {

    @Test
    fun `malformed manual bans never default to a permanent or truncated duration`() {
        for (value in listOf(null, "", "0d", "-2", "oops7d", "1h2m", "99year", "999999999999d")) {
            assertNull(DurationParser.parseBanDuration(value), value)
        }
        assertEquals(-1L, DurationParser.parseBanDuration("Permanent"))
        assertEquals(-1L, DurationParser.parseBanDuration("-1"))
        assertEquals(60_000L, DurationParser.parseBanDuration(" 1 M "))
    }

    @Test
    fun `durations survive saving and reloading configuration`() {
        for (duration in listOf(-1L, 0L, 750L, 1_501L, 90_000L, 5_400_000L, 90_000_000L, Long.MAX_VALUE)) {
            assertEquals(duration, DurationParser.parseMillis(DurationParser.format(duration)))
        }
    }

    @Test
    fun `parses common units`() {
        assertEquals(30_000L, DurationParser.parseMillis("30s"))
        assertEquals(300_000L, DurationParser.parseMillis("5m"))
        assertEquals(604_800_000L, DurationParser.parseMillis("1w"))
    }

    @Test
    fun `saturates duration multiplication overflow`() {
        assertEquals(Long.MAX_VALUE, DurationParser.parseMillis("999999999999d"))
    }

    @Test
    fun `computes safe expiration timestamps`() {
        assertEquals(1_500L, DurationParser.expiresAt(1_000L, 500L))
        assertEquals(1_000L, DurationParser.expiresAt(1_000L, 0L))
        assertEquals(-1L, DurationParser.expiresAt(1_000L, -1L))
        assertEquals(Long.MAX_VALUE, DurationParser.expiresAt(1_000L, Long.MAX_VALUE))
    }
}
