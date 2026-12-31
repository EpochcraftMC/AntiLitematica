package icu.epochcraft.antilitematica.signal

import icu.epochcraft.antilitematica.AntiLitematica
import icu.epochcraft.antilitematica.detection.DetectionSource
import icu.epochcraft.antilitematica.event.DetectionType
import icu.epochcraft.antilitematica.util.Scheduler
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.net.SocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * FML / Fabric Mod List 深度解析（需服务端安装 ProtocolLib，由 [HandshakeDetectorFactory] 反射加载）。
 *
 * 仅处理客户端实际发送且格式匹配的载荷。缺失列表不代表玩家未安装某个模组。
 *
 * 实现说明：本类不引用任何 ProtocolLib 类型（全反射 + Proxy 实现 PacketListener），
 * 因此编译期无 ProtocolLib 依赖，服务端未安装时由工厂直接跳过。
 *
 * @author 阿清
 */
class ModListHandshakeDetector(private val plugin: AntiLitematica) : Listener {

    private var manager: Any? = null
    private var listener: Any? = null

    // 反射缓存的方法
    private var getPlayer: Method? = null
    private var getPacket: Method? = null
    private lateinit var payloadReader: ProtocolPayloadReader
    private var isPlayerTemporary: Method? = null

    private data class PendingModList(val parsed: HandshakeParser.ParsedModList, val expiresAt: Long)
    private val pendingByAddress = ConcurrentHashMap<SocketAddress, PendingModList>()

    /** 本次会话已记录过 mod 列表的玩家（防 configuration + play 重复记录） */
    private val recorded = ConcurrentHashMap.newKeySet<UUID>()

    /** 会话 mod 档案：uuid -> 本次握手解析的 mod 列表（供二次验证交叉核对） */
    private val sessionMods = ConcurrentHashMap<UUID, HandshakeParser.ParsedModList>()

    // ---- 配置缓存 ----
    @Volatile private var enabled = false
    private var bannedModIds: Set<String> = emptySet()
    private var detectModChanges = true
    private var logAll = false

    /** 获取玩家本次握手上报的 mod 列表（无则 null） */
    fun sessionModsOf(player: Player): HandshakeParser.ParsedModList? = sessionMods[player.uniqueId]

    /** 启动监听（由 HandshakeDetectorFactory 在确认 ProtocolLib 存在后调用） */
    fun start() {
        try {
            startListener()
        } catch (e: Exception) {
            shutdown()
            plugin.logger.warning("Mod List 深度解析启动失败，已跳过: ${e.message}")
        }
    }

    private fun startListener() {
        reload()
        if (!enabled) {
            plugin.logger.info("Mod List 深度解析已关闭（config.yml mod-list.enabled）")
            return
        }

        // 反射获取 ProtocolManager
        val library = Class.forName("com.comphenix.protocol.ProtocolLibrary")
        manager = library.getMethod("getProtocolManager").invoke(null)

        // 反射获取各阶段 CUSTOM_PAYLOAD 包类型（按 ProtocolLib 版本可用性降级）
        val packetTypes = buildSet<Any> {
            runCatching {
                val playClient = Class.forName("com.comphenix.protocol.PacketType\$Play\$Client")
                add(playClient.getField("CUSTOM_PAYLOAD").get(null))
            }
            runCatching {
                val loginClient = Class.forName("com.comphenix.protocol.PacketType\$Login\$Client")
                add(loginClient.getField("CUSTOM_PAYLOAD").get(null))
            }
            runCatching {
                val configClient = Class.forName("com.comphenix.protocol.PacketType\$Configuration\$Client")
                add(configClient.getField("CUSTOM_PAYLOAD").get(null))
            }
        }
        if (packetTypes.isEmpty()) {
            plugin.logger.warning("ProtocolLib 未暴露 CUSTOM_PAYLOAD 包类型，Mod List 深度解析已跳过")
            return
        }
        val receivingWhitelist = ProtocolLibListenerSupport.createWhitelist(packetTypes, synchronous = false)
        val sendingWhitelist = ProtocolLibListenerSupport.emptyWhitelist()

        // Proxy 实现 PacketListener 接口（避免继承抽象类 PacketAdapter）
        val listenerClass = Class.forName("com.comphenix.protocol.events.PacketListener")
        val eventClass = Class.forName("com.comphenix.protocol.events.PacketEvent")
        getPlayer = eventClass.getMethod("getPlayer")
        getPacket = eventClass.getMethod("getPacket")
        isPlayerTemporary = eventClass.methods.firstOrNull {
            it.name == "isPlayerTemporary" && it.parameterCount == 0
        }
        payloadReader = ProtocolPayloadReader(eventClass.getMethod("getPacket").returnType)

        listener = Proxy.newProxyInstance(
            listenerClass.classLoader,
            arrayOf(listenerClass),
        ) { proxy, method, args ->
            if (method.declaringClass == Any::class.java) {
                ProtocolLibListenerSupport.objectMethod(proxy, method, args)
            } else when (method.name) {
                "onPacketReceiving" -> {
                    runCatching { handleReceiving(args[0]) }
                    null
                }
                "onPacketSending" -> null
                "getPlugin" -> plugin
                "getSendingWhitelist" -> sendingWhitelist
                "getReceivingWhitelist" -> receivingWhitelist
                else -> null
            }
        }

        manager!!.javaClass.getMethod("addPacketListener", listenerClass).invoke(manager, listener)
        plugin.logger.info(
            "FML/Fabric Mod List 深度解析已启用（阶段=${packetTypes.size}, 禁用 mod=${bannedModIds.size}, 变化追踪=${detectModChanges}）"
        )
    }

