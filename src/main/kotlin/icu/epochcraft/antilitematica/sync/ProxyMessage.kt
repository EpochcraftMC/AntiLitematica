package icu.epochcraft.antilitematica.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** BungeeCord Forward 请求包含目标服，回包从子通道名开始。 */
internal data class ProxyMessage(val subChannel: String, val data: ByteArray) {
    fun forward(): ByteArray {
        require(data.size <= Short.MAX_VALUE)
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use {
            it.writeUTF("Forward")
            it.writeUTF("ALL")
            it.writeUTF(subChannel)
            it.writeShort(data.size)
            it.write(data)
        }
        return out.toByteArray()
    }

    companion object {
        const val CHANNEL = "BungeeCord"
        const val VIOLATION = "al:violation"
        const val PUNISH = "al:punish"

        fun receive(channel: String, message: ByteArray): ProxyMessage? {
            if (channel != CHANNEL && channel != "bungeecord:main") return null
            return try {
                DataInputStream(ByteArrayInputStream(message)).use { input ->
                    val subChannel = input.readUTF()
                    if (subChannel != VIOLATION && subChannel != PUNISH) return null
                    val size = input.readUnsignedShort()
                    if (size !in 1..Short.MAX_VALUE || size != input.available()) return null
                    ProxyMessage(subChannel, ByteArray(size).also(input::readFully))
                }
            } catch (_: IOException) {
                null
            }
        }
    }
}
