package org.munika.assignment.data.db.repository

import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.mapper.toPreferenceCompletionRow
import org.munika.assignment.data.db.mapper.toSavedPreferenceCard
import org.munika.assignment.data.db.tables.CommitteeTable
import org.munika.assignment.data.db.tables.DelegateQuestionAnswerTable
import org.munika.assignment.data.db.tables.DelegateQuestionTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.DelegationTable
import org.munika.assignment.data.db.tables.PositionTable
import org.munika.assignment.data.db.tables.PreferenceCompletionTable
import org.munika.assignment.data.db.tables.PreferenceTable
import org.munika.assignment.data.db.tables.SlotTable
import org.munika.assignment.data.excel.MymunCountryPositionRow
import org.munika.assignment.data.excel.MymunDelegateRow
import org.munika.assignment.data.excel.MymunDelegationRow
import org.munika.assignment.data.excel.MymunQuestionAnswerCell
import org.munika.assignment.data.excel.MymunQuestionColumn
import org.munika.assignment.data.excel.MymunWorkbookSnapshot
import org.munika.assignment.data.excel.normalizeMymunLookup
import org.munika.assignment.domain.model.CommitteeMode
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.PaymentStatus
import org.munika.assignment.domain.model.PaymentTier
import org.munika.assignment.domain.model.PositionId
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.CorrectionChange
import org.munika.assignment.domain.model.PreferenceCorrectionPolicy.WorkbookValue
import org.munika.assignment.domain.model.StandardQuestionHandlingTypes
import org.munika.assignment.domain.model.StandardQuestionRoles
import org.munika.assignment.domain.repository.MissingPreference

/** Retained rows and resolved IDs used to reconcile assignments after applying a workbook. */
internal data class AppliedMymunSnapshot(
    val retainedCommitteeIds: Set<String>,
    val retainedPositionIds: Set<String>,
    val retainedDelegationIds: Set<String>,
    val retainedDelegateIds: Set<String>,
    val retainedQuestionIds: Set<String>,
    val delegateIdsByIdentity: Map<DelegateMatchingIdentity, String>,
    val positionIds: Map<Pair<String, String>, String>,
    val unresolvedMissingPreferences: List<MissingPreference>,
)

internal fun writeMymunSnapshot(
    conferenceId: String,
    snapshot: MymunWorkbookSnapshot,
    validation: MymunUpdateValidation,
    delta: MymunUpdateChanges,
): AppliedMymunSnapshot {
    val delegationIds = writeDelegations(conferenceId, snapshot.delegations, validation.existingDelegations, delta)
    val positions = writePositions(conferenceId, snapshot.countryPositions, validation, delta)
    val delegates = writeDelegates(conferenceId, snapshot.delegates, validation, delegationIds, delta)
    clearWorkbookPreferencesAndAnswers(delegates.retainedIds)
    val missingPreferences = writePreferences(snapshot, delegates, positions, delta)
    val questionIds = writeQuestions(conferenceId, snapshot.questionColumns, validation.existingQuestions, delta)
    writeAnswers(snapshot.questionAnswers, delegates.byRow, questionIds, delta)

    return AppliedMymunSnapshot(
        retainedCommitteeIds = positions.committeeIds,
        retainedPositionIds = positions.retainedIds,
        retainedDelegationIds = delegationIds.values.toSet(),
        retainedDelegateIds = delegates.retainedIds,
        retainedQuestionIds = questionIds.values.toSet(),
        delegateIdsByIdentity = delegates.byIdentity,
        positionIds = positions.byName,
        unresolvedMissingPreferences = missingPreferences,
    )
}

