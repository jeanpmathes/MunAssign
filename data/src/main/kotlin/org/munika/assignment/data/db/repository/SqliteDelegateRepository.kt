package org.munika.assignment.data.db.repository

import java.time.Instant
import java.util.UUID
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.data.db.tables.DelegateCommentTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.SlotTable
import org.munika.assignment.domain.model.AssignmentSource
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.Delegate
import org.munika.assignment.domain.model.DelegateCommentId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.PaymentStatus
import org.munika.assignment.domain.model.PaymentTier
import org.munika.assignment.domain.repository.DelegateRepository
import org.slf4j.LoggerFactory

internal class SqliteDelegateRepository(
    private val database: ConferenceDatabase,
) : DelegateRepository {
    private val logger = LoggerFactory.getLogger(SqliteDelegateRepository::class.java)

    override suspend fun setDelegatePaymentTier(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        paymentTier: PaymentTier,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegateId = delegateId.value
        val delegate = requireNotNull(
            DelegateTable.selectAll().where {
                (DelegateTable.id eq delegateId) and (DelegateTable.conferenceId eq conferenceId)
            }.singleOrNull(),
        ) { "Delegate $delegateId does not belong to conference $conferenceId." }
        require(delegate[DelegateTable.paymentStatus] == PaymentStatus.Paid.name) {
            "Only paid delegates can have a payment tier."
        }
        DelegateTable.update({ DelegateTable.id eq delegateId }) {
            it[DelegateTable.paymentTier] = paymentTier.name
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[ConferenceTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun deactivateDelegate(conferenceId: ConferenceId, delegateId: DelegateId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegateId = delegateId.value
        requireDelegateInConference(conferenceId, delegateId)
        val assignedSlot = SlotTable.selectAll()
            .where { SlotTable.assignedDelegateId eq delegateId }
            .singleOrNull()
        require(assignedSlot?.get(SlotTable.assignmentSource) != AssignmentSource.Mymun.name) {
            "Confirmed delegates cannot be deactivated in MunAssign."
        }

        val now = Instant.now().toEpochMilli()
        if (assignedSlot?.get(SlotTable.assignmentSource) == AssignmentSource.Application.name) {
            clearSlotAssignment(assignedSlot[SlotTable.id], now)
        }
        DelegateTable.update({ (DelegateTable.id eq delegateId) and (DelegateTable.conferenceId eq conferenceId) }) {
            it[DelegateTable.active] = false
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        val conference = reconcileReservations(conferenceId, now)
        logger.info("Deactivated delegate={} conference={} clearedPending={}", delegateId, conferenceId, assignedSlot != null)
        conference
    }

    override suspend fun reactivateDelegate(conferenceId: ConferenceId, delegateId: DelegateId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegateId = delegateId.value
        requireDelegateInConference(conferenceId, delegateId)
        val now = Instant.now().toEpochMilli()
        DelegateTable.update({ (DelegateTable.id eq delegateId) and (DelegateTable.conferenceId eq conferenceId) }) {
            it[DelegateTable.active] = true
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        val conference = reconcileReservations(conferenceId, now)
        logger.info("Reactivated delegate={} conference={}", delegateId, conferenceId)
        conference
    }

    override suspend fun addDelegateComment(conferenceId: ConferenceId, delegateId: DelegateId, body: String): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegateId = delegateId.value
        val trimmed = body.trim()
        require(trimmed.isNotBlank()) { "Comment body must not be blank." }
        requireDelegateInConference(conferenceId, delegateId)
        val now = Instant.now().toEpochMilli()
        DelegateCommentTable.insert {
            it[DelegateCommentTable.id] = UUID.randomUUID().toString()
            it[DelegateCommentTable.delegateId] = delegateId
            it[DelegateCommentTable.body] = trimmed
            it[DelegateCommentTable.createdAtEpochMillis] = now
            it[DelegateCommentTable.updatedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun updateDelegateComment(conferenceId: ConferenceId, commentId: DelegateCommentId, body: String): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val commentId = commentId.value
        val trimmed = body.trim()
        require(trimmed.isNotBlank()) { "Comment body must not be blank." }
        requireCommentInConference(conferenceId, commentId)
        val now = Instant.now().toEpochMilli()
        DelegateCommentTable.update({ DelegateCommentTable.id eq commentId }) {
            it[DelegateCommentTable.body] = trimmed
            it[updatedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun deleteDelegateComment(conferenceId: ConferenceId, commentId: DelegateCommentId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val commentId = commentId.value
        requireCommentInConference(conferenceId, commentId)
        val now = Instant.now().toEpochMilli()
        DelegateCommentTable.deleteWhere { DelegateCommentTable.id eq commentId }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        loadConferenceGraph(conferenceId)
    }

    private fun requireCommentInConference(conferenceId: String, commentId: String): ResultRow {
        val comment = requireNotNull(
            DelegateCommentTable.selectAll()
                .where { DelegateCommentTable.id eq commentId }
                .singleOrNull(),
        ) { "Comment $commentId does not exist." }
        requireDelegateInConference(conferenceId, comment[DelegateCommentTable.delegateId])
        return comment
    }
}

internal fun requireDelegateInConference(conferenceId: String, delegateId: String): ResultRow =
    requireNotNull(
        DelegateTable.selectAll()
            .where { (DelegateTable.id eq delegateId) and (DelegateTable.conferenceId eq conferenceId) }
            .singleOrNull(),
    ) { "Delegate $delegateId does not belong to conference $conferenceId." }
