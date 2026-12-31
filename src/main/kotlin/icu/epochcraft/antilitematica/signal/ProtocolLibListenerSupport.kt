package icu.epochcraft.antilitematica.signal

import java.lang.reflect.Array as ReflectArray
import java.lang.reflect.Method

/** 通过反射构造 ProtocolLib 监听器需要的 whitelist，并为动态代理实现 Object 方法。 */
internal object ProtocolLibListenerSupport {

    private const val EVENTS_PACKAGE = "com.comphenix.protocol.events"

    fun createWhitelist(packetTypes: Iterable<Any>, synchronous: Boolean): Any {
        val types = packetTypes.toList()
        val whitelistClass = Class.forName("$EVENTS_PACKAGE.ListeningWhitelist")
        val builder = whitelistClass.getMethod("newBuilder").invoke(null)
        val builderClass = builder.javaClass

        val collectionTypes = builderClass.methods.firstOrNull { method ->
            method.name == "types" && method.parameterCount == 1 &&
                method.parameterTypes[0] == Collection::class.java
        }
        if (collectionTypes != null) {
            collectionTypes.invoke(builder, types)
        } else {
            val arrayTypes = builderClass.methods.firstOrNull { method ->
                method.name == "types" && method.parameterCount == 1 && method.parameterTypes[0].isArray
            } ?: error("ProtocolLib ListeningWhitelist.Builder has no compatible types method")
            val packetArray = ReflectArray.newInstance(arrayTypes.parameterTypes[0].componentType, types.size)
            types.forEachIndexed { index, packetType -> ReflectArray.set(packetArray, index, packetType) }
            arrayTypes.invoke(builder, packetArray)
        }

        val normal = builderClass.methods.firstOrNull { it.name == "normal" && it.parameterCount == 0 }
        if (normal != null) {
            normal.invoke(builder)
        } else {
            val priorityClass = Class.forName("$EVENTS_PACKAGE.ListenerPriority")
            val normalPriority = priorityClass.enumConstants.first { (it as Enum<*>).name == "NORMAL" }
            builderClass.getMethod("priority", priorityClass).invoke(builder, normalPriority)
        }

        if (synchronous) addSyncOption(builder, builderClass)
        return builderClass.getMethod("build").invoke(builder)
    }

    fun emptyWhitelist(): Any =
        Class.forName("$EVENTS_PACKAGE.ListeningWhitelist").getField("EMPTY_WHITELIST").get(null)

    /** Read the first value from a ProtocolLib StructureModifier without linking its class. */
    fun readFirst(modifier: Any?): Any? {
        if (modifier == null) return null
        return try {
            val method = try {
                modifier.javaClass.getMethod("readSafely", Int::class.javaPrimitiveType)
            } catch (_: NoSuchMethodException) {
                modifier.javaClass.getMethod("read", Int::class.javaPrimitiveType)
            }
            method.invoke(modifier, 0)
        } catch (_: ReflectiveOperationException) {
            null
        }
    }

    /** Must be called only for methods declared by java.lang.Object. */
    fun objectMethod(proxy: Any, method: Method, args: Array<out Any?>?): Any? = when (method.name) {
        "equals" -> proxy === args?.getOrNull(0)
        "hashCode" -> System.identityHashCode(proxy)
        "toString" -> "AntiLitematicaPacketListener@${Integer.toHexString(System.identityHashCode(proxy))}"
        else -> null
    }

    private fun addSyncOption(builder: Any, builderClass: Class<*>) {
        val optionsClass = Class.forName("$EVENTS_PACKAGE.ListenerOptions")
        val syncOption = optionsClass.enumConstants.first { (it as Enum<*>).name == "SYNC" }
        val optionsMethod = builderClass.methods.firstOrNull { method ->
            method.name == "options" && method.parameterCount == 1 &&
                method.parameterTypes[0] == Collection::class.java
        }
        if (optionsMethod != null) {
            optionsMethod.invoke(builder, setOf(syncOption))
            return
        }

        val arrayOptions = builderClass.methods.firstOrNull { method ->
            method.name == "options" && method.parameterCount == 1 && method.parameterTypes[0].isArray
        } ?: error("ProtocolLib ListeningWhitelist.Builder has no compatible options method")
        val optionArray = ReflectArray.newInstance(arrayOptions.parameterTypes[0].componentType, 1)
        ReflectArray.set(optionArray, 0, syncOption)
        arrayOptions.invoke(builder, optionArray)
    }
}