private fun writeDelegations(
    conferenceId: String,
    delegations: List<MymunDelegationRow>,
    existingDelegations: Map<String, ResultRow>,
    delta: MymunUpdateChanges,
): Map<String, String> {
    val delegationIdsByName = mutableMapOf<String, String>()
    delegations.forEach { delegation ->
        val normalizedDelegationName = normalizeMymunLookup(delegation.name)
        val existingDelegation = existingDelegations[normalizedDelegationName]
        val delegationId = existingDelegation?.get(DelegationTable.id) ?: UUID.randomUUID().toString()
        delegationIdsByName[normalizedDelegationName] = delegationId
        if (existingDelegation != null) {
            if (delegationChanged(existingDelegation, delegation)) {
                DelegationTable.update({ DelegationTable.id eq delegationId }) {
                    it[DelegationTable.name] = delegation.name
                    it[DelegationTable.normalizedName] = normalizedDelegationName
                    it[DelegationTable.country] = delegation.country
                    it[DelegationTable.expectedDelegateCount] = delegation.expectedDelegates
                    it[DelegationTable.currentDelegateCountFromMymun] = delegation.currentDelegates
                }
                delta.delegationsUpdated++
            }
        } else {
            DelegationTable.insert {
                it[DelegationTable.id] = delegationId
                it[DelegationTable.conferenceId] = conferenceId
                it[DelegationTable.name] = delegation.name
                it[DelegationTable.normalizedName] = normalizedDelegationName
                it[DelegationTable.country] = delegation.country
                it[DelegationTable.expectedDelegateCount] = delegation.expectedDelegates
                it[DelegationTable.currentDelegateCountFromMymun] = delegation.currentDelegates
                it[DelegationTable.isHighSchoolDelegation] = false
                it[DelegationTable.needsReview] = true
                it[DelegationTable.headDelegateId] = null
            }
            delta.delegationsCreated++
        }
    }
    return delegationIdsByName
}

private data class WrittenPositions(
    val committeeIds: Set<String>,
    val retainedIds: Set<String>,
    val byName: Map<Pair<String, String>, String>,
)

private fun writePositions(
    conferenceId: String,
    countries: List<MymunCountryPositionRow>,
    validation: MymunUpdateValidation,
    delta: MymunUpdateChanges,
): WrittenPositions {
    val retainedCommitteeIds = mutableSetOf<String>()
    val retainedPositionIds = mutableSetOf<String>()
    val positionIds = mutableMapOf<Pair<String, String>, String>()
    countries.groupBy { normalizeMymunLookup(it.committeeName) }.forEach { (committeeNormalized, rows) ->
        val first = rows.first()
        val existingCommittee = validation.existingCommittees[committeeNormalized]
        val committeeId = existingCommittee?.get(CommitteeTable.id) ?: UUID.randomUUID().toString()
        val requiredSlots = validation.requiredSlotsByCommittee[committeeNormalized] ?: 1
        val slotsPerPosition = existingCommittee?.get(CommitteeTable.slotsPerPosition) ?: requiredSlots
        retainedCommitteeIds += committeeId
        if (existingCommittee == null) {
            val initialMode = initialCommitteeMode(first.committeeName)
            CommitteeTable.insert {
                it[CommitteeTable.id] = committeeId
                it[CommitteeTable.conferenceId] = conferenceId
                it[mymunName] = first.committeeName
                it[normalizedMymunName] = committeeNormalized
                it[alias] = null
                it[CommitteeTable.slotsPerPosition] = slotsPerPosition
                it[CommitteeTable.isHighSchoolCommittee] = initialMode == CommitteeMode.HighSchool
                it[CommitteeTable.mode] = initialMode.name
                it[CommitteeTable.paymentTier] = PaymentTier.Full.name
            }
            delta.committeesCreated++
        } else {
            if (committeeChanged(existingCommittee, first.committeeName, committeeNormalized)) {
                CommitteeTable.update({ CommitteeTable.id eq committeeId }) {
                    it[mymunName] = first.committeeName
                    it[normalizedMymunName] = committeeNormalized
                }
                delta.committeesUpdated++
            }
        }

        rows.forEach { country ->
            val positionName = normalizeMymunLookup(country.memberName)
            val existingPosition = validation.existingPositions[committeeId to positionName]
            val positionId = existingPosition?.get(PositionTable.id) ?: UUID.randomUUID().toString()
            retainedPositionIds += positionId
            if (existingPosition != null) {
                if (positionChanged(existingPosition, country.memberName, positionName)) {
                    PositionTable.update({ PositionTable.id eq positionId }) {
                        it[PositionTable.name] = country.memberName
                        it[PositionTable.normalizedName] = positionName
                    }
                    delta.positionsUpdated++
                }
            } else {
                PositionTable.insert {
                    it[PositionTable.id] = positionId
                    it[PositionTable.conferenceId] = conferenceId
                    it[PositionTable.committeeId] = committeeId
                    it[PositionTable.mappedCommitteeId] = null
                    it[PositionTable.name] = country.memberName
                    it[PositionTable.normalizedName] = positionName
                }
                delta.positionsCreated++
            }
            positionIds[committeeNormalized to positionName] = positionId

            val existingSlotIndexes = SlotTable.selectAll().where { SlotTable.positionId eq positionId }
                .map { it[SlotTable.slotIndex] }
                .toSet()
            (1..slotsPerPosition).filterNot { it in existingSlotIndexes }.forEach { slotIndex ->
                insertEmptySlot(positionId, slotIndex)
                delta.slotsCreated++
            }
        }
    }
    return WrittenPositions(retainedCommitteeIds, retainedPositionIds, positionIds)
}

