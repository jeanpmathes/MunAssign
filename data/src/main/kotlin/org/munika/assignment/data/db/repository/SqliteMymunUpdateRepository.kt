package org.munika.assignment.data.db.repository

import java.time.Instant
import java.util.UUID
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.mapper.toPreferenceCompletionRow
import org.munika.assignment.data.db.mapper.toSavedPreferenceCard
import org.munika.assignment.data.db.tables.CommitteeTable
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.MymunUpdateFilenamePartTable
import org.munika.assignment.data.db.tables.MymunUpdateFilenameSignatureTable
import org.munika.assignment.data.db.tables.PositionTable
import org.munika.assignment.data.db.tables.PreferenceCompletionTable
import org.munika.assignment.data.db.tables.PreferenceTable
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.MymunUpdateFilenameCandidate
import org.munika.assignment.domain.model.MymunUpdateFilenameSignatureId
import org.munika.assignment.domain.model.PositionId
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.Card
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.SavedCard
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.WorkbookValue
import org.munika.assignment.domain.model.PreferenceValueOrigin
import org.munika.assignment.domain.repository.MymunUpdateRepository
import org.munika.assignment.domain.repository.PreferenceCompletionSelection
import org.munika.assignment.domain.repository.PreferenceCorrectionSelection

internal class SqliteMymunUpdateRepository(
    private val database: ConferenceDatabase,
) : MymunUpdateRepository {
    override suspend fun deleteMymunUpdateFilenameSignature(
        conferenceId: ConferenceId,
        signatureId: MymunUpdateFilenameSignatureId,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val signatureId = signatureId.value
        val deleted = MymunUpdateFilenameSignatureTable.deleteWhere {
            (id eq signatureId) and (MymunUpdateFilenameSignatureTable.conferenceId eq conferenceId)
        }
        require(deleted == 1) { "Trusted MyMUN update filename signature $signatureId does not belong to conference $conferenceId." }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun savePreferenceCompletions(
        conferenceId: ConferenceId,
        selections: List<PreferenceCompletionSelection>,
    ): Conference = database.inTransaction {
        val conferenceIdValue = conferenceId.value
        require(selections.map { it.delegateId to it.rank }.distinct().size == selections.size) {
            "Preference completions must contain each delegate rank at most once."
        }
        require(selections.map { it.delegateId to it.positionId }.distinct().size == selections.size) {
            "A delegate cannot select the same position for multiple preference ranks."
        }

        val selectedDelegateIds = selections.map { it.delegateId.value }.toSet()
        val selectedPositionIds = selections.map { it.positionId.value }.toSet()
        val delegatesInConference = if (selectedDelegateIds.isEmpty()) emptySet() else DelegateTable.selectAll().where {
            (DelegateTable.conferenceId eq conferenceIdValue) and (DelegateTable.id inList selectedDelegateIds.toList())
        }.map { it[DelegateTable.id] }.toSet()
        val positionsInConference = if (selectedPositionIds.isEmpty()) emptySet() else PositionTable.selectAll().where {
            (PositionTable.conferenceId eq conferenceIdValue) and (PositionTable.id inList selectedPositionIds.toList())
        }.map { it[PositionTable.id] }.toSet()
        require(delegatesInConference == selectedDelegateIds) { "Every preference delegate must belong to the conference." }
        require(positionsInConference == selectedPositionIds) { "Every preference position must belong to the conference." }

        selections.groupBy { it.delegateId.value }.forEach { (delegateId, delegateSelections) ->
            val replacedRanks = delegateSelections.map { it.rank }.toSet()
            val existingPositions = PreferenceTable.selectAll().where { PreferenceTable.delegateId eq delegateId }
                .filterNot { it[PreferenceTable.rank] in replacedRanks }
                .map { it[PreferenceTable.positionId] }
                .toSet()
            require(delegateSelections.none { it.positionId.value in existingPositions }) {
                "A delegate cannot select the same position for multiple preference ranks."
            }
            delegateSelections.forEach { selection ->
                val existingCompletion = PreferenceCompletionTable.selectAll().where {
                    (PreferenceCompletionTable.delegateId eq delegateId) and
                        (PreferenceCompletionTable.rank eq selection.rank)
                }.singleOrNull()
                val existingPreference = PreferenceTable.selectAll().where {
                    (PreferenceTable.delegateId eq delegateId) and (PreferenceTable.rank eq selection.rank)
                }.singleOrNull()
                require(existingPreference == null || existingCompletion != null) {
                    "MyMUN preferences cannot be replaced by organizer completions."
                }
            }
        }

        selections.forEach { selection ->
            val delegateId = selection.delegateId.value
            val existingCompletion = PreferenceCompletionTable.selectAll().where {
                (PreferenceCompletionTable.delegateId eq delegateId) and
                    (PreferenceCompletionTable.rank eq selection.rank)
            }.singleOrNull()
            PreferenceTable.deleteWhere {
                (PreferenceTable.delegateId eq delegateId) and (PreferenceTable.rank eq selection.rank)
            }
            PreferenceCompletionTable.deleteWhere {
                (PreferenceCompletionTable.delegateId eq delegateId) and
                    (PreferenceCompletionTable.rank eq selection.rank)
            }
            val position = PositionTable.selectAll().where { PositionTable.id eq selection.positionId.value }.single()
            val committeeName = CommitteeTable.selectAll().where {
                CommitteeTable.id eq position[PositionTable.committeeId]
            }.single()[CommitteeTable.mymunName]
            PreferenceCompletionTable.insert {
                it[id] = UUID.randomUUID().toString()
                it[PreferenceCompletionTable.delegateId] = delegateId
                it[positionId] = selection.positionId.value
                it[rank] = selection.rank
                it[origin] = PreferenceValueOrigin.Organizer.name
                it[emptyAcknowledged] = false
                it[baselinePositionId] = existingCompletion?.get(PreferenceCompletionTable.baselinePositionId)
                it[baselineRawPreferenceText] = existingCompletion?.get(PreferenceCompletionTable.baselineRawPreferenceText)
                it[detectedRanks] = existingCompletion?.get(PreferenceCompletionTable.detectedRanks)
            }
            PreferenceTable.insert {
                it[id] = UUID.randomUUID().toString()
                it[PreferenceTable.delegateId] = delegateId
                it[positionId] = selection.positionId.value
                it[rank] = selection.rank
                it[rawPreferenceText] =
                    "$committeeName (${position[PositionTable.name]})"
            }
        }
        loadConferenceGraph(conferenceIdValue)
    }

    override suspend fun clearPreferenceCompletion(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        rank: Int,
    ): Conference = database.inTransaction {
        require(rank > 0) { "Preference rank must be positive." }
        val delegateIdValue = delegateId.value
        requireDelegateInConference(conferenceId.value, delegateIdValue)
        val completion = PreferenceCompletionTable.selectAll().where {
            (PreferenceCompletionTable.delegateId eq delegateIdValue) and
                (PreferenceCompletionTable.rank eq rank)
        }.singleOrNull()
        require(completion?.get(PreferenceCompletionTable.origin) == PreferenceValueOrigin.Organizer.name) {
            "Only organizer-completed preferences can be cleared."
        }
        PreferenceTable.deleteWhere {
            (PreferenceTable.delegateId eq delegateIdValue) and (PreferenceTable.rank eq rank)
        }
        if (completion[PreferenceCompletionTable.detectedRanks] == null) {
            PreferenceCompletionTable.deleteWhere {
                (PreferenceCompletionTable.delegateId eq delegateIdValue) and
                    (PreferenceCompletionTable.rank eq rank)
            }
        } else {
            PreferenceCompletionTable.update({ PreferenceCompletionTable.id eq completion[PreferenceCompletionTable.id] }) {
                it[positionId] = null
                it[origin] = null
                it[emptyAcknowledged] = false
            }
        }
        loadConferenceGraph(conferenceId.value)
    }

    override suspend fun savePreferenceCorrections(
        conferenceId: ConferenceId,
        selections: List<PreferenceCorrectionSelection>,
    ): Conference = database.inTransaction {
        val conferenceIdValue = conferenceId.value
        val expectedRanks = ConferenceTable.selectAll()
            .where { ConferenceTable.id eq conferenceIdValue }
            .singleOrNull()
            ?.get(ConferenceTable.lastMymunPreferenceRanks)
            ?.toPreferenceRanks()
            .orEmpty()
        require(expectedRanks.isNotEmpty()) { "Preference corrections require a completed MyMUN update." }
        require(selections.isNotEmpty()) { "At least one delegate preference correction is required." }
        require(selections.map { it.delegateId to it.rank }.distinct().size == selections.size) {
            "Preference corrections must contain each delegate rank exactly once."
        }

        val selectionsByDelegate = selections.groupBy { it.delegateId.value }
        require(selectionsByDelegate.values.all { group -> group.map { it.rank }.sorted() == expectedRanks }) {
            "Each preference correction must contain every detected rank exactly once."
        }
        val delegateIds = selectionsByDelegate.keys
        val delegatesInConference = DelegateTable.selectAll().where {
            (DelegateTable.conferenceId eq conferenceIdValue) and (DelegateTable.id inList delegateIds.toList())
        }.mapTo(mutableSetOf()) { it[DelegateTable.id] }
        require(delegatesInConference == delegateIds) { "Every preference delegate must belong to the conference." }

        val selectedPositionIds = selections.mapNotNullTo(mutableSetOf()) { it.positionId?.value }
        val positionsInConference = if (selectedPositionIds.isEmpty()) emptySet() else PositionTable.selectAll().where {
            (PositionTable.conferenceId eq conferenceIdValue) and (PositionTable.id inList selectedPositionIds.toList())
        }.mapTo(mutableSetOf()) { it[PositionTable.id] }
        require(positionsInConference == selectedPositionIds) { "Every preference position must belong to the conference." }

        selectionsByDelegate.forEach { (delegateId, delegateSelections) ->
            val existingCorrections = PreferenceCompletionTable.selectAll().where {
                PreferenceCompletionTable.delegateId eq delegateId
            }.map { it.toPreferenceCompletionRow().toSavedPreferenceCard() }
            val currentPreferences = PreferenceTable.selectAll().where {
                PreferenceTable.delegateId eq delegateId
            }.associate { row ->
                row[PreferenceTable.rank] to WorkbookValue(
                    PositionId(row[PreferenceTable.positionId]),
                    row[PreferenceTable.rawPreferenceText],
                )
            }
            val corrections = PreferenceCorrectionPolicy.save(
                detectedRanks = expectedRanks,
                currentPreferences = currentPreferences,
                corrections = existingCorrections,
                newCards = delegateSelections.map { Card(it.rank, it.positionId, it.origin, it.emptyAcknowledged) },
            )

            PreferenceTable.deleteWhere { PreferenceTable.delegateId eq delegateId }
            PreferenceCompletionTable.deleteWhere { PreferenceCompletionTable.delegateId eq delegateId }
            corrections.forEach { card ->
                insertPreferenceCorrection(delegateId, card)
                card.effective.positionId?.value?.let { positionId ->
                    insertPreference(delegateId, card.effective.rank, positionId, preferenceRawLabel(positionId))
                }
            }
        }
        loadConferenceGraph(conferenceIdValue)
    }

    override suspend fun resetPreferenceCorrections(conferenceId: ConferenceId): Conference = database.inTransaction {
        val conferenceIdValue = conferenceId.value
        require(ConferenceTable.selectAll().where { ConferenceTable.id eq conferenceIdValue }.any()) {
            "Conference $conferenceIdValue does not exist."
        }
        val delegateIds = DelegateTable.selectAll().where { DelegateTable.conferenceId eq conferenceIdValue }
            .map { it[DelegateTable.id] }
        if (delegateIds.isNotEmpty()) {
            PreferenceCompletionTable.selectAll().where {
                PreferenceCompletionTable.delegateId inList delegateIds
            }.map { it.toPreferenceCompletionRow() }.groupBy({ it.delegateId }, { it.toSavedPreferenceCard() })
                .forEach { (delegateId, corrections) ->
                    if (corrections.any { it.detectedRanks != null }) {
                        PreferenceTable.deleteWhere { PreferenceTable.delegateId eq delegateId }
                        PreferenceCorrectionPolicy.workbookBaseline(emptyMap(), corrections).toSortedMap()
                            .forEach { (rank, preference) ->
                                val positionId = preference.positionId.value
                                insertPreference(delegateId, rank, positionId, preference.rawText ?: preferenceRawLabel(positionId))
                            }
                    } else {
                        PreferenceTable.deleteWhere {
                            (PreferenceTable.delegateId eq delegateId) and
                                (PreferenceTable.rank inList corrections.map { it.effective.rank })
                        }
                    }
                }
            PreferenceCompletionTable.deleteWhere { PreferenceCompletionTable.delegateId inList delegateIds }
        }
        loadConferenceGraph(conferenceIdValue)
    }

    private fun String.toPreferenceRanks(): List<Int> =
        split(',').mapNotNull { it.toIntOrNull() }.filter { it > 0 }.distinct().sorted()
}

internal fun insertPreference(delegateId: String, rank: Int, positionId: String, rawPreferenceText: String) {
    PreferenceTable.insert {
        it[id] = UUID.randomUUID().toString()
        it[PreferenceTable.delegateId] = delegateId
        it[PreferenceTable.positionId] = positionId
        it[PreferenceTable.rank] = rank
        it[PreferenceTable.rawPreferenceText] = rawPreferenceText
    }
}

internal fun insertPreferenceCorrection(delegateId: String, saved: SavedCard) {
    val card = saved.effective
    PreferenceCompletionTable.insert {
        it[id] = UUID.randomUUID().toString()
        it[PreferenceCompletionTable.delegateId] = delegateId
        it[positionId] = card.positionId?.value
        it[rank] = card.rank
        it[origin] = card.origin?.name
        it[emptyAcknowledged] = card.emptyAcknowledged
        it[baselinePositionId] = saved.baseline?.positionId?.value
        it[baselineRawPreferenceText] = saved.baseline?.rawText
        it[detectedRanks] = saved.detectedRanks?.joinToString(",")
    }
}

internal fun preferenceRawLabel(positionId: String): String {
    val position = PositionTable.selectAll().where { PositionTable.id eq positionId }.single()
    val committeeName = CommitteeTable.selectAll().where {
        CommitteeTable.id eq position[PositionTable.committeeId]
    }.single()[CommitteeTable.mymunName]
    return "$committeeName (${position[PositionTable.name]})"
}

internal fun trustMymunUpdateFilenameSignature(
    conferenceId: String,
    candidate: MymunUpdateFilenameCandidate,
    trustedAtEpochMillis: Long,
) {
    if (candidate.parts.isEmpty()) return
    val alreadyTrusted = loadMymunUpdateFilenameSignatureRows(conferenceId).any { signature ->
        signature.parts.mapTo(mutableSetOf()) { it.normalizedValue } == candidate.normalizedParts
    }
    if (alreadyTrusted) return

    val signatureId = UUID.randomUUID().toString()
    MymunUpdateFilenameSignatureTable.insert {
        it[id] = signatureId
        it[MymunUpdateFilenameSignatureTable.conferenceId] = conferenceId
        it[MymunUpdateFilenameSignatureTable.trustedAtEpochMillis] = trustedAtEpochMillis
    }
    candidate.parts.forEachIndexed { index, part ->
        MymunUpdateFilenamePartTable.insert {
            it[MymunUpdateFilenamePartTable.signatureId] = signatureId
            it[displayOrder] = index
            it[displayValue] = part.displayValue
            it[normalizedValue] = part.normalizedValue
        }
    }
}
