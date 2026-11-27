package org.munika.assignment.data.db.repository

import java.time.Instant
import java.util.UUID
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.mapper.ConferenceGraphMapper
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.ConferenceSummary
import org.munika.assignment.domain.model.MymunUpdateFilenameSignature
import org.munika.assignment.domain.repository.ConferenceCatalogRepository

internal class SqliteConferenceCatalogRepository(
    private val database: ConferenceDatabase,
) : ConferenceCatalogRepository {
    override suspend fun listConferences(): List<ConferenceSummary> = database.inTransaction {
        ConferenceTable.selectAll()
            .orderBy(
                ConferenceTable.displayOrder to SortOrder.ASC,
                ConferenceTable.createdAtEpochMillis to SortOrder.ASC,
                ConferenceTable.updatedAtEpochMillis to SortOrder.ASC,
            )
            .toList()
            .map { row ->
                ConferenceSummary(
                    id = ConferenceId(row[ConferenceTable.id]),
                    name = row[ConferenceTable.name],
                    displayOrder = row[ConferenceTable.displayOrder],
                )
            }
    }

    override suspend fun listMymunUpdateFilenameSignatures(
        conferenceId: ConferenceId,
    ): List<MymunUpdateFilenameSignature> = database.inTransaction {
        ConferenceGraphMapper.toFilenameSignatures(loadMymunUpdateFilenameSignatureRows(conferenceId.value))
    }

    override suspend fun getConference(conferenceId: ConferenceId): Conference? = database.inTransaction {
        val conferenceId = conferenceId.value
        if (ConferenceTable.selectAll().where { ConferenceTable.id eq conferenceId }.empty()) {
            return@inTransaction null
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun createConference(name: String): Conference = database.inTransaction {
        val now = Instant.now().toEpochMilli()
        val id = UUID.randomUUID().toString()
        val displayOrder = nextConferenceDisplayOrder()
        ConferenceTable.insert {
            it[ConferenceTable.id] = id
            it[ConferenceTable.name] = name.trim()
            it[ConferenceTable.displayOrder] = displayOrder
            it[ConferenceTable.createdAtEpochMillis] = now
            it[ConferenceTable.updatedAtEpochMillis] = now
            it[ConferenceTable.lastMymunUpdateAtEpochMillis] = null
            it[ConferenceTable.lastMymunPreferenceRanks] = null
        }
        loadConferenceGraph(id)
    }

    override suspend fun renameConference(conferenceId: ConferenceId, newName: String): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[ConferenceTable.name] = newName.trim()
            it[ConferenceTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun deleteConference(conferenceId: ConferenceId) {
        database.inTransaction {
            val conferenceId = conferenceId.value
            ConferenceTable.deleteWhere { ConferenceTable.id eq conferenceId }
            normalizeConferenceDisplayOrder()
        }
    }

    override suspend fun reorderConferences(conferenceIdsInOrder: List<ConferenceId>) {
        database.inTransaction {
            val conferenceIdsInOrder = conferenceIdsInOrder.map { it.value }
            val knownIds = ConferenceTable.selectAll()
                .map { it[ConferenceTable.id] }
                .toSet()
            require(conferenceIdsInOrder.toSet() == knownIds && conferenceIdsInOrder.size == knownIds.size) {
                "Conference reorder must include every known conference exactly once."
            }
            conferenceIdsInOrder.forEachIndexed { index, conferenceId ->
                ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
                    it[ConferenceTable.displayOrder] = index
                    it[ConferenceTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
                }
            }
        }
    }

    private fun nextConferenceDisplayOrder(): Int =
        ConferenceTable.selectAll()
            .maxOfOrNull { it[ConferenceTable.displayOrder] + 1 }
            ?: 0

    private fun normalizeConferenceDisplayOrder() {
        ConferenceTable.selectAll()
            .orderBy(
                ConferenceTable.displayOrder to SortOrder.ASC,
                ConferenceTable.createdAtEpochMillis to SortOrder.ASC,
                ConferenceTable.updatedAtEpochMillis to SortOrder.ASC,
            )
            .map { it[ConferenceTable.id] }
            .forEachIndexed { index, conferenceId ->
                ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
                    it[ConferenceTable.displayOrder] = index
                }
            }
    }
}
