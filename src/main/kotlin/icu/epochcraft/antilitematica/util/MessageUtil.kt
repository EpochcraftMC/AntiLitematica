package icu.epochcraft.antilitematica.util

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.player.AsyncPlayerPreLoginEvent

/**
 * 消息工具：统一前缀、颜色代码转换。
 */
object MessageUtil {

    /** 插件统一消息前缀 */
    const val PREFIX = "§8[§cAntiLitematica§8] §7"

    private val legacyCode = Regex("&(?=[0-9a-fk-orx])", RegexOption.IGNORE_CASE)

    fun colorize(text: String): String = text.replace(legacyCode, "§")

    fun component(text: String): Component =
        LegacyComponentSerializer.legacySection().deserialize(colorize(text))

    @Suppress("DEPRECATION")
    fun kick(player: Player, message: String) {
        if (PaperVersion.hasPaperApi) player.kick(component(message))
        else player.kickPlayer(colorize(message))
    }

    @Suppress("DEPRECATION")
    fun denyLogin(event: AsyncPlayerPreLoginEvent, message: String) {
        val result = AsyncPlayerPreLoginEvent.Result.KICK_BANNED
        if (PaperVersion.hasPaperApi) event.disallow(result, component(message))
        else event.disallow(result, colorize(message))
    }

    /** 带前缀发送消息 */
    fun send(sender: CommandSender, message: String) {
        sender.sendMessage(PREFIX + colorize(message))
    }

    /** 不带前缀发送消息 */
    fun sendNoPrefix(sender: CommandSender, message: String) {
        sender.sendMessage(colorize(message))
    }
}
