package org.munika.assignment.domain.model

/** Interprets the imported baseline and the organizer's effective ranking across MyMUN updates. */
object PreferenceCorrectionPolicy {
    /** A workbook position and the original text to restore when available. */
    data class WorkbookValue(val positionId: PositionId, val rawText: String? = null)

    /** One effective rank, which may be unresolved, explicitly empty, or carry a position. */
    data class Card(
        val rank: Int,
        val positionId: PositionId?,
        val origin: PreferenceValueOrigin?,
        val emptyAcknowledged: Boolean = false,
    )

    /**
     * A card with its original workbook value. [detectedRanks] is absent on legacy completions
     * that recorded only the organizer-filled ranks.
     */
    data class SavedCard(val effective: Card, val baseline: WorkbookValue?, val detectedRanks: List<Int>?) {
        val hasOrganizerChange: Boolean
            get() = effective.emptyAcknowledged ||
                effective.origin == PreferenceValueOrigin.Organizer ||
                effective.positionId != baseline?.positionId

        /** Identifies the source of the materialized preference at this rank. */
        fun sourceOf(positionId: PositionId): PreferenceSource =
            when {
                effective.origin == PreferenceValueOrigin.Organizer -> PreferenceSource.OrganizerCompletion
                baseline?.positionId != positionId -> PreferenceSource.OrganizerCorrection
                else -> PreferenceSource.Mymun
            }
    }

    /** Preference values and unresolved ranks to publish after applying an incoming workbook. */
    data class Update(
        val preferences: Map<Int, WorkbookValue>,
        val unresolvedRanks: List<Int>,
        val corrections: CorrectionChange,
    )

    /** Describes the persistence change, if any, to the saved correction cards. */
    sealed interface CorrectionChange {
        data object Keep : CorrectionChange
        data object Retire : CorrectionChange
        data class UpgradeLegacy(val cards: List<SavedCard>) : CorrectionChange
    }

    /** Returns workbook values hidden by corrections, including old organizer-only completions. */
    fun workbookBaseline(
        currentPreferences: Map<Int, WorkbookValue>,
        corrections: List<SavedCard>,
    ): Map<Int, WorkbookValue> =
        if (corrections.any { it.detectedRanks != null }) {
            corrections.mapNotNull { saved ->
                saved.baseline?.let { saved.effective.rank to it }
            }.toMap()
        } else {
            val completedRanks = corrections.mapTo(mutableSetOf()) { it.effective.rank }
            currentPreferences.filterKeys { it !in completedRanks }
        }

    /** Validates that every imported card is preserved and associates the new ranking with its baseline. */
    fun save(
        detectedRanks: List<Int>,
        currentPreferences: Map<Int, WorkbookValue>,
        corrections: List<SavedCard>,
        newCards: List<Card>,
    ): List<SavedCard> {
        require(newCards.map { it.rank }.sorted() == detectedRanks) {
            "Each preference correction must contain every detected rank exactly once."
        }
        require(newCards.all { it.hasConsistentValue() }) {
            "A ranked position must have an origin, and only an empty preference can be acknowledged as empty."
        }
        val effectivePositionIds = newCards.mapNotNull { it.positionId }
        require(effectivePositionIds.toSet().size == effectivePositionIds.size) {
            "A delegate cannot select the same position for multiple preference ranks."
        }
        val baseline = workbookBaseline(currentPreferences, corrections).filterKeys { it in detectedRanks }
        val importedPositions = baseline.values.mapTo(mutableSetOf()) { it.positionId }
        require(newCards.importedPositions() == importedPositions) {
            "Imported preference cards can be reordered but not replaced or removed."
        }
        return newCards.sortedBy { it.rank }.map { card -> SavedCard(card, baseline[card.rank], detectedRanks) }
    }

    /** Retains compatible corrections, upgrades legacy completions, or restores the new workbook ranking. */
    fun reconcile(
        detectedRanks: List<Int>,
        incoming: Map<Int, WorkbookValue>,
        saved: List<SavedCard>,
        retainedPositions: Set<PositionId>,
    ): Update {
        val legacy = saved.isNotEmpty() && saved.all { it.detectedRanks == null }
        val candidates = if (legacy) upgradeLegacy(detectedRanks, incoming, saved, retainedPositions) else saved
        if (!matchesWorkbook(candidates, detectedRanks, incoming, retainedPositions)) {
            return Update(
                preferences = incoming,
                unresolvedRanks = detectedRanks.filterNot { it in incoming },
                corrections = if (saved.isEmpty()) CorrectionChange.Keep else CorrectionChange.Retire,
            )
        }
        return Update(
            preferences = candidates.mapNotNull { savedCard ->
                val card = savedCard.effective
                card.positionId?.let { card.rank to WorkbookValue(it) }
            }.toMap(),
            unresolvedRanks = candidates.map { it.effective }
                .filter { it.positionId == null && !it.emptyAcknowledged }.map { it.rank }.sorted(),
            corrections = if (legacy) CorrectionChange.UpgradeLegacy(candidates) else CorrectionChange.Keep,
        )
    }

    private fun upgradeLegacy(
        detectedRanks: List<Int>,
        incoming: Map<Int, WorkbookValue>,
        saved: List<SavedCard>,
        retainedPositions: Set<PositionId>,
    ): List<SavedCard> {
        val importedPositions = incoming.values.mapTo(mutableSetOf()) { it.positionId }
        if (saved.any { savedCard ->
                val card = savedCard.effective
                val positionId = card.positionId
                card.rank in incoming || positionId == null || positionId !in retainedPositions ||
                    positionId in importedPositions
            }) {
            return emptyList()
        }

        val legacyByRank = saved.associateBy { it.effective.rank }
        return detectedRanks.map { rank ->
            val baseline = incoming[rank]
            val legacy = legacyByRank[rank]?.effective
            val card = when {
                baseline != null -> Card(rank, baseline.positionId, PreferenceValueOrigin.Mymun)
                legacy != null -> Card(rank, legacy.positionId, PreferenceValueOrigin.Organizer)
                else -> Card(rank, null, null)
            }
            SavedCard(card, baseline, detectedRanks)
        }
    }

    private fun matchesWorkbook(
        saved: List<SavedCard>,
        detectedRanks: List<Int>,
        incoming: Map<Int, WorkbookValue>,
        retainedPositions: Set<PositionId>,
    ): Boolean {
        if (saved.isEmpty() || saved.map { it.effective.rank }.sorted() != detectedRanks) return false
        if (saved.any { savedCard ->
                val card = savedCard.effective
                savedCard.detectedRanks != detectedRanks ||
                    savedCard.baseline?.positionId != incoming[card.rank]?.positionId ||
                    (card.positionId != null && card.positionId !in retainedPositions) ||
                    !card.hasConsistentValue()
            }) {
            return false
        }

        val effective = saved.map { it.effective }
        val effectivePositions = effective.mapNotNull { it.positionId }
        val importedPositions = incoming.values.mapTo(mutableSetOf()) { it.positionId }
        return effectivePositions.toSet().size == effectivePositions.size && effective.importedPositions() == importedPositions
    }

    private fun List<Card>.importedPositions(): Set<PositionId> =
        filter { it.origin == PreferenceValueOrigin.Mymun }.mapNotNullTo(mutableSetOf()) { it.positionId }

    private fun Card.hasConsistentValue(): Boolean =
        (positionId == null) == (origin == null) && (positionId == null || !emptyAcknowledged)
}
