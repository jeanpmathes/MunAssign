package org.munika.assignment.data.db.repository

import java.time.Instant
import java.util.UUID
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.tables.CommitteeTable
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.PositionTable
import org.munika.assignment.data.db.tables.PreferenceTable
import org.munika.assignment.data.db.tables.SlotTable
import org.munika.assignment.domain.model.AssignmentEligibility
import org.munika.assignment.domain.model.AssignmentSource
import org.munika.assignment.domain.model.CommitteeId
import org.munika.assignment.domain.model.CommitteeMode
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.Delegate
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.PaymentStatus
import org.munika.assignment.domain.model.PaymentTier
import org.munika.assignment.domain.model.PositionId
import org.munika.assignment.domain.model.SlotId
import org.munika.assignment.domain.model.pendingAssignmentSwaps
import org.munika.assignment.domain.repository.AssignmentRepository
import org.slf4j.LoggerFactory

internal class SqliteAssignmentRepository(
    private val database: ConferenceDatabase,
) : AssignmentRepository {
    private val logger = LoggerFactory.getLogger(SqliteAssignmentRepository::class.java)

    override suspend fun setCommitteeSlotsPerPosition(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        slotsPerPosition: Int,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val committeeId = committeeId.value
        require(slotsPerPosition >= 1) { "Committee slot count must be at least 1." }
        val committee = requireNotNull(
            CommitteeTable.selectAll()
                .where { (CommitteeTable.id eq committeeId) and (CommitteeTable.conferenceId eq conferenceId) }
                .singleOrNull(),
        ) { "Committee $committeeId does not belong to conference $conferenceId." }
        val currentSlotsPerPosition = committee[CommitteeTable.slotsPerPosition]
        if (currentSlotsPerPosition == slotsPerPosition) {
            return@inTransaction loadConferenceGraph(conferenceId)
        }

        val positionIds = PositionTable.selectAll()
            .where { PositionTable.committeeId eq committeeId }
            .map { it[PositionTable.id] }
        if (slotsPerPosition < currentSlotsPerPosition && positionIds.isNotEmpty()) {
            val occupiedRemovedSlot = SlotTable.selectAll().where {
                (SlotTable.positionId inList positionIds) and
                    (SlotTable.slotIndex greater slotsPerPosition) and
                    (SlotTable.assignedDelegateId neq null)
            }.firstOrNull()
            require(occupiedRemovedSlot == null) {
                "Cannot reduce slot count because one or more removed slots are occupied."
            }
        }

        val now = Instant.now().toEpochMilli()
        if (slotsPerPosition > currentSlotsPerPosition) {
            positionIds.forEach { positionId ->
                val existingSlotIndexes = SlotTable.selectAll().where { SlotTable.positionId eq positionId }
                    .map { it[SlotTable.slotIndex] }
                    .toSet()
                ((currentSlotsPerPosition + 1)..slotsPerPosition)
                    .filterNot { it in existingSlotIndexes }
                    .forEach { slotIndex -> insertEmptySlot(positionId, slotIndex) }
            }
        } else if (positionIds.isNotEmpty()) {
            SlotTable.deleteWhere {
                (SlotTable.positionId inList positionIds) and (SlotTable.slotIndex greater slotsPerPosition)
            }
        }

        CommitteeTable.update({ CommitteeTable.id eq committeeId }) {
            it[CommitteeTable.slotsPerPosition] = slotsPerPosition
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[ConferenceTable.updatedAtEpochMillis] = now
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun setCommitteeHighSchoolStatus(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        isHighSchoolCommittee: Boolean,
    ): Conference = setCommitteeMode(
        conferenceId = conferenceId,
        committeeId = committeeId,
        mode = if (isHighSchoolCommittee) CommitteeMode.HighSchool else CommitteeMode.University,
    )

    override suspend fun setCommitteeMode(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        mode: CommitteeMode,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val committeeId = committeeId.value
        val committee = requireCommitteeInConference(conferenceId, committeeId)
        val currentMode = CommitteeMode.valueOf(committee[CommitteeTable.mode])
        if (mode == CommitteeMode.Mapped) {
            val inboundMapping = PositionTable.selectAll()
                .where { (PositionTable.conferenceId eq conferenceId) and (PositionTable.mappedCommitteeId eq committeeId) }
                .firstOrNull()
            require(inboundMapping == null) {
                "Committee $committeeId cannot become mapped while positions map to it."
            }
        }
        if (currentMode == CommitteeMode.Mapped && mode != CommitteeMode.Mapped) {
            val mappedPositionNames = PositionTable.selectAll()
                .where { PositionTable.committeeId eq committeeId }
                .filter { it[PositionTable.mappedCommitteeId] != null }
                .map { it[PositionTable.name] }
            require(mappedPositionNames.isEmpty()) {
                "Committee ${committee[CommitteeTable.mymunName]} cannot leave mapped mode while correspondences are set for " +
                    mappedPositionNames.joinToString(limit = 3) + ". Remove all correspondences first."
            }
        }
        val updated = CommitteeTable.update({
            (CommitteeTable.id eq committeeId) and (CommitteeTable.conferenceId eq conferenceId)
        }) {
            it[CommitteeTable.mode] = mode.name
            it[CommitteeTable.isHighSchoolCommittee] = mode == CommitteeMode.HighSchool
        }
        require(updated == 1) { "Committee $committeeId does not belong to conference $conferenceId." }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun setCommitteePaymentTier(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        paymentTier: PaymentTier,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val committeeId = committeeId.value
        requireCommitteeInConference(conferenceId, committeeId)
        CommitteeTable.update({
            (CommitteeTable.id eq committeeId) and (CommitteeTable.conferenceId eq conferenceId)
        }) {
            it[CommitteeTable.paymentTier] = paymentTier.name
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[ConferenceTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun setPositionMappedCommittee(
        conferenceId: ConferenceId,
        positionId: PositionId,
        mappedCommitteeId: CommitteeId?,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val positionId = positionId.value
        val mappedCommitteeId = mappedCommitteeId?.value
        val position = requireNotNull(
            PositionTable.selectAll()
                .where { (PositionTable.id eq positionId) and (PositionTable.conferenceId eq conferenceId) }
                .singleOrNull(),
        ) { "Position $positionId does not belong to conference $conferenceId." }
        val owningCommittee = requireCommitteeInConference(conferenceId, position[PositionTable.committeeId])
        require(CommitteeMode.valueOf(owningCommittee[CommitteeTable.mode]) == CommitteeMode.Mapped) {
            "Position $positionId belongs to a committee that is not mapped."
        }
        val target = mappedCommitteeId?.let { targetId -> requireCommitteeInConference(conferenceId, targetId) }
        require(target == null || CommitteeMode.valueOf(target[CommitteeTable.mode]) != CommitteeMode.Mapped) {
            "Position $positionId cannot map to a mapped committee."
        }
        PositionTable.update({ PositionTable.id eq positionId }) {
            it[PositionTable.mappedCommitteeId] = mappedCommitteeId
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun assignDelegateToSlot(
        conferenceId: ConferenceId,
        slotId: SlotId,
        delegateId: DelegateId,
        moveExistingPending: Boolean,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val slotId = slotId.value
        val delegateId = delegateId.value
        val slot = requireSlotInConference(conferenceId, slotId)
        require(slot[SlotTable.assignmentSource] != AssignmentSource.Mymun.name) {
            "Confirmed assignments are controlled by MyMUN updates and cannot be changed in MunAssign."
        }
        val replacedDelegateId = slot[SlotTable.assignedDelegateId]

        requireManualAssignmentEligibility(requireDelegateInConference(conferenceId, delegateId))

        val existingAssignment = SlotTable.selectAll()
            .where { SlotTable.assignedDelegateId eq delegateId }
            .singleOrNull()
        if (existingAssignment != null && existingAssignment[SlotTable.id] != slotId) {
            when (existingAssignment[SlotTable.assignmentSource]) {
                AssignmentSource.Mymun.name -> {
                    throw IllegalArgumentException(
                        "Confirmed assignments are controlled by MyMUN updates and cannot be moved in MunAssign.",
                    )
                }
                AssignmentSource.Application.name -> {
                    require(moveExistingPending) {
                        "Delegate already has a pending assignment. Confirm moving it before assigning a new slot."
                    }
                    clearSlotAssignment(existingAssignment[SlotTable.id], Instant.now().toEpochMilli())
                    logger.info(
                        "Moved pending assignment delegate={} fromSlot={} toSlot={} conference={}",
                        delegateId,
                        existingAssignment[SlotTable.id],
                        slotId,
                        conferenceId,
                    )
                }
                else -> error("Assigned delegate $delegateId has no assignment source.")
            }
        }

        val now = Instant.now().toEpochMilli()
        SlotTable.update({ SlotTable.id eq slotId }) {
            it[assignedDelegateId] = delegateId
            it[assignmentSource] = AssignmentSource.Application.name
            it[updatedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        logger.info(
            "Assigned delegate={} to slot={} conference={} source={} replacedDelegate={}",
            delegateId,
            slotId,
            conferenceId,
            AssignmentSource.Application.name,
            replacedDelegateId,
        )
        loadConferenceGraph(conferenceId)
    }

    override suspend fun setPositionPendingAssignments(
        conferenceId: ConferenceId,
        positionId: PositionId,
        selectedDelegateIds: List<DelegateId>,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val positionId = positionId.value
        require(
            PositionTable.selectAll()
                .where { (PositionTable.id eq positionId) and (PositionTable.conferenceId eq conferenceId) }
                .singleOrNull() != null,
        ) { "Position $positionId does not belong to conference $conferenceId." }

        val selectedIds = selectedDelegateIds.map { it.value }
        require(selectedIds.size == selectedIds.toSet().size) {
            "Position selection must not contain the same delegate more than once."
        }
        val slots = SlotTable.selectAll()
            .where { SlotTable.positionId eq positionId }
            .orderBy(SlotTable.slotIndex)
            .toList()
        val editableSlots = slots.filter { it[SlotTable.assignmentSource] != AssignmentSource.Mymun.name }
        require(selectedIds.size == editableSlots.size) {
            "Select exactly ${editableSlots.size} delegate${if (editableSlots.size == 1) "" else "s"} for the non-confirmed slots."
        }

        val currentPendingByDelegate = editableSlots
            .filter { it[SlotTable.assignmentSource] == AssignmentSource.Application.name }
            .associateBy { requireNotNull(it[SlotTable.assignedDelegateId]) }
        selectedIds.forEach { delegateId ->
            val delegate = requireDelegateInConference(conferenceId, delegateId)
            val existingAssignment = SlotTable.selectAll()
                .where { SlotTable.assignedDelegateId eq delegateId }
                .singleOrNull()
            if (delegateId in currentPendingByDelegate) {
                require(existingAssignment?.get(SlotTable.positionId) == positionId) {
                    "Pending occupant $delegateId is no longer assigned to this position."
                }
            } else {
                require(existingAssignment == null) {
                    "Delegate $delegateId already has an assignment and cannot be selected for this position."
                }
                requireManualAssignmentEligibility(delegate)
                require(
                    PreferenceTable.selectAll().where {
                        (PreferenceTable.delegateId eq delegateId) and
                            (PreferenceTable.positionId eq positionId)
                    }.any(),
                ) { "Delegate $delegateId did not rank this position." }
            }
        }

        val now = Instant.now().toEpochMilli()
        currentPendingByDelegate
            .filterKeys { it !in selectedIds }
            .values
            .forEach { slot -> clearSlotAssignment(slot[SlotTable.id], now) }

        val retainedSlotIds = currentPendingByDelegate
            .filterKeys { it in selectedIds }
            .values
            .mapTo(mutableSetOf()) { it[SlotTable.id] }
        val availableSlots = editableSlots.filter { it[SlotTable.id] !in retainedSlotIds }.iterator()
        selectedIds.filterNot { it in currentPendingByDelegate }.forEach { delegateId ->
            val slot = availableSlots.next()
            SlotTable.update({ SlotTable.id eq slot[SlotTable.id] }) {
                it[assignedDelegateId] = delegateId
                it[assignmentSource] = AssignmentSource.Application.name
                it[updatedAtEpochMillis] = now
            }
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        logger.info(
            "Set pending position selection position={} conference={} delegates={}",
            positionId,
            conferenceId,
            selectedIds,
        )
        loadConferenceGraph(conferenceId)
    }

    override suspend fun swapPendingAssignments(
        conferenceId: ConferenceId,
        sourceSlotId: SlotId,
        targetSlotId: SlotId,
        expectedSourceDelegateId: DelegateId,
        expectedTargetDelegateId: DelegateId,
    ): Conference = database.inTransaction {
        require(sourceSlotId != targetSlotId) { "A swap requires two different slots." }
        requireSlotInConference(conferenceId.value, sourceSlotId.value)
        requireSlotInConference(conferenceId.value, targetSlotId.value)
        val conference = loadConferenceGraph(conferenceId.value)
        require(
            conference.pendingAssignmentSwaps()[expectedSourceDelegateId].orEmpty().any { swap ->
                swap.sourceSlot.id == sourceSlotId && swap.targetSlot.id == targetSlotId &&
                    swap.targetDelegate.id == expectedTargetDelegateId
            },
        ) { "This swap is no longer available. Review the current assignments again." }

        val now = Instant.now().toEpochMilli()
        clearSlotAssignment(sourceSlotId.value, now)
        clearSlotAssignment(targetSlotId.value, now)
        SlotTable.update({ SlotTable.id eq sourceSlotId.value }) {
            it[assignedDelegateId] = expectedTargetDelegateId.value
            it[assignmentSource] = AssignmentSource.Application.name
            it[updatedAtEpochMillis] = now
        }
        SlotTable.update({ SlotTable.id eq targetSlotId.value }) {
            it[assignedDelegateId] = expectedSourceDelegateId.value
            it[assignmentSource] = AssignmentSource.Application.name
            it[updatedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId.value }) {
            it[updatedAtEpochMillis] = now
        }
        logger.info(
            "Swapped pending assignments sourceSlot={} targetSlot={} conference={}",
            sourceSlotId.value,
            targetSlotId.value,
            conferenceId.value,
        )
        loadConferenceGraph(conferenceId.value)
    }

    override suspend fun clearPendingSlot(conferenceId: ConferenceId, slotId: SlotId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val slotId = slotId.value
        val slot = requireSlotInConference(conferenceId, slotId)
        require(slot[SlotTable.assignmentSource] != AssignmentSource.Mymun.name) {
            "Confirmed assignments are controlled by MyMUN updates and cannot be cleared in MunAssign."
        }
        require(slot[SlotTable.assignmentSource] == AssignmentSource.Application.name) {
            "Only pending MunAssign assignments can be cleared."
        }

        val now = Instant.now().toEpochMilli()
        clearSlotAssignment(slotId, now)
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        logger.info(
            "Cleared pending assignment slot={} delegate={} conference={}",
            slotId,
            slot[SlotTable.assignedDelegateId],
            conferenceId,
        )
        loadConferenceGraph(conferenceId)
    }

    private fun requireSlotInConference(conferenceId: String, slotId: String): ResultRow {
        val slot = requireNotNull(SlotTable.selectAll().where { SlotTable.id eq slotId }.singleOrNull()) {
            "Slot $slotId does not exist."
        }
        val position = requireNotNull(
            PositionTable.selectAll()
                .where { (PositionTable.id eq slot[SlotTable.positionId]) and (PositionTable.conferenceId eq conferenceId) }
                .singleOrNull(),
        ) { "Slot $slotId does not belong to conference $conferenceId." }
        require(position[PositionTable.conferenceId] == conferenceId) {
            "Slot $slotId does not belong to conference $conferenceId."
        }
        return slot
    }

    private fun requireCommitteeInConference(conferenceId: String, committeeId: String): ResultRow =
        requireNotNull(
            CommitteeTable.selectAll()
                .where { (CommitteeTable.id eq committeeId) and (CommitteeTable.conferenceId eq conferenceId) }
                .singleOrNull(),
        ) { "Committee $committeeId does not belong to conference $conferenceId." }
}

internal fun insertEmptySlot(positionId: String, slotIndex: Int) {
    SlotTable.insert {
        it[SlotTable.id] = UUID.randomUUID().toString()
        it[SlotTable.positionId] = positionId
        it[SlotTable.slotIndex] = slotIndex
        it[SlotTable.assignedDelegateId] = null
        it[SlotTable.assignmentSource] = null
        it[SlotTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
    }
}

internal fun clearSlotAssignment(slotId: String, updatedAt: Long) {
    SlotTable.update({ SlotTable.id eq slotId }) {
        it[assignedDelegateId] = null
        it[assignmentSource] = null
        it[updatedAtEpochMillis] = updatedAt
    }
}

private fun requireManualAssignmentEligibility(delegate: ResultRow) {
    val eligibility = AssignmentEligibility.assess(
        active = delegate[DelegateTable.active],
        paid = delegate[DelegateTable.paymentStatus] == PaymentStatus.Paid.name,
        applicationStatus = delegate[DelegateTable.applicationStatus],
    )
    when (eligibility) {
        AssignmentEligibility.Eligible -> Unit
        AssignmentEligibility.Inactive -> throw IllegalArgumentException("Only active delegates can be manually assigned.")
        AssignmentEligibility.Unpaid -> throw IllegalArgumentException("Only paid delegates can be manually assigned.")
        AssignmentEligibility.UnusableApplicationStatus ->
            throw IllegalArgumentException("Only accepted, assigned, or checked-in delegates can be manually assigned.")
    }
}
