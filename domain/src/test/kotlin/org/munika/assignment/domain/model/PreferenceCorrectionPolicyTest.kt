package org.munika.assignment.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.Card
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.CorrectionChange
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.SavedCard
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.WorkbookValue

class PreferenceCorrectionPolicyTest {
    @Test
    fun `legacy completions upgrade then retire when MyMUN fills the rank`() {
        val ranks = listOf(1, 2, 3)
        val workbook = mapOf(1 to france)
        val legacy = SavedCard(Card(2, germany.positionId, PreferenceValueOrigin.Organizer), null, null)

        val first = PreferenceCorrectionPolicy.reconcile(ranks, workbook, listOf(legacy), allPositions)
        val saved = assertIs<CorrectionChange.UpgradeLegacy>(first.corrections).cards
        assertEquals(listOf(3), first.unresolvedRanks)
        assertEquals(mapOf(1 to france.positionId, 2 to germany.positionId), first.preferences.mapValues { it.value.positionId })
        assertEquals(workbook, PreferenceCorrectionPolicy.workbookBaseline(first.preferences, saved))
        assertEquals(
            PreferenceSource.OrganizerCompletion,
            saved.single { it.effective.rank == 2 }.sourceOf(germany.positionId),
        )
        assertEquals(CorrectionChange.Keep, PreferenceCorrectionPolicy.reconcile(ranks, workbook, saved, allPositions).corrections)

        val changedWorkbook = workbook + (2 to italy)
        val next = PreferenceCorrectionPolicy.reconcile(ranks, changedWorkbook, saved, allPositions)
        assertEquals(CorrectionChange.Retire, next.corrections)
        assertEquals(changedWorkbook, next.preferences)
        assertEquals(listOf(3), next.unresolvedRanks)
    }

    @Test
    fun `reordered workbook cards and acknowledged blanks keep the original baseline`() {
        val ranks = listOf(1, 2, 3)
        val workbook = mapOf(1 to france, 3 to italy)
        val saved = PreferenceCorrectionPolicy.save(
            ranks,
            workbook,
            emptyList(),
            listOf(
                Card(1, italy.positionId, PreferenceValueOrigin.Mymun),
                Card(2, france.positionId, PreferenceValueOrigin.Mymun),
                Card(3, null, null, emptyAcknowledged = true),
            ),
        )

        val update = PreferenceCorrectionPolicy.reconcile(ranks, workbook, saved, allPositions)
        assertEquals(CorrectionChange.Keep, update.corrections)
        assertTrue(update.unresolvedRanks.isEmpty())
        assertEquals(workbook, PreferenceCorrectionPolicy.workbookBaseline(update.preferences, saved))
        assertEquals(PreferenceSource.OrganizerCorrection, saved.first().sourceOf(italy.positionId))
        val changedRanks = PreferenceCorrectionPolicy.reconcile(listOf(1, 3), workbook, saved, allPositions)
        assertEquals(CorrectionChange.Retire, changedRanks.corrections)
        assertEquals(workbook, changedRanks.preferences)
    }

    private val france = WorkbookValue(PositionId("france"), "Council  (France)")
    private val germany = WorkbookValue(PositionId("germany"), "Council (Germany)")
    private val italy = WorkbookValue(PositionId("italy"), "Council (Italy)")
    private val allPositions = setOf(france.positionId, germany.positionId, italy.positionId)
}
