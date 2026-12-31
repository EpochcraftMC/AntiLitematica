package icu.epochcraft.antilitematica.detection

import icu.epochcraft.antilitematica.AntiLitematica
import icu.epochcraft.antilitematica.event.DetectionType
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 通道检测服务（检测源之一）。
 *
 * 职责：命中判断 + 误报/冷却检查 + 发射到统一检测总线。
 * 实际的惩罚执行（渐进惩罚 / 基础动作）由总线处理链负责：
 *   检测总线 → [GraduatedPunisher]（渐进，可选）→ [DetectionPunisher]（基础动作兜底）
 *
 * 相对旧版的关键修复：只用冷却防 spam，不用"已处理标记"——冷却过期后再次检测
 * 会再次计数，渐进惩罚才能正常升级（旧版 markPunished 吞检测的 bug 已消除）。
 *
 * @author 阿清
 */
class ModDetectionService(
    private val plugin: AntiLitematica,
) {

    private val cooldowns = DetectionCooldowns()

    fun clearCooldowns() = cooldowns.clear()

    fun clearPlayer(uuid: UUID) = cooldowns.remove(uuid)

    /** 从一组通道中找出第一个命中的禁用通道 */
    fun findBannedChannel(channels: Collection<String>): String? =
        channels.firstOrNull { it.lowercase() in plugin.configHolder.channels.keys }

    /** 检测命中统一入口：误报/冷却检查后发射到检测总线 */
    fun handleDetection(
        player: Player,
        channel: String,
        source: DetectionSource,
        reason: String? = null,
        evidence: String? = null,
    ) {
        if (!plugin.detectionBus.canDetect(player)) return
        val cfg = plugin.configHolder
        val uuid = player.uniqueId

        // 1. 误报检查：该玩家 + 该通道已被管理员标记为误报则仅记录
        if (plugin.database.isFalsePositive(uuid, channel)) {
            plugin.detectionPunisher.recordLogOnly(player, channel, typeOf(source), evidence = evidence)
            return
        }

        val logOnly = plugin.detectionPunisher.actionFor(channel) == ActionType.LOG
        cooldowns.emit(uuid, logOnly, cfg.detectionCooldownMillis) {
            plugin.detectionBus.emit(player, channel, reason ?: banReason(channel), typeOf(source), evidence)
        }
    }

    private fun typeOf(source: DetectionSource): DetectionType = when (source) {
        DetectionSource.BRAND -> DetectionType.BRAND
        DetectionSource.MOD_LIST -> DetectionType.MOD_LIST
        DetectionSource.CHANNEL -> DetectionType.CHANNEL
    }

    private fun banReason(channel: String): String =
        plugin.configHolder.lang("detection.ban-reason").replace("{channel}", channel)
}

/** 分开记录审计与处罚的冷却，事件取消时撤销本次占用。 */
internal class DetectionCooldowns(private val clock: () -> Long = { System.nanoTime() / 1_000_000L }) {
    private data class Key(val uuid: UUID, val logOnly: Boolean)
    private val last = ConcurrentHashMap<Key, Long>()

    fun emit(uuid: UUID, logOnly: Boolean, delay: Long, send: () -> Boolean): Boolean {
        if (delay <= 0) return send()
        val key = Key(uuid, logOnly)
        val now = clock()
        var accepted = false
        last.compute(key) { _, previous ->
            accepted = previous == null || now - previous >= delay
            if (accepted) now else previous
        }
        if (!accepted) return false
        var handled = false
        try {
            handled = send()
            return handled
        } finally {
            if (!handled) last.remove(key, now)
        }
    }

    fun clear() = last.clear()

    fun remove(uuid: UUID) {
        last.remove(Key(uuid, true))
        last.remove(Key(uuid, false))
    }
}