private data class WrittenDelegates(
    val retainedIds: Set<String>,
    val byRow: Map<Int, String>,
    val byIdentity: Map<DelegateMatchingIdentity, String>,
)

private fun writeDelegates(
    conferenceId: String,
    delegates: List<MymunDelegateRow>,
    validation: MymunUpdateValidation,
    delegationIdsByName: Map<String, String>,
    delta: MymunUpdateChanges,
): WrittenDelegates {
    val retainedDelegateIds = mutableSetOf<String>()
    val delegateIdsByRow = mutableMapOf<Int, String>()
    val delegateIdsByIdentity = mutableMapOf<DelegateMatchingIdentity, String>()
    delegates.forEach { delegate ->
        val matchingIdentity = delegate.matchingIdentity
        val delegateId = validation.resolvedIdByRow[delegate.rowNumber] ?: UUID.randomUUID().toString()
        delegateIdsByRow[delegate.rowNumber] = delegateId
        delegateIdsByIdentity[matchingIdentity] = delegateId
        retainedDelegateIds += delegateId
        val delegationId = delegate.delegationName?.let { delegationIdsByName[normalizeMymunLookup(it)] }
        val existingDelegate = validation.existingDelegateRowsById[delegateId]
        if (existingDelegate != null) {
            if (delegateChanged(existingDelegate, delegate, delegationId)) {
                updateDelegate(delegateId, delegate, delegationId)
                delta.delegatesUpdated++
            }
        } else {
            insertDelegate(conferenceId, delegateId, delegate, delegationId)
            delta.delegatesCreated++
        }
    }
    return WrittenDelegates(retainedDelegateIds, delegateIdsByRow, delegateIdsByIdentity)
}

private fun writePreferences(
    snapshot: MymunWorkbookSnapshot,
    delegates: WrittenDelegates,
    positions: WrittenPositions,
    delta: MymunUpdateChanges,
): List<MissingPreference> {
    if (delegates.retainedIds.isEmpty()) return emptyList()
    val retainedPositions = positions.retainedIds.mapTo(mutableSetOf(), ::PositionId)
    val incomingByDelegate = snapshot.preferenceCandidates.mapNotNull { preference ->
        val delegateId = delegates.byRow[preference.delegateRowNumber] ?: return@mapNotNull null
        val committeeName = preference.parsedCommitteeName?.let(::normalizeMymunLookup) ?: return@mapNotNull null
        val positionName = preference.parsedPositionName?.let(::normalizeMymunLookup) ?: return@mapNotNull null
        val positionId = positions.byName[committeeName to positionName] ?: return@mapNotNull null
        Triple(delegateId, preference.rank, WorkbookValue(PositionId(positionId), preference.rawPreferenceText))
    }.groupBy({ it.first }, { it.second to it.third }).mapValues { (_, values) -> values.toMap() }
    val correctionsByDelegate = PreferenceCompletionTable.selectAll().where {
        PreferenceCompletionTable.delegateId inList delegates.retainedIds.toList()
    }.map { it.toPreferenceCompletionRow() }.groupBy({ it.delegateId }, { it.toSavedPreferenceCard() })

    return delegates.retainedIds.flatMap { delegateId ->
        val update = PreferenceCorrectionPolicy.reconcile(
            detectedRanks = snapshot.preferenceRanks,
            incoming = incomingByDelegate[delegateId].orEmpty(),
            saved = correctionsByDelegate[delegateId].orEmpty(),
            retainedPositions = retainedPositions,
        )
        when (val change = update.corrections) {
            CorrectionChange.Keep -> Unit
            CorrectionChange.Retire -> PreferenceCompletionTable.deleteWhere { PreferenceCompletionTable.delegateId eq delegateId }
            is CorrectionChange.UpgradeLegacy -> {
                PreferenceCompletionTable.deleteWhere { PreferenceCompletionTable.delegateId eq delegateId }
                change.cards.forEach { insertPreferenceCorrection(delegateId, it) }
            }
        }
        update.preferences.toSortedMap().forEach { (rank, preference) ->
            val positionId = preference.positionId.value
            insertPreference(delegateId, rank, positionId, preference.rawText ?: preferenceRawLabel(positionId))
            delta.preferencesWritten++
        }
        update.unresolvedRanks.map { rank -> MissingPreference(DelegateId(delegateId), rank) }
    }
}

