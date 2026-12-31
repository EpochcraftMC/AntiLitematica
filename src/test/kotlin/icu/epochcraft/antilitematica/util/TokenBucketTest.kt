package icu.epochcraft.antilitematica.util

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TokenBucketTest {

    @Test
    fun `default burst capacity is twice the rate`() {
        val bucket = TokenBucket.perSecond(14)

        assertFalse(bucket.tryConsume(29))
        assertTrue(bucket.tryConsume(28))
    }

    @Test
    fun `small rate keeps a minimum burst capacity`() {
        val bucket = TokenBucket.perSecond(4)

        assertFalse(bucket.tryConsume(11))
        assertTrue(bucket.tryConsume(10))
    }
}
