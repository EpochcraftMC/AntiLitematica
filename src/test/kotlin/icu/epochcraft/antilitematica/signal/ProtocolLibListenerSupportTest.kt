package icu.epochcraft.antilitematica.signal

import com.comphenix.protocol.PacketType
import com.comphenix.protocol.events.PacketEvent
import com.comphenix.protocol.events.ListeningWhitelist
import com.comphenix.protocol.utility.MinecraftVersion
import com.comphenix.protocol.wrappers.MinecraftKey
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNull
import com.comphenix.protocol.events.ListenerOptions
import com.comphenix.protocol.events.PacketListener
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

class ProtocolLibListenerSupportTest {

    class FakeStructureModifier(private val value: Any?) {
        fun read(index: Int): Any? = if (index == 0) value else null
    }

    @Test
    fun `reads the first value from ProtocolLib structure modifiers`() {
        val value = "fabric:login"

        assertEquals(value, ProtocolLibListenerSupport.readFirst(FakeStructureModifier(value)))
        assertEquals(null, ProtocolLibListenerSupport.readFirst(null))
    }

    @Test
    fun `creates the correct synchronous ProtocolLib whitelist`() {
        MinecraftVersion.setCurrentVersion(MinecraftVersion(26, 4, 1))
        val packetType = PacketType.Play.Client.USE_ITEM_ON

        val whitelist = ProtocolLibListenerSupport.createWhitelist(listOf(packetType), synchronous = true)
            as ListeningWhitelist

        assertEquals(setOf(packetType), whitelist.types)
        assertTrue(whitelist.options.contains(ListenerOptions.SYNC))
        assertEquals(ListeningWhitelist.EMPTY_WHITELIST, ProtocolLibListenerSupport.emptyWhitelist())
    }

    @Test
    fun `dynamic listener proxy implements Object methods`() {
        val listener = packetListenerProxy()

        assertTrue(listener == listener)
        assertFalse(listener == packetListenerProxy())
        assertNotNull(listener.toString())
        assertEquals(System.identityHashCode(listener), listener.hashCode())
    }

    class PayloadFixture(val id: MinecraftKey, val payload: ByteArray)

    class PacketFixture(payload: PayloadFixture?, channel: String?, bytes: ByteArray?) {
        val customPacketPayloads = FakeStructureModifier(payload)
        val strings = FakeStructureModifier(channel)
        val byteArrays = FakeStructureModifier(bytes)
    }

    @Test
    fun `can bind the actual container returned by a ProtocolLib event`() {
        val container = PacketEvent::class.java.getMethod("getPacket").returnType
        assertEquals("com.comphenix.protocol.events.PacketContainer", container.name)
        assertNotNull(container.getMethod("getCustomPacketPayloads"))
        ProtocolPayloadReader(container)
    }

    @Test
    fun `uses wrapper ID and bytes together even if other fields are absent`() {
        val data = byteArrayOf(1, 2, 3)
        val packet = PacketFixture(PayloadFixture(MinecraftKey("fabric", "login"), data), null, null)
        val result = ProtocolPayloadReader(packet.javaClass).read(packet)
        assertEquals("fabric:login", result?.channel)
        assertArrayEquals(data, result?.bytes)
    }

    @Test
    fun `accepts legacy layout and ignores unrelated wrapped data`() {
        val data = byteArrayOf(42)
        val reader = ProtocolPayloadReader(PacketFixture::class.java)
        assertArrayEquals(data, reader.read(PacketFixture(null, "fml:handshake", data))?.bytes)
        val payload = PayloadFixture(MinecraftKey("minecraft", "brand"), data)
        assertNull(reader.read(PacketFixture(payload, "fabric:login", data)))
        assertNull(reader.read(PacketFixture(null, "fabric:login", null)))
    }

    private fun packetListenerProxy(): PacketListener {
        val emptyWhitelist = ListeningWhitelist.EMPTY_WHITELIST
        return Proxy.newProxyInstance(
            PacketListener::class.java.classLoader,
            arrayOf(PacketListener::class.java),
        ) { proxy, method, args ->
            if (method.declaringClass == Any::class.java) {
                ProtocolLibListenerSupport.objectMethod(proxy, method, args)
            } else when (method.name) {
                "getSendingWhitelist", "getReceivingWhitelist" -> emptyWhitelist
                else -> null
            }
        } as PacketListener
    }
}