private fun writeQuestions(
    conferenceId: String,
    questionColumns: List<MymunQuestionColumn>,
    existingQuestions: Map<String, ResultRow>,
    delta: MymunUpdateChanges,
): Map<String, String> {
    val questionIdsByText = mutableMapOf<String, String>()
    questionColumns.forEach { questionColumn ->
        val normalizedQuestion = normalizeMymunLookup(questionColumn.questionText)
        val existingQuestion = existingQuestions[normalizedQuestion]
        val questionId = existingQuestion?.get(DelegateQuestionTable.id) ?: UUID.randomUUID().toString()
        questionIdsByText[questionColumn.questionText] = questionId
        val roleId = inferQuestionRoleId(questionColumn.questionText)
        val handlingId = inferQuestionHandlingId(questionColumn.questionText, roleId)

        if (existingQuestion == null) {
            DelegateQuestionTable.insert {
                it[DelegateQuestionTable.id] = questionId
                it[DelegateQuestionTable.conferenceId] = conferenceId
                it[DelegateQuestionTable.questionText] = questionColumn.questionText
                it[DelegateQuestionTable.normalizedQuestionText] = normalizedQuestion
                it[DelegateQuestionTable.roleId] = roleId
                it[DelegateQuestionTable.handlingTypeId] = handlingId
                it[DelegateQuestionTable.visibleInDelegateDetail] = roleId == null
                it[DelegateQuestionTable.visibleInVersusView] =
                    roleId == StandardQuestionRoles.ExperienceLevel.id ||
                        handlingId == StandardQuestionHandlingTypes.CommitteeChoiceExplanation.id
                it[DelegateQuestionTable.organizerLabel] = null
                it[DelegateQuestionTable.displayOrder] = questionColumn.displayOrder
            }
            delta.questionsCreated++
        } else {
            if (questionChanged(existingQuestion, questionColumn.questionText, normalizedQuestion)) {
                DelegateQuestionTable.update({ DelegateQuestionTable.id eq questionId }) {
                    it[DelegateQuestionTable.questionText] = questionColumn.questionText
                    it[DelegateQuestionTable.normalizedQuestionText] = normalizedQuestion
                }
                delta.questionsUpdated++
            }
        }
    }
    return questionIdsByText
}

private fun writeAnswers(
    answers: List<MymunQuestionAnswerCell>,
    delegateIdsByRow: Map<Int, String>,
    questionIdsByText: Map<String, String>,
    delta: MymunUpdateChanges,
) {
    answers.forEach { answerCell ->
        val delegateId = delegateIdsByRow[answerCell.delegateRowNumber] ?: return@forEach
        val questionId = questionIdsByText[answerCell.questionColumn.questionText] ?: return@forEach
        DelegateQuestionAnswerTable.insert {
            it[DelegateQuestionAnswerTable.id] = UUID.randomUUID().toString()
            it[DelegateQuestionAnswerTable.delegateId] = delegateId
            it[DelegateQuestionAnswerTable.questionId] = questionId
            it[DelegateQuestionAnswerTable.answer] = answerCell.answer
        }
        delta.answersWritten++
    }
}

private fun delegationChanged(row: ResultRow, incoming: MymunDelegationRow): Boolean =
    row[DelegationTable.name] != incoming.name ||
        row[DelegationTable.normalizedName] != normalizeMymunLookup(incoming.name) ||
        row[DelegationTable.country] != incoming.country ||
        row[DelegationTable.expectedDelegateCount] != incoming.expectedDelegates ||
        row[DelegationTable.currentDelegateCountFromMymun] != incoming.currentDelegates

