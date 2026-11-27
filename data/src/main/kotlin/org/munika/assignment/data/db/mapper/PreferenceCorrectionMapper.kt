package org.munika.assignment.data.db.mapper

import org.jetbrains.exposed.v1.core.ResultRow
import org.munika.assignment.data.db.model.PreferenceCompletionRow
import org.munika.assignment.data.db.tables.PreferenceCompletionTable
import org.munika.assignment.domain.model.PositionId
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.Card
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.SavedCard
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.WorkbookValue
import org.munika.assignment.domain.model.PreferenceValueOrigin

internal fun ResultRow.toPreferenceCompletionRow(): PreferenceCompletionRow =
    PreferenceCompletionRow(
        id = this[PreferenceCompletionTable.id],
        delegateId = this[PreferenceCompletionTable.delegateId],
        positionId = this[PreferenceCompletionTable.positionId],
        rank = this[PreferenceCompletionTable.rank],
        origin = this[PreferenceCompletionTable.origin],
        emptyAcknowledged = this[PreferenceCompletionTable.emptyAcknowledged],
        baselinePositionId = this[PreferenceCompletionTable.baselinePositionId],
        baselineRawPreferenceText = this[PreferenceCompletionTable.baselineRawPreferenceText],
        detectedRanks = this[PreferenceCompletionTable.detectedRanks],
    )

internal fun PreferenceCompletionRow.toSavedPreferenceCard(): SavedCard =
    SavedCard(
        effective = Card(
            rank = rank,
            positionId = positionId?.let(::PositionId),
            origin = PreferenceValueOrigin.entries.firstOrNull { it.name == origin },
            emptyAcknowledged = emptyAcknowledged,
        ),
        baseline = baselinePositionId?.let { WorkbookValue(PositionId(it), baselineRawPreferenceText) },
        detectedRanks = detectedRanks?.let { encoded ->
            val ranks = encoded.split(',').mapNotNull(String::toIntOrNull)
            ranks.takeIf { it.joinToString(",") == encoded }.orEmpty()
        },
    )
