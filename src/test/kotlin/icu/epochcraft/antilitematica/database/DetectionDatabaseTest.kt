package icu.epochcraft.antilitematica.database

import icu.epochcraft.antilitematica.detection.ActionType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.sql.DriverManager
import java.util.UUID
import java.util.logging.Logger

class DetectionDatabaseTest {
    @TempDir lateinit var dir: File
    private val file get() = dir.resolve("data.db")
    private val log = Logger.getAnonymousLogger()
    private val player = UUID.randomUUID()

    @Test
    fun `only overdue rows are deleted and renewed bans survive a restart`() {
        val other = UUID.randomUUID()
        val permanent = UUID.randomUUID()
        val future = System.currentTimeMillis() + 600_000
        DetectionDatabase(file, log).use { db ->
            db.init()
            db.insertBan(BanRecord(player, "Alex", "expired", expiresAt = 1))
            db.insertBan(BanRecord(other, "Sam", "expired", expiresAt = 2))
            db.insertBan(BanRecord(permanent, "Max", "perm", expiresAt = BanRecord.PERMANENT))
            assertNull(db.getActiveBan(player))
            db.insertBan(BanRecord(player, "Alex", "renewed", expiresAt = future))
            assertEquals(1, db.purgeExpiredBans())
            assertEquals(0, db.purgeExpiredBans())
            assertEquals(2, db.getAllActiveBans().size)
        }
        DetectionDatabase(file, log).use { db ->
            db.init()
            assertEquals(future, db.getActiveBan(player)?.expiresAt)
            assertEquals(BanRecord.PERMANENT, db.getActiveBan(permanent)?.expiresAt)
            db.removeBan(player)
            assertNull(db.getActiveBan(player))
        }
    }

    @Test
    fun `old detection history survives adding evidence and re-opening`() {
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { conn ->
            conn.createStatement().use {
                it.execute("CREATE TABLE detections (id INTEGER PRIMARY KEY, uuid TEXT, name TEXT, channel TEXT, mod_desc TEXT, action TEXT, timestamp BIGINT)")
                it.execute("INSERT INTO detections VALUES (1, '$player', 'Alex', 'old', NULL, 'KICK', 123)")
            }
        }
        DetectionDatabase(file, log).use { db ->
            db.init()
            assertEquals("old", db.getDetectionsOf(player).single().channel)
            db.insertDetection(DetectionRecord(player, "Alex", "new", null, ActionType.LOG, evidence = "test"))
        }
        DetectionDatabase(file, log).use { db ->
            db.init()
            assertEquals(listOf("test", null), db.getDetectionsOf(player).map { it.evidence })
            assertEquals(1, db.getKickCount(player))
        }
    }

    @Test
    fun `database initialization fails explicitly on invalid storage`() {
        assertThrows(IllegalStateException::class.java) {
            DetectionDatabase(dir, log).use { it.init() }
        }
    }
}
