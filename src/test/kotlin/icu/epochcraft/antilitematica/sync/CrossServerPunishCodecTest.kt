package icu.epochcraft.antilitematica.sync

import icu.epochcraft.antilitematica.database.BanRecord
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.UUID

class CrossServerPunishCodecTest {

    private val uuid = UUID.fromString("8c0ef366-9bf5-4b76-a810-c239f4b9ab8d")

    @Test
    fun `temporary ban carries expiry and resolves remaining time`() {
        val now = 1_800_000_000_000L
        val expiresAt = now + 90_000L

        val decoded = CrossServerPunishCodec.decode(
            CrossServerPunishCodec.encode(uuid, "Alex", "test", expiresAt, sentAt = now),
        )

        assertEquals("tempban-v2", decoded.action)
        assertEquals(expiresAt, decoded.expiresAt)
        assertEquals(90_000L, decoded.durationMillisAt(now))
        assertNull(decoded.durationMillisAt(expiresAt))
    }

    @Test
    fun `permanent ban keeps legacy action`() {
        val decoded = CrossServerPunishCodec.decode(
            CrossServerPunishCodec.encode(uuid, "Alex", "test", BanRecord.PERMANENT, sentAt = 10L),
        )

        assertEquals("ban", decoded.action)
        assertEquals(BanRecord.PERMANENT, decoded.durationMillisAt(10L))
    }

    @Test
    fun `legacy temporary ban without expiry is ignored`() {
        val legacyMessage = ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                output.writeUTF(uuid.toString())
                output.writeUTF("tempban")
                output.writeUTF("legacy")
                output.writeLong(10L)
                output.writeUTF("Alex")
            }
            bytes.toByteArray()
        }

        val decoded = CrossServerPunishCodec.decode(legacyMessage)

        assertNull(decoded.durationMillisAt(10L))
    }
}
