package icu.epochcraft.antilitematica.util

/**
 * 令牌桶限速器：控制单位时间内的操作次数（防 Printer 放置限速用）。
 *
 * @author 阿清
 */
class TokenBucket(private val capacity: Int, private val refillPerSecond: Int) {

    private val maxTokens = capacity.coerceAtLeast(1).toDouble()
    private val safeRefillPerSecond = refillPerSecond.coerceAtLeast(0)
    private var tokens: Double = maxTokens
    private var lastRefillNanos: Long = System.nanoTime()

    /** 尝试消耗 [count] 个令牌，不足返回 false */
    @Synchronized
    fun tryConsume(count: Int): Boolean {
        if (count < 0) return false
        if (count == 0) return true
        refill()
        if (tokens >= count) {
            tokens -= count
            return true
        }
        return false
    }

    private fun refill() {
        val now = System.nanoTime()
        val elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0
        if (elapsedSeconds > 0.0) {
            tokens = minOf(maxTokens, tokens + elapsedSeconds * safeRefillPerSecond)
            lastRefillNanos = now
        }
    }

    companion object {
        /** 按每秒速率创建（容量 = 突发余量） */
        fun perSecond(rate: Int, capacity: Int = burstCapacity(rate)): TokenBucket =
            TokenBucket(capacity.coerceAtLeast(1), rate.coerceAtLeast(1))

        private fun burstCapacity(rate: Int): Int =
            (rate.toLong() * 2L).coerceAtLeast(10L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
