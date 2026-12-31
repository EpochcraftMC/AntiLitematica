package icu.epochcraft.antilitematica.sync

import icu.epochcraft.antilitematica.AntiLitematica
import icu.epochcraft.antilitematica.punish.ViolationRecord
import icu.epochcraft.antilitematica.util.Scheduler
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.messaging.PluginMessageListener
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

/**
 * 跨服同步：通过 BungeeCord / Velocity 插件消息在服务器网络内同步违规记录与封禁。
 *
 * 频道：
 *   - `al:violation`  违规记录广播（渐进惩罚计数跨服共享，防换服清零重来）
 *   - `al:punish`     封禁动作广播（全网封禁，防换服绕封）
 *
 * 需在代理环境（BungeeCord / Velocity）使用，config.yml 开启 `cross-server-sync.enabled` 生效。
 * 只在可信代理后启用。接收的封禁不会再次广播。
 *
 * @author 阿清
 */
class CrossServerSync(private val plugin: AntiLitematica) : PluginMessageListener {

    @Volatile private var enabled = false

    val isEnabled: Boolean get() = enabled

    /** 启用跨服同步（配置开启时注册频道） */
    fun enable() {
        if (!plugin.configHolder.crossServerSyncEnabled) return
        try {
            Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, ProxyMessage.CHANNEL)
            Bukkit.getMessenger().registerIncomingPluginChannel(plugin, ProxyMessage.CHANNEL, this)
            enabled = true
            plugin.logger.info("跨服同步已启用（BungeeCord Forward）")
        } catch (e: Exception) {
            Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, ProxyMessage.CHANNEL)
            plugin.logger.warning("跨服同步启用失败: ${e.message}")
        }
    }

    fun disable() {
        if (!enabled) return
        try {
            Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, ProxyMessage.CHANNEL)
            Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, ProxyMessage.CHANNEL, this)
        } catch (_: Exception) {
        }
        enabled = false
    }

    // ---------------- 发送 ----------------

    /** 广播违规记录（渐进惩罚计数跨服共享） */
    fun broadcastViolation(player: Player, world: String, count: Int, total: Int) {
        if (!enabled) return
        try {
            val data = writeMessage {
                writeUTF(player.uniqueId.toString())
                writeUTF(world)
                writeInt(count)
                writeInt(total)
                writeLong(System.currentTimeMillis())
                writeUTF(player.name)
            }
            forward(ProxyMessage.VIOLATION, data)
        } catch (e: Exception) {
            plugin.logger.warning("跨服同步：违规广播失败: ${e.message}")
        }
    }

    /** 本地封禁后广播（接收端不再转发，防循环） */
    fun onLocalBan(uuid: UUID, name: String, reason: String, expiresAt: Long) {
        if (!enabled) return
        try {
            val data = CrossServerPunishCodec.encode(uuid, name, reason, expiresAt)
            forward(ProxyMessage.PUNISH, data)
        } catch (e: Exception) {
            plugin.logger.warning("跨服同步：封禁广播失败: ${e.message}")
        }
    }

    /** 通过 BungeeCord Forward 子通道转发到所有子服 */
    private fun forward(subChannel: String, data: ByteArray) {
        val player = Bukkit.getOnlinePlayers().firstOrNull() ?: return
        val payload = ProxyMessage(subChannel, data).forward()
        if (Scheduler.isFolia && !Bukkit.isOwnedByCurrentRegion(player)) {
            Scheduler.entity(player, plugin) {
                if (enabled && player.isOnline) player.sendPluginMessage(plugin, ProxyMessage.CHANNEL, payload)
            }
        } else {
            player.sendPluginMessage(plugin, ProxyMessage.CHANNEL, payload)
        }
    }

    /** 便捷：写入 DataOutputStream 并返回字节数组 */
    private inline fun writeMessage(block: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().use { bout ->
            DataOutputStream(bout).use { out -> out.block() }
            bout.toByteArray()
        }

    // ---------------- 接收 ----------------

    override fun onPluginMessageReceived(channel: String, player: Player, message: ByteArray) {
        if (!enabled) return
        try {
            val forwarded = ProxyMessage.receive(channel, message) ?: return
            when (forwarded.subChannel) {
                ProxyMessage.VIOLATION -> DataInputStream(ByteArrayInputStream(forwarded.data)).use(::handleViolation)
                ProxyMessage.PUNISH -> handlePunish(forwarded.data)
            }
        } catch (e: Exception) {
            plugin.logger.warning("跨服同步：消息处理失败: ${e.message}")
        }
    }

    /** 导入违规记录：本地渐进惩罚计数跨服共享 */
    private fun handleViolation(input: DataInputStream) {
        val uuid = UUID.fromString(input.readUTF())
        val world = input.readUTF().ifBlank { null }
        val count = input.readInt()
        val total = input.readInt()
        val timestamp = input.readLong()
        val name = input.readUTF()

        if (input.available() != 0 || count <= 0 || total < count || timestamp <= 0L) return
        plugin.violationTracker.receive(
            ViolationRecord(
                uuid = uuid,
                playerName = name,
                count = count,
                firstViolation = timestamp,
                lastViolation = timestamp,
                totalViolations = total,
                world = world,
            ),
        )
    }

    /** 全网封禁：本地执行封禁（不递归广播） */
    private fun handlePunish(message: ByteArray) {
        val punish = CrossServerPunishCodec.decode(message)
        val durationMillis = punish.durationMillisAt(System.currentTimeMillis())
        if (durationMillis == null) {
            if (punish.action == "tempban") {
                plugin.logger.warning("收到旧版跨服临时封禁消息，因缺少到期时间已忽略。请同时升级代理网络内所有服务器。")
            }
            return
        }

        plugin.banManager.banFromNetwork(
            punish.uuid,
            punish.name,
            "[Cross-Server] ${punish.reason}",
            durationMillis,
        )
    }
}
