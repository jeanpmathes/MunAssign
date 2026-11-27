package org.munika.assignment.data.db.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

/** Runs each capability operation on the same database using a single IO transaction. */
internal class ConferenceDatabase(private val database: Database) {
    suspend fun <T> inTransaction(block: () -> T): T = withContext(Dispatchers.IO) {
        transaction(database) { block() }
    }
}
