package icu.epochcraft.antilitematica.guard

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlacementLookTest {
    @Test
    fun `a long pause or a changed view interrupts a sequence`() {
        val look = PlacementLook()
        assertFalse(look.repeated(90f, 15f, 0, 3000))
        assertFalse(look.repeated(90f, 15f, 5000, 3000))
        assertTrue(look.repeated(90f, 15f, 5100, 3000))
        assertFalse(look.repeated(90f, 60f, 5200, 3000))
    }
}
