package icu.epochcraft.antilitematica.signal

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HandshakeParserTest {
    private fun field(value: String): ByteArray {
        val data = value.encodeToByteArray()
        require(data.size < 128)
        return byteArrayOf(data.size.toByte()) + data
    }

    @Test
    fun `parse an explicit list and reject unrelated or truncated data`() {
        val channel = "fabric:login"
        val id = field("fabric:login/modlist")
        val data = field("""{"mods":{"Litematica":"1.0"}}""")
        assertEquals(mapOf("litematica" to "1.0"), HandshakeParser.parse(channel, id + data)?.mods)
        assertNull(HandshakeParser.parse(channel, field("fabric:login/settings") + data))
        assertNull(HandshakeParser.parse(channel, id + data.copyOf(data.size - 1)))
        assertNull(HandshakeParser.parse(channel, id + field("""{"mods":{"litematica":false}}""")))
        assertNull(HandshakeParser.parse(channel, id + field("""{"mods":{"litematica":{}}}""")))
    }

    @Test
    fun `reject overlong VarInts and invalid UTF-8`() {
        val data = field("26.4.1") + field("""{"mods":{"test":"1"}}""")
        assertNull(HandshakeParser.parse("fabric:handshake", ByteArray(5) { 0x80.toByte() } + byteArrayOf(0) + data))
        assertNull(HandshakeParser.parse("fabric:handshake", byteArrayOf(0, 1, -1) + field("""{"mods":{"a":"1"}}""")))
        assertNull(HandshakeParser.parse("fabric:handshake", byteArrayOf(0, -1)))
    }
}
