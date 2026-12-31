package icu.epochcraft.antilitematica.detection

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class DetectionCooldownsTest {
    private val uuid = UUID.randomUUID()
    private var now = 1L
    private val cooldowns = DetectionCooldowns { now }

    @Test
    fun `cancelled and failed events release the cooldown`() {
        assertFalse(cooldowns.emit(uuid, false, 100) { false })
        assertThrows(IllegalStateException::class.java) { cooldowns.emit(uuid, false, 100) { error("cancel") } }
        assertTrue(cooldowns.emit(uuid, false, 100) { true })
    }

    @Test
    fun `audit events cannot hide detections and cooldown ends exactly on time`() {
        assertTrue(cooldowns.emit(uuid, true, 100) { true })
        assertTrue(cooldowns.emit(uuid, false, 100) { true })
        now += 99
        assertFalse(cooldowns.emit(uuid, false, 100) { error("must not emit") })
        now++
        assertTrue(cooldowns.emit(uuid, false, 100) { true })
        cooldowns.remove(uuid)
        assertTrue(cooldowns.emit(uuid, false, 100) { true })
    }
}