private fun committeeChanged(row: ResultRow, mymunName: String, normalizedMymunName: String): Boolean =
    row[CommitteeTable.mymunName] != mymunName ||
        row[CommitteeTable.normalizedMymunName] != normalizedMymunName

private fun positionChanged(row: ResultRow, name: String, normalizedName: String): Boolean =
    row[PositionTable.name] != name ||
        row[PositionTable.normalizedName] != normalizedName

private fun questionChanged(row: ResultRow, questionText: String, normalizedQuestionText: String): Boolean =
    row[DelegateQuestionTable.questionText] != questionText ||
        row[DelegateQuestionTable.normalizedQuestionText] != normalizedQuestionText

private fun inferQuestionHandlingId(questionText: String, roleId: String?): String {
    val normalized = normalizeMymunLookup(questionText)
    return when {
        roleId != null -> StandardQuestionHandlingTypes.ExpectedTypedAnswer.id
        isCommitteeExplanationQuestion(normalized) -> StandardQuestionHandlingTypes.CommitteeChoiceExplanation.id
        "visa" in normalized -> StandardQuestionHandlingTypes.VisaSupport.id
        "delegation" in normalized -> StandardQuestionHandlingTypes.DelegationMembership.id
        else -> StandardQuestionHandlingTypes.Default.id
    }
}

private fun isCommitteeExplanationQuestion(normalizedQuestionText: String): Boolean =
    ("why" in normalizedQuestionText && "committee" in normalizedQuestionText) ||
        ("explain" in normalizedQuestionText &&
            ("committee" in normalizedQuestionText || "comittee" in normalizedQuestionText) &&
            "choice" in normalizedQuestionText)

private fun delegateChanged(row: ResultRow, incoming: MymunDelegateRow, delegationId: String?): Boolean =
    row[DelegateTable.delegationId] != delegationId ||
        row[DelegateTable.firstName] != incoming.firstName ||
        row[DelegateTable.lastName] != incoming.lastName ||
        row[DelegateTable.normalizedFirstName] != normalizeMymunLookup(incoming.firstName) ||
        row[DelegateTable.normalizedLastName] != normalizeMymunLookup(incoming.lastName) ||
        row[DelegateTable.email] != incoming.email.ifBlank { null } ||
        row[DelegateTable.normalizedEmail] != incoming.normalizedEmail.ifBlank { null } ||
        row[DelegateTable.country] != incoming.country ||
        row[DelegateTable.city] != incoming.city ||
        row[DelegateTable.streetAddress] != incoming.streetAddress ||
        row[DelegateTable.zipCode] != incoming.zipCode ||
        row[DelegateTable.diet] != incoming.diet ||
        row[DelegateTable.phone] != incoming.phone ||
        row[DelegateTable.nationality] != incoming.nationality ||
        row[DelegateTable.dateOfBirth] != incoming.dateOfBirth?.toString() ||
        row[DelegateTable.delegationNameFromMymun] != incoming.delegationName ||
        row[DelegateTable.applicationStatus] != incoming.applicationStatus ||
        row[DelegateTable.paymentStatus] != (if (incoming.feePaid) PaymentStatus.Paid.name else PaymentStatus.Unpaid.name) ||
        (!incoming.feePaid && row[DelegateTable.paymentTier] != null) ||
        row[DelegateTable.isHeadDelegate] != incoming.isHeadDelegate ||
        row[DelegateTable.createdAtFromMymunEpochMillis] != incoming.createdAt?.toEpochMilliUtc() ||
        row[DelegateTable.submittedAtEpochMillis] != incoming.submittedAt?.toEpochMilliUtc()

