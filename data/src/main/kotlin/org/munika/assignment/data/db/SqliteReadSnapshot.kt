package org.munika.assignment.data.db

import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import org.sqlite.SQLiteConfig

/** Reads one committed SQLite snapshot without taking a write reservation on the source. */
internal fun <T> readSqliteSnapshot(path: Path, read: (Connection) -> T): T {
    return openReadOnlySqlite(path).use { connection ->
        connection.autoCommit = false
        val result = read(connection)
        connection.commit()
        result
    }
}

/** Copies a committed SQLite snapshot, including data still in its WAL, into a private database. */
internal fun copySqliteSnapshot(source: Path, destination: Path) {
    openReadOnlySqlite(source).use { connection ->
        connection.prepareStatement("VACUUM INTO ?").use { statement ->
            statement.setString(1, destination.toAbsolutePath().toString())
            statement.execute()
        }
    }
}

private fun openReadOnlySqlite(path: Path): Connection {
    val config = SQLiteConfig().apply {
        setReadOnly(true)
        setBusyTimeout(5000)
        setTransactionMode(SQLiteConfig.TransactionMode.DEFERRED)
    }
    return DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}", config.toProperties())
}
