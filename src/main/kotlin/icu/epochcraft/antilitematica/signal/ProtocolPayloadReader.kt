package icu.epochcraft.antilitematica.signal

import java.lang.reflect.Method

/** 反射只依赖运行时 PacketContainer 提供的方法。 */
internal class ProtocolPayloadReader(container: Class<*>) {
    private val wrapped = container.getter("getCustomPacketPayloads")
    private val keys = container.getter("getMinecraftKeys")
    private val strings = container.getter("getStrings")
    private val bytes = container.getter("getByteArrays")

    data class Payload(val channel: String, val bytes: ByteArray)

    fun read(packet: Any): Payload? {
        // 现代协议中 ID 和数据属于同一个 CustomPacketPayloadWrapper。
        val payload = wrapped.first(packet)
        if (payload != null) {
            val key = payload.call("getId") ?: return null
            val channel = key.call("getFullKey") as? String ?: return null
            if (!HandshakeParser.isHandshakeChannel(channel)) return null
            return Payload(channel, payload.call("getPayload") as? ByteArray ?: return null)
        }
        val channel = keys.first(packet)?.call("getFullKey") as? String
            ?: strings.first(packet) as? String ?: return null
        if (!HandshakeParser.isHandshakeChannel(channel)) return null
        return Payload(channel, bytes.first(packet) as? ByteArray ?: return null)
    }

    private fun Class<*>.getter(name: String): Method? =
        try { getMethod(name) } catch (_: NoSuchMethodException) { null }

    private fun Any.call(name: String): Any? = javaClass.getter(name)?.invoke(this)

    private fun Method?.first(packet: Any): Any? =
        try {
            ProtocolLibListenerSupport.readFirst(this?.invoke(packet))
        } catch (_: ReflectiveOperationException) {
            null
        }
}
