package icu.epochcraft.antilitematica.util

/**
 * 时长解析工具：支持 30s / 5m / 2h / 7d / permanent / 纯数字（毫秒）。
 *
 * @author 阿清
 */
object DurationParser {

    private val pattern = Regex("""(\d+)\s*(s|m|h|d|w)?$""", RegexOption.IGNORE_CASE)

    /**
     * 解析时长为毫秒。
     * @param raw 原始字符串
     * @param default 解析失败时的默认值（毫秒）
     */
    fun parseMillis(raw: String?, default: Long = 86_400_000L): Long {
        if (raw == null) return default
        val trimmed = raw.trim()
        if (trimmed.equals("permanent", ignoreCase = true) || trimmed == "-1") return -1L
        val match = pattern.matchEntire(trimmed) ?: return default
        val value = match.groupValues[1].toLongOrNull() ?: return default
        val unit = match.groupValues[2].lowercase()
        return when (unit) {
            "s" -> multiplySafely(value, 1_000L)
            "m" -> multiplySafely(value, 60_000L)
            "h" -> multiplySafely(value, 3_600_000L)
            "d" -> multiplySafely(value, 86_400_000L)
            "w" -> multiplySafely(value, 604_800_000L)
            else -> value // 纯数字按毫秒
        }
    }

    /** 手动封禁必须显式提供有效时长，不把输入错误当成永久封禁。 */
    fun parseBanDuration(raw: String?, nowMillis: Long = System.currentTimeMillis()): Long? =
        parseMillis(raw, 0L).takeIf { it == -1L || it in 1L..(Long.MAX_VALUE - nowMillis) }

    /** 计算封禁到期时间，超大时长饱和到 Long.MAX_VALUE，避免溢出成已过期时间。 */
    fun expiresAt(nowMillis: Long, durationMillis: Long): Long = when {
        durationMillis == -1L -> -1L
        durationMillis <= 0L -> nowMillis
        nowMillis > Long.MAX_VALUE - durationMillis -> Long.MAX_VALUE
        else -> nowMillis + durationMillis
    }

    private fun multiplySafely(value: Long, multiplier: Long): Long =
        if (value > Long.MAX_VALUE / multiplier) Long.MAX_VALUE else value * multiplier

    /** 保证写回配置后仍能解析出原时长。 */
    fun format(millis: Long): String = when {
        millis == -1L -> "permanent"
        millis == 0L -> "0s"
        millis % 604_800_000L == 0L -> "${millis / 604_800_000L}w"
        millis % 86_400_000L == 0L -> "${millis / 86_400_000L}d"
        millis % 3_600_000L == 0L -> "${millis / 3_600_000L}h"
        millis % 60_000L == 0L -> "${millis / 60_000L}m"
        millis % 1_000L == 0L -> "${millis / 1_000L}s"
        else -> millis.toString()
    }
}