    fun shutdown() {
        enabled = false
        runCatching {
            if (manager != null && listener != null) {
                val listenerClass = Class.forName("com.comphenix.protocol.events.PacketListener")
                manager!!.javaClass.getMethod("removePacketListener", listenerClass).invoke(manager, listener)
            }
        }
        listener = null
        manager = null
        recorded.clear()
        sessionMods.clear()
        pendingByAddress.clear()
    }

    /** reload 配置缓存 */
    fun reload() {
        val m = plugin.configHolder.modList
        enabled = m.enabled
        bannedModIds = m.bannedMods.keys.map { it.lowercase() }.toSet()
        detectModChanges = m.detectModChanges
        logAll = m.logAllModLists
    }

    /** 仅接收同一连接在入服前上报的临时记录。 */
    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        val address = runCatching { event.player.address }.getOrNull() ?: return
        val pending = pendingByAddress.remove(address) ?: return
        if (pending.expiresAt <= System.currentTimeMillis()) return
        if (event.player.hasPermission("antilitematica.bypass")) return
        handleParsed(event.player, pending.parsed)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val uuid = event.player.uniqueId
        recorded.remove(uuid)
        sessionMods.remove(uuid)
    }

    // ---------------- 包分发 ----------------

    private fun handleReceiving(event: Any) {
        if (!enabled) return
        val player = getPlayer?.invoke(event) as? Player ?: return
        val packet = getPacket?.invoke(event) ?: return
        val (channel, data) = payloadReader.read(packet) ?: return
        val parsed = HandshakeParser.parse(channel, data) ?: return
        val temporary = runCatching { isPlayerTemporary?.invoke(event) as? Boolean }
            .getOrNull() ?: player.javaClass.simpleName.contains("TemporaryPlayer")

        if (temporary) {
            // TemporaryPlayer does not have a UUID yet. Its address is one of the few safe fields.
            val address = runCatching { player.address }.getOrNull() ?: return
            val now = System.currentTimeMillis()
            pendingByAddress.entries.removeIf { it.value.expiresAt <= now }
            pendingByAddress[address] = PendingModList(parsed, now + 60_000L)
            return
        }

        // ProtocolLib receive callbacks are asynchronous by default. Defer Bukkit and DB work
        // to the player's owning thread, which also works on Folia.
        Scheduler.entity(player, plugin) {
            if (!player.isOnline || player.hasPermission("antilitematica.bypass")) return@entity
            handleParsed(player, parsed)
        }
    }

    private fun handleParsed(player: Player, parsed: HandshakeParser.ParsedModList) {
        if (!enabled || !plugin.detectionBus.canDetect(player)) return
        val uuid = player.uniqueId
        // 会话档案（供二次验证交叉核对 + mod 变化追踪）
        sessionMods[uuid] = parsed

        // 1. 命中黑名单 modid -> 走统一检测管线（误报/冷却由 ModDetectionService 负责）
        val hit = parsed.mods.keys.firstOrNull { it in bannedModIds }
        if (hit != null) {
            val version = parsed.mods[hit]
            plugin.detectionService.handleDetection(
                player = player,
                channel = "mod:$hit",
                source = DetectionSource.MOD_LIST,
                reason = "检测到 Mod: $hit${version?.let { " v$it" } ?: ""}（握手 Mod 列表解析）",
                evidence = parsed.summary(),
            )
        } else if (detectModChanges) {
            // 2. 变化追踪：历史有禁用 mod 但本次握手未上报 -> 疑似进服前卸载
            val history = plugin.database.getPlayerMods(uuid)
            val hidden = history.keys.firstOrNull { it in bannedModIds && it !in parsed.mods }
            if (hidden != null) {
                plugin.detectionService.handleDetection(
                    player = player,
                    channel = "mod:hide:$hidden",
                    source = DetectionSource.MOD_LIST,
                    reason = "历史安装过禁用 Mod: $hidden，本次握手未上报（疑似进服前卸载）",
                    evidence = "历史: ${history.entries.joinToString(", ") { "${it.key}:${it.value}" }} | 本次: ${parsed.summary()}",
                )
            }
        }

        // 3. 持久化 mod 档案（每次握手都更新，供变化追踪跨会话对比）
        plugin.database.upsertPlayerMods(uuid, parsed.mods)

        // 4. 未命中黑名单但开启审计：每次会话记录一条（LOG，不处罚）
        if (hit == null && logAll && recorded.add(uuid)) {
            plugin.detectionPunisher.recordLogOnly(
                player,
                "modlist:${parsed.loader.displayName}",
                DetectionType.MOD_LIST,
                evidence = parsed.summary(),
            )
        }
    }
}
