package icu.epochcraft.antilitematica.sync

import icu.epochcraft.antilitematica.database.BanRecord
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

/** 跨服封禁消息。旧版 `tempban` 消息没有到期时间，因此不会被新版本错误地永久执行。 */
internal data class CrossServerPunishMessage(
    val uuid: UUID,
    val action: String,
    val reason: String,
    val sentAt: Long,
    val name: String,
    val expiresAt: Long?,
) {
    /** 解析为 BanManager 接受的时长，null 表示消息未知、过期或格式不完整。 */
    fun durationMillisAt(nowMillis: Long): Long? = when (action) {
        "ban" -> BanRecord.PERMANENT
        "tempban-v2" -> expiresAt?.takeIf { it > nowMillis }?.minus(nowMillis)
        else -> null
    }
}

/** 跨服处罚消息编解码。新临时封禁采用 tempban-v2，旧接收端会安全忽略该动作。 */
internal object CrossServerPunishCodec {

    fun encode(
        uuid: UUID,
        name: String,
        reason: String,
        expiresAt: Long,
        sentAt: Long = System.currentTimeMillis(),
    ): ByteArray {
        val action = if (expiresAt == BanRecord.PERMANENT) "ban" else "tempban-v2"
        return ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { output ->
                output.writeUTF(uuid.toString())
                output.writeUTF(action)
                output.writeUTF(reason)
                output.writeLong(sentAt)
                output.writeUTF(name)
                if (action == "tempban-v2") output.writeLong(expiresAt)
            }
            bytes.toByteArray()
        }
    }

    fun decode(message: ByteArray): CrossServerPunishMessage =
        DataInputStream(ByteArrayInputStream(message)).use { input ->
            val uuid = UUID.fromString(input.readUTF())
            val action = input.readUTF()
            val reason = input.readUTF()
            val sentAt = input.readLong()
            val name = input.readUTF()
            val expiresAt = when (input.available()) {
                0 -> null
                Long.SIZE_BYTES -> input.readLong()
                else -> throw IllegalArgumentException("跨服封禁消息长度无效")
            }
            CrossServerPunishMessage(uuid, action, reason, sentAt, name, expiresAt)
        }
}
