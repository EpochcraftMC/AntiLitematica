package icu.epochcraft.antilitematica

import icu.epochcraft.antilitematica.util.MessageUtil
import icu.epochcraft.antilitematica.util.PaperVersion
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.PluginDescriptionFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PaperResourcesTest {
    private fun resource(path: String) = requireNotNull(javaClass.getResourceAsStream("/$path"))
    private fun yaml(path: String) = YamlConfiguration().apply {
        resource(path).bufferedReader().use { load(it) }
    }

    @Test
    fun `Paper reads the descriptor and sees its plugin entrypoint`() {
        val descriptor = resource("plugin.yml").use { PluginDescriptionFile(it) }
        assertEquals("AntiLitematica", descriptor.name)
        assertEquals(System.getProperty("project.version"), descriptor.version)
        assertEquals(AntiLitematica::class.java.name, descriptor.main)
        assertTrue(descriptor.commands.containsKey("antilitematica"))
        assertTrue(descriptor.softDepend.contains("ProtocolLib"))
        assertTrue(PaperVersion.hasPaperApi)
    }

    @Test
    fun `default YAML and translations load under the target Paper API`() {
        val config = yaml("config.yml")
        assertEquals("KICK", config.getString("channels.servux:litematics.action"))
        assertEquals("TEMPBAN", config.getString("graduated-punishment.levels.3.action"))
        assertFalse(config.getBoolean("cross-server-sync.enabled"))
        for (lang in listOf("zh_cn", "zh_tw", "en_us")) {
            val translations = yaml("lang/$lang.yml")
            assertEquals(lang, translations.getString("lang"))
            for (key in listOf("ban.login", "ban.kick", "cmd.reloaded", "common.usage")) {
                assertTrue(translations.isString(key), "$lang $key")
            }
        }
    }

    @Test
    fun `legacy colors are styled and ordinary ampersands remain visible`() {
        val text = MessageUtil.component("&cKick\n§7A & B")
        assertEquals("Kick\nA & B", PlainTextComponentSerializer.plainText().serialize(text))
        assertEquals(NamedTextColor.RED, MessageUtil.component("&cKick").color())
    }
}