private fun insertDelegate(
    conferenceId: String,
    delegateId: String,
    delegate: MymunDelegateRow,
    delegationId: String?,
) {
    DelegateTable.insert {
        it[DelegateTable.id] = delegateId
        it[DelegateTable.conferenceId] = conferenceId
        it[DelegateTable.delegationId] = delegationId
        it[DelegateTable.firstName] = delegate.firstName
        it[DelegateTable.lastName] = delegate.lastName
        it[normalizedFirstName] = normalizeMymunLookup(delegate.firstName)
        it[normalizedLastName] = normalizeMymunLookup(delegate.lastName)
        it[DelegateTable.email] = delegate.email.ifBlank { null }
        it[normalizedEmail] = delegate.normalizedEmail.ifBlank { null }
        it[DelegateTable.country] = delegate.country
        it[DelegateTable.city] = delegate.city
        it[DelegateTable.streetAddress] = delegate.streetAddress
        it[DelegateTable.zipCode] = delegate.zipCode
        it[DelegateTable.diet] = delegate.diet
        it[DelegateTable.phone] = delegate.phone
        it[DelegateTable.nationality] = delegate.nationality
        it[DelegateTable.dateOfBirth] = delegate.dateOfBirth?.toString()
        it[DelegateTable.delegationNameFromMymun] = delegate.delegationName
        it[DelegateTable.applicationStatus] = delegate.applicationStatus
        it[DelegateTable.paymentStatus] = if (delegate.feePaid) PaymentStatus.Paid.name else PaymentStatus.Unpaid.name
        it[DelegateTable.paymentTier] = null
        it[DelegateTable.active] = true
        it[DelegateTable.isHeadDelegate] = delegate.isHeadDelegate
        it[DelegateTable.createdAtFromMymunEpochMillis] = delegate.createdAt?.toEpochMilliUtc()
        it[DelegateTable.submittedAtEpochMillis] = delegate.submittedAt?.toEpochMilliUtc()
    }
}

private fun updateDelegate(delegateId: String, delegate: MymunDelegateRow, delegationId: String?) {
    DelegateTable.update({ DelegateTable.id eq delegateId }) {
        it[DelegateTable.delegationId] = delegationId
        it[DelegateTable.firstName] = delegate.firstName
        it[DelegateTable.lastName] = delegate.lastName
        it[normalizedFirstName] = normalizeMymunLookup(delegate.firstName)
        it[normalizedLastName] = normalizeMymunLookup(delegate.lastName)
        it[DelegateTable.email] = delegate.email.ifBlank { null }
        it[normalizedEmail] = delegate.normalizedEmail.ifBlank { null }
        it[DelegateTable.country] = delegate.country
        it[DelegateTable.city] = delegate.city
        it[DelegateTable.streetAddress] = delegate.streetAddress
        it[DelegateTable.zipCode] = delegate.zipCode
        it[DelegateTable.diet] = delegate.diet
        it[DelegateTable.phone] = delegate.phone
        it[DelegateTable.nationality] = delegate.nationality
        it[DelegateTable.dateOfBirth] = delegate.dateOfBirth?.toString()
        it[DelegateTable.delegationNameFromMymun] = delegate.delegationName
        it[DelegateTable.applicationStatus] = delegate.applicationStatus
        it[DelegateTable.paymentStatus] = if (delegate.feePaid) PaymentStatus.Paid.name else PaymentStatus.Unpaid.name
        if (!delegate.feePaid) {
            it[DelegateTable.paymentTier] = null
        }
        it[DelegateTable.isHeadDelegate] = delegate.isHeadDelegate
        it[DelegateTable.createdAtFromMymunEpochMillis] = delegate.createdAt?.toEpochMilliUtc()
        it[DelegateTable.submittedAtEpochMillis] = delegate.submittedAt?.toEpochMilliUtc()
    }
}

private fun clearWorkbookPreferencesAndAnswers(retainedDelegateIds: Set<String>) {
    retainedDelegateIds.forEach { delegateId ->
        PreferenceTable.deleteWhere { PreferenceTable.delegateId eq delegateId }
        DelegateQuestionAnswerTable.deleteWhere { DelegateQuestionAnswerTable.delegateId eq delegateId }
    }
}

private fun initialCommitteeMode(committeeName: String): CommitteeMode {
    val lowercaseName = committeeName.lowercase()
    return when {
        "high school" in lowercaseName || "highschool" in lowercaseName -> CommitteeMode.HighSchool
        "IPC" in committeeName -> CommitteeMode.Mapped
        else -> CommitteeMode.University
    }
}

private fun LocalDate.toEpochMilliUtc(): Long = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
