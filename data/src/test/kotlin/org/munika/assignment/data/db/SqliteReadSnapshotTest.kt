package org.munika.assignment.data.db

import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SqliteReadSnapshotTest {
    @Test
    fun `snapshot reads stay on one version across another connection's commit`() {
        val path = Files.createTempDirectory("munassign-read-snapshot").resolve("source.db")
        DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}").use { writer ->
            writer.createStatement().use { statement ->
                statement.executeQuery("PRAGMA journal_mode = WAL").use { result ->
                    assertTrue(result.next())
                    assertEquals("wal", result.getString(1))
                }
                statement.executeUpdate("CREATE TABLE snapshot_example (value TEXT NOT NULL)")
                statement.executeUpdate("INSERT INTO snapshot_example (value) VALUES ('before')")
            }

            readSqliteSnapshot(path) { reader ->
                assertEquals("before", reader.sampleValue())
                writer.createStatement().use {
                    it.executeUpdate("UPDATE snapshot_example SET value = 'after'")
                }
                assertEquals("before", reader.sampleValue())
            }

            assertEquals("after", readSqliteSnapshot(path) { it.sampleValue() })
        }
    }

    private fun Connection.sampleValue(): String =
        createStatement().use { statement ->
            statement.executeQuery("SELECT value FROM snapshot_example").use { result ->
                check(result.next())
                result.getString(1)
            }
        }
}
