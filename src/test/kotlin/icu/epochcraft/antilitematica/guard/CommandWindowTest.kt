package icu.epochcraft.antilitematica.guard

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CommandWindowTest {
    @Test
    fun `limit is inclusive and the oldest command expires at the window boundary`() {
        val window = CommandWindow()
        assertFalse(window.exceeds(0, 2000, 2))
        assertFalse(window.exceeds(1500, 2000, 2))
        assertTrue(window.exceeds(1999, 2000, 2))
        assertFalse(window.exceeds(2000, 2000, 2))
        assertTrue(window.exceeds(2001, 2000, 2))
        assertFalse(window.exceeds(3500, 2000, 2))
    }
}
