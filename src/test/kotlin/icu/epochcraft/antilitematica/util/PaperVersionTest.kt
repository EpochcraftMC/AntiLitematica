package icu.epochcraft.antilitematica.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PaperVersionTest {

    @Test
    fun `parses current major version format`() {
        assertEquals(PaperVersion.Version(26, 4, 1), PaperVersion.parse("26.4.1-R0.1-SNAPSHOT"))
    }

    @Test
    fun `parses legacy major version format`() {
        assertEquals(PaperVersion.Version(1, 21, 11), PaperVersion.parse("1.21.11-R0.1-SNAPSHOT"))
    }
}
