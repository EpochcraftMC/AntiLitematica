package icu.epochcraft.antilitematica.sync

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.DataInputStream
import java.util.UUID

class ProxyMessageTest {
    @Test
    fun `forwarded tempban preserves the deadline after proxy transit`() {
        val id = UUID.randomUUID()
        val payload = CrossServerPunishCodec.encode(id, "Alex", "测试", 12_000L, 2_000L)
        val request = ProxyMessage("al:punish", payload).forward()
        val response = DataInputStream(request.inputStream()).use { input ->
            assertEquals("Forward", input.readUTF())
            assertEquals("ALL", input.readUTF())
            input.readBytes()
        }
        for (carrier in listOf("BungeeCord", "bungeecord:main")) {
            val frame = requireNotNull(ProxyMessage.receive(carrier, response))
            assertEquals("al:punish", frame.subChannel)
            val decoded = CrossServerPunishCodec.decode(frame.data)
            assertEquals(id, decoded.uuid)
            assertEquals(9_000L, decoded.durationMillisAt(3_000L))
        }
        assertNull(ProxyMessage.receive("al:punish", response))
        assertNull(ProxyMessage.receive("BungeeCord", response.copyOf(response.size - 1)))
        assertNull(ProxyMessage.receive("BungeeCord", response + 0.toByte()))
        assertNull(ProxyMessage.receive("BungeeCord", request))
    }
}
