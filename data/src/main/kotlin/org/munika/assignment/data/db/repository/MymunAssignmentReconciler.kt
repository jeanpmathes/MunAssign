package org.munika.assignment.data.db.repository

import java.time.Instant
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.tables.CommitteeTable
import org.munika.assignment.data.db.tables.DelegateQuestionTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.DelegationTable
import org.munika.assignment.data.db.tables.PositionTable
import org.munika.assignment.data.db.tables.ReservationTable
import org.munika.assignment.data.db.tables.SlotTable
import org.munika.assignment.data.excel.MymunConfirmedAssignmentCandidate
import org.munika.assignment.data.excel.MymunDelegateRow
import org.munika.assignment.data.excel.normalizeMymunLookup
import org.munika.assignment.domain.model.AssignmentSource
import org.munika.assignment.domain.model.CommitteeMode
import org.munika.assignment.domain.model.PaymentStatus
import org.munika.assignment.domain.repository.UpdateIssue
import org.munika.assignment.domain.repository.UpdateIssueSeverity

/** Reconciles confirmed slots and removes obsolete workbook-owned records in the active transaction. */
internal fun reconcileMymunAssignments(
    conferenceId: String,
    applied: AppliedMymunSnapshot,
    assignmentResolutions: List<Pair<MymunConfirmedAssignmentCandidate, MymunDelegateRow>>,
    pendingBeforeUpdate: Int,
    delta: MymunUpdateChanges,
    recordIssue: (UpdateIssue) -> Unit,
) {
    val existingSlotAssignments = loadSlotAssignments(applied.retainedPositionIds)
    clearMymunAssignments(applied.retainedPositionIds)

    val resolvedAssignmentsByPosition: Map<String, List<String>> = assignmentResolutions
        .mapNotNull { (confirmed, delegate) ->
            val delegateId = applied.delegateIdsByIdentity[delegate.matchingIdentity] ?: return@mapNotNull null
            val positionId = applied.positionIds[normalizeMymunLookup(confirmed.committeeName) to normalizeMymunLookup(confirmed.positionName)] ?: return@mapNotNull null
            positionId to delegateId
        }
        .groupBy({ it.first }, { it.second })

    fun placeConfirmedDelegate(positionId: String, delegateId: String, slotIndex: Int) {
        clearOtherAssignments(delegateId, positionId, slotIndex)
        SlotTable.update({ (SlotTable.positionId eq positionId) and (SlotTable.slotIndex eq slotIndex) }) {
            it[SlotTable.assignedDelegateId] = delegateId
            it[SlotTable.assignmentSource] = AssignmentSource.Mymun.name
            it[SlotTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        if (existingSlotAssignments[positionId to slotIndex] != SlotAssignment(delegateId, AssignmentSource.Mymun.name)) {
            delta.assignmentsConfirmed++
        }
    }

    resolvedAssignmentsByPosition.forEach { (positionId, confirmedDelegateIds) ->
        val positionSlotRows = SlotTable.selectAll().where { SlotTable.positionId eq positionId }
            .sortedBy { it[SlotTable.slotIndex] }
            .toList()
        val confirmedDelegateIdSet = confirmedDelegateIds.toSet()

        // MyMUN-sourced slots for this position were already cleared above, so any occupied
        // slot found here is Application-sourced (pending). A pending delegate who is also
        // confirmed for this position keeps their current slot instead of being displaced.
        val alreadyPlacedSlotIndexByDelegateId = positionSlotRows.mapNotNull { row ->
            val occupant = row[SlotTable.assignedDelegateId]
            if (occupant != null && occupant in confirmedDelegateIdSet) occupant to row[SlotTable.slotIndex] else null
        }.toMap()

        val emptySlotIndexes = positionSlotRows
            .filter { it[SlotTable.assignedDelegateId] == null }
            .map { it[SlotTable.slotIndex] }
        val pendingSlotIndexToOccupant = positionSlotRows
            .filter { row -> row[SlotTable.assignedDelegateId]?.let { it !in confirmedDelegateIdSet } == true }
            .associate { it[SlotTable.slotIndex] to requireNotNull(it[SlotTable.assignedDelegateId]) }
        val placementOrder = (emptySlotIndexes + pendingSlotIndexToOccupant.keys.sorted()).iterator()

        alreadyPlacedSlotIndexByDelegateId.forEach { (delegateId, slotIndex) ->
            placeConfirmedDelegate(positionId, delegateId, slotIndex)
        }

        confirmedDelegateIds
            .filterNot { it in alreadyPlacedSlotIndexByDelegateId }
            .forEach { delegateId ->
                if (!placementOrder.hasNext()) return@forEach
                val slotIndex = placementOrder.next()
                val displacedDelegateId = pendingSlotIndexToOccupant[slotIndex]
                if (displacedDelegateId != null) {
                    val warning = UpdateIssue(
                        severity = UpdateIssueSeverity.Warning,
                        code = "pending_assignment_displaced",
                        message = "Pending assignment for '${delegateDisplayName(displacedDelegateId)}' was cleared to make " +
                            "room for a MyMUN-confirmed delegate in the same position.",
                    )
                    recordIssue(warning)
                    delta.pendingAssignmentsDisplaced++
                }
                placeConfirmedDelegate(positionId, delegateId, slotIndex)
            }
    }

    clearUnpaidPendingAssignments(conferenceId)

    val pruned = pruneRemovedRows(
        conferenceId = conferenceId,
        retainedCommitteeIds = applied.retainedCommitteeIds,
        retainedPositionIds = applied.retainedPositionIds,
        retainedDelegationIds = applied.retainedDelegationIds,
        retainedDelegateIds = applied.retainedDelegateIds,
        retainedQuestionIds = applied.retainedQuestionIds,
    )
    delta.committeesRemoved += pruned.committees
    delta.positionsRemoved += pruned.positions
    delta.delegationsRemoved += pruned.delegations
    delta.delegatesRemoved += pruned.delegates
    delta.questionsRemoved += pruned.questions
    clearInvalidPositionMappings(conferenceId)

    val pendingAfterAssignmentReconcile = countPendingAssignmentsForConference(conferenceId)
    delta.pendingAssignmentsPreserved = pendingAfterAssignmentReconcile
    delta.pendingAssignmentsCleared = (pendingBeforeUpdate - pendingAfterAssignmentReconcile).coerceAtLeast(0)
}

internal fun countPendingAssignmentsForConference(conferenceId: String): Int {
    val positionIds = PositionTable.selectAll()
        .where { PositionTable.conferenceId eq conferenceId }
        .map { it[PositionTable.id] }
        .toSet()
    return countPendingAssignments(positionIds)
}

private fun clearInvalidPositionMappings(conferenceId: String) {
    val validMappedTargetIds = CommitteeTable.selectAll()
        .where {
            (CommitteeTable.conferenceId eq conferenceId) and
                (CommitteeTable.mode neq CommitteeMode.Mapped.name)
        }
        .map { it[CommitteeTable.id] }
        .toSet()
    PositionTable.selectAll()
        .where { PositionTable.conferenceId eq conferenceId }
        .filter { row ->
            val mappedCommitteeId = row[PositionTable.mappedCommitteeId]
            mappedCommitteeId != null && !validMappedTargetIds.contains(mappedCommitteeId)
        }
        .forEach { row ->
            PositionTable.update({ PositionTable.id eq row[PositionTable.id] }) {
                it[PositionTable.mappedCommitteeId] = null
            }
        }
}

private fun countPendingAssignments(positionIds: Set<String>): Int {
    if (positionIds.isEmpty()) return 0
    return SlotTable.selectAll().where {
        (SlotTable.positionId inList positionIds.toList()) and (SlotTable.assignmentSource eq AssignmentSource.Application.name)
    }.count().toInt()
}

private fun loadSlotAssignments(positionIds: Set<String>): Map<Pair<String, Int>, SlotAssignment> {
    if (positionIds.isEmpty()) return emptyMap()
    return SlotTable.selectAll().where { SlotTable.positionId inList positionIds.toList() }
        .mapNotNull { row ->
            val delegateId = row[SlotTable.assignedDelegateId] ?: return@mapNotNull null
            val source = row[SlotTable.assignmentSource] ?: return@mapNotNull null
            (row[SlotTable.positionId] to row[SlotTable.slotIndex]) to SlotAssignment(delegateId, source)
        }
        .toMap()
}

private fun clearUnpaidPendingAssignments(conferenceId: String) {
    val unpaidDelegateIds = DelegateTable.selectAll().where {
        (DelegateTable.conferenceId eq conferenceId) and
            (DelegateTable.paymentStatus eq PaymentStatus.Unpaid.name)
    }.map { it[DelegateTable.id] }
    if (unpaidDelegateIds.isEmpty()) return

    SlotTable.update({
        (SlotTable.assignedDelegateId inList unpaidDelegateIds) and
            (SlotTable.assignmentSource eq AssignmentSource.Application.name)
    }) {
        it[assignedDelegateId] = null
        it[assignmentSource] = null
        it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
    }
}

private fun clearMymunAssignments(retainedPositionIds: Set<String>) {
    if (retainedPositionIds.isEmpty()) return
    SlotTable.update({
        (SlotTable.positionId inList retainedPositionIds.toList()) and (SlotTable.assignmentSource eq AssignmentSource.Mymun.name)
    }) {
        it[SlotTable.assignedDelegateId] = null
        it[SlotTable.assignmentSource] = null
        it[SlotTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
    }
}

private fun clearOtherAssignments(delegateId: String, positionId: String, slotIndex: Int) {
    SlotTable.update({
        (SlotTable.assignedDelegateId eq delegateId) and
            ((SlotTable.positionId neq positionId) or (SlotTable.slotIndex neq slotIndex))
    }) {
        it[SlotTable.assignedDelegateId] = null
        it[SlotTable.assignmentSource] = null
        it[SlotTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
    }
}

private fun pruneRemovedRows(
    conferenceId: String,
    retainedCommitteeIds: Set<String>,
    retainedPositionIds: Set<String>,
    retainedDelegationIds: Set<String>,
    retainedDelegateIds: Set<String>,
    retainedQuestionIds: Set<String>,
): PrunedRowCounts {
    var positions = 0
    var committees = 0
    var delegates = 0
    var delegations = 0
    var questions = 0

    PositionTable.selectAll().where { PositionTable.conferenceId eq conferenceId }
        .map { it[PositionTable.id] }
        .filterNot { it in retainedPositionIds }
        .forEach { positionId ->
            PositionTable.deleteWhere { PositionTable.id eq positionId }
            positions++
        }

    CommitteeTable.selectAll().where { CommitteeTable.conferenceId eq conferenceId }
        .map { it[CommitteeTable.id] }
        .filterNot { it in retainedCommitteeIds }
        .forEach { committeeId ->
            CommitteeTable.deleteWhere { CommitteeTable.id eq committeeId }
            committees++
        }

    val delegateIdsToRemove = DelegateTable.selectAll().where { DelegateTable.conferenceId eq conferenceId }
        .map { it[DelegateTable.id] }
        .filterNot { it in retainedDelegateIds }
    if (delegateIdsToRemove.isNotEmpty()) {
        // The assignedDelegateId FK cascade (ON DELETE SET NULL) only clears that column when
        // the delegate row below is deleted; clear assignmentSource here too so no slot is left
        // half-cleared (assignedDelegateId null but assignmentSource still set).
        SlotTable.update({ SlotTable.assignedDelegateId inList delegateIdsToRemove }) {
            it[SlotTable.assignedDelegateId] = null
            it[SlotTable.assignmentSource] = null
            it[SlotTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        delegateIdsToRemove.forEach { delegateId ->
            DelegateTable.deleteWhere { DelegateTable.id eq delegateId }
            delegates++
        }
    }

    DelegationTable.selectAll().where { DelegationTable.conferenceId eq conferenceId }
        .map { it[DelegationTable.id] }
        .filterNot { it in retainedDelegationIds }
        .forEach { delegationId ->
            ReservationTable.update({ ReservationTable.delegationId eq delegationId }) {
                it[ReservationTable.delegationId] = null
            }
            DelegationTable.deleteWhere { DelegationTable.id eq delegationId }
            delegations++
        }

    DelegateQuestionTable.selectAll().where { DelegateQuestionTable.conferenceId eq conferenceId }
        .map { it[DelegateQuestionTable.id] }
        .filterNot { it in retainedQuestionIds }
        .forEach { questionId ->
            DelegateQuestionTable.deleteWhere { DelegateQuestionTable.id eq questionId }
            questions++
        }

    return PrunedRowCounts(
        positions = positions,
        committees = committees,
        delegates = delegates,
        delegations = delegations,
        questions = questions,
    )
}

private data class PrunedRowCounts(
    val positions: Int,
    val committees: Int,
    val delegates: Int,
    val delegations: Int,
    val questions: Int,
)

private data class SlotAssignment(
    val delegateId: String,
    val assignmentSource: String,
)

private fun delegateDisplayName(delegateId: String): String =
    DelegateTable.selectAll().where { DelegateTable.id eq delegateId }.singleOrNull()?.let {
        "${it[DelegateTable.firstName]} ${it[DelegateTable.lastName]}"
    } ?: "Unknown delegate"
