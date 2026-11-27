package org.munika.assignment.data.db.repository

import java.time.Instant
import java.util.UUID
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.DelegationTable
import org.munika.assignment.data.db.tables.ReservationDelegateLinkTable
import org.munika.assignment.data.db.tables.ReservationTable
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.Delegate
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.DelegationId
import org.munika.assignment.domain.model.ReservationDelegateLink
import org.munika.assignment.domain.model.ReservationDelegateLinkId
import org.munika.assignment.domain.model.ReservationId
import org.munika.assignment.domain.model.ReservationLinkSource
import org.munika.assignment.domain.model.ReservationReconciler
import org.munika.assignment.domain.repository.ReservationRepository

internal class SqliteReservationRepository(
    private val database: ConferenceDatabase,
) : ReservationRepository {
    override suspend fun setDelegationHighSchoolStatus(
        conferenceId: ConferenceId,
        delegationId: DelegationId,
        isHighSchoolDelegation: Boolean,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegationId = delegationId.value
        val updated = DelegationTable.update({
            (DelegationTable.id eq delegationId) and (DelegationTable.conferenceId eq conferenceId)
        }) {
            it[DelegationTable.isHighSchoolDelegation] = isHighSchoolDelegation
        }
        require(updated == 1) { "Delegation $delegationId does not belong to conference $conferenceId." }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun markDelegationsReviewed(conferenceId: ConferenceId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val updated = DelegationTable.update({
            (DelegationTable.conferenceId eq conferenceId) and (DelegationTable.needsReview eq true)
        }) {
            it[needsReview] = false
        }
        if (updated > 0) {
            ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
                it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
            }
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun createReservation(
        conferenceId: ConferenceId,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: DelegationId?,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegationId = delegationId?.value
        val trimmed = validateReservationInput(conferenceId, name, highSchoolCount, universityCount, delegationId)
        val now = Instant.now().toEpochMilli()
        ReservationTable.insert {
            it[id] = UUID.randomUUID().toString()
            it[ReservationTable.conferenceId] = conferenceId
            it[ReservationTable.name] = trimmed
            it[ReservationTable.highSchoolCount] = highSchoolCount
            it[ReservationTable.universityCount] = universityCount
            it[ReservationTable.delegationId] = delegationId
            it[createdAtEpochMillis] = now
            it[updatedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        reconcileReservations(conferenceId, now)
    }

    override suspend fun updateReservation(
        conferenceId: ConferenceId,
        reservationId: ReservationId,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: DelegationId?,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val reservationId = reservationId.value
        val delegationId = delegationId?.value
        val trimmed = validateReservationInput(conferenceId, name, highSchoolCount, universityCount, delegationId)
        val conference = loadConferenceGraph(conferenceId)
        val reservation = requireNotNull(conference.reservations.find { it.id.value == reservationId }) {
            "Reservation $reservationId does not belong to conference $conferenceId."
        }
        val manualHighSchoolUsage = reservation.delegateLinks.count {
            it.source == ReservationLinkSource.Manual && it.delegate.active && it.delegate.isHighSchooler
        }
        val manualUniversityUsage = reservation.delegateLinks.count {
            it.source == ReservationLinkSource.Manual && it.delegate.active && !it.delegate.isHighSchooler
        }
        require(highSchoolCount >= manualHighSchoolUsage) {
            "Reservation cannot be reduced below $manualHighSchoolUsage manually linked high-school delegates."
        }
        require(universityCount >= manualUniversityUsage) {
            "Reservation cannot be reduced below $manualUniversityUsage manually linked university delegates."
        }

        val now = Instant.now().toEpochMilli()
        ReservationTable.update({ (ReservationTable.id eq reservationId) and (ReservationTable.conferenceId eq conferenceId) }) {
            it[ReservationTable.name] = trimmed
            it[ReservationTable.highSchoolCount] = highSchoolCount
            it[ReservationTable.universityCount] = universityCount
            it[ReservationTable.delegationId] = delegationId
            it[updatedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        reconcileReservations(conferenceId, now)
    }

    override suspend fun deleteReservation(conferenceId: ConferenceId, reservationId: ReservationId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val reservationId = reservationId.value
        requireReservationInConference(conferenceId, reservationId)
        val now = Instant.now().toEpochMilli()
        ReservationTable.deleteWhere { (ReservationTable.id eq reservationId) and (ReservationTable.conferenceId eq conferenceId) }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        reconcileReservations(conferenceId, now)
    }

    override suspend fun assignDelegateReservation(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        reservationId: ReservationId,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegateId = delegateId.value
        val reservationId = reservationId.value
        requireReservationInConference(conferenceId, reservationId)
        val delegateRow = requireDelegateInConference(conferenceId, delegateId)
        require(delegateRow[DelegateTable.active]) { "Inactive delegates cannot consume reservation capacity." }

        val conference = loadConferenceGraph(conferenceId)
        val delegate = requireNotNull(conference.delegates.find { it.id.value == delegateId }) {
            "Delegate $delegateId does not belong to conference $conferenceId."
        }
        val reservation = requireNotNull(conference.reservations.find { it.id.value == reservationId }) {
            "Reservation $reservationId does not belong to conference $conferenceId."
        }
        val usedInBucket = reservation.delegateLinks.count { link ->
            link.delegate.active &&
                link.delegate.id != delegate.id &&
                link.delegate.isHighSchooler == delegate.isHighSchooler
        }
        val capacity = if (delegate.isHighSchooler) reservation.highSchoolCount else reservation.universityCount
        require(usedInBucket < capacity) {
            val bucket = if (delegate.isHighSchooler) "high-school" else "university"
            "Reservation has no remaining $bucket capacity for delegate ${delegate.displayName}."
        }

        val now = Instant.now().toEpochMilli()
        ReservationDelegateLinkTable.deleteWhere { ReservationDelegateLinkTable.delegateId eq delegateId }
        ReservationDelegateLinkTable.insert {
            it[id] = UUID.randomUUID().toString()
            it[ReservationDelegateLinkTable.reservationId] = reservationId
            it[ReservationDelegateLinkTable.delegateId] = delegateId
            it[linkSource] = ReservationLinkSource.Manual.name
            it[createdAtEpochMillis] = now
            it[updatedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        reconcileReservations(conferenceId, now)
    }

    override suspend fun removeDelegateReservation(conferenceId: ConferenceId, delegateId: DelegateId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegateId = delegateId.value
        requireDelegateInConference(conferenceId, delegateId)
        val existingLink = ReservationDelegateLinkTable.selectAll()
            .where { ReservationDelegateLinkTable.delegateId eq delegateId }
            .singleOrNull()
            ?: return@inTransaction loadConferenceGraph(conferenceId)
        require(existingLink[ReservationDelegateLinkTable.linkSource] == ReservationLinkSource.Manual.name) {
            "Automatic reservation links are maintained by delegation reconciliation."
        }

        val now = Instant.now().toEpochMilli()
        ReservationDelegateLinkTable.deleteWhere { ReservationDelegateLinkTable.id eq existingLink[ReservationDelegateLinkTable.id] }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        reconcileReservations(conferenceId, now)
    }

    private fun requireReservationInConference(conferenceId: String, reservationId: String): ResultRow =
        requireNotNull(
            ReservationTable.selectAll()
                .where { (ReservationTable.id eq reservationId) and (ReservationTable.conferenceId eq conferenceId) }
                .singleOrNull(),
        ) { "Reservation $reservationId does not belong to conference $conferenceId." }

    private fun validateReservationInput(
        conferenceId: String,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: String?,
    ): String {
        val trimmed = name.trim()
        require(trimmed.isNotBlank()) { "Reservation name must not be blank." }
        require(highSchoolCount >= 0) { "High-school reservation count must not be negative." }
        require(universityCount >= 0) { "University reservation count must not be negative." }
        require(highSchoolCount > 0 || universityCount > 0) {
            "Reservation must reserve at least one high-school or university delegate."
        }
        if (delegationId != null) {
            require(
                DelegationTable.selectAll()
                    .where { (DelegationTable.id eq delegationId) and (DelegationTable.conferenceId eq conferenceId) }
                    .any(),
            ) { "Delegation $delegationId does not belong to conference $conferenceId." }
        }
        return trimmed
    }
}

/** Reconciles reservation links and returns the already-loaded, now-reconciled conference graph. */
internal fun reconcileReservations(conferenceId: String, nowEpochMillis: Long): Conference {
    val conference = loadConferenceGraph(conferenceId)
    val currentLinks = conference.reservations.flatMap { it.delegateLinks }
    val result = ReservationReconciler.reconcile(
        conference = conference,
        existingLinks = currentLinks,
        now = Instant.ofEpochMilli(nowEpochMillis),
        idFactory = { ReservationDelegateLinkId(UUID.randomUUID().toString()) },
    )
    result.removedLinkIds.forEach { linkId ->
        ReservationDelegateLinkTable.deleteWhere { ReservationDelegateLinkTable.id eq linkId.value }
    }
    result.links.forEach { link ->
        upsertReservationDelegateLink(link)
    }
    return conference
}

private fun upsertReservationDelegateLink(link: ReservationDelegateLink) {
    val existing = ReservationDelegateLinkTable.selectAll()
        .where { ReservationDelegateLinkTable.id eq link.id.value }
        .singleOrNull()
    if (existing == null) {
        ReservationDelegateLinkTable.insert {
            it[id] = link.id.value
            it[reservationId] = link.reservation.id.value
            it[delegateId] = link.delegate.id.value
            it[linkSource] = link.source.name
            it[createdAtEpochMillis] = link.createdAt.toEpochMilli()
            it[updatedAtEpochMillis] = link.updatedAt.toEpochMilli()
        }
    } else {
        ReservationDelegateLinkTable.update({ ReservationDelegateLinkTable.id eq link.id.value }) {
            it[reservationId] = link.reservation.id.value
            it[delegateId] = link.delegate.id.value
            it[linkSource] = link.source.name
            it[updatedAtEpochMillis] = link.updatedAt.toEpochMilli()
        }
    }
}
