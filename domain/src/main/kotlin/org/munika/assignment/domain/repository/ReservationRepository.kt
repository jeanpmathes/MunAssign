package org.munika.assignment.domain.repository

import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.DelegationId
import org.munika.assignment.domain.model.ReservationId

/** Persists reservation holds, delegate links, and delegation settings. */
interface ReservationRepository {
    /**
     * Marks whether one delegation should prefill high-school reservation capacity.
     *
     * This organizer-managed setting must be preserved across MyMUN updates for retained
     * delegations and does not change delegate classifications or existing reservations.
     */
    suspend fun setDelegationHighSchoolStatus(
        conferenceId: ConferenceId,
        delegationId: DelegationId,
        isHighSchoolDelegation: Boolean,
    ): Conference

    /** Clears the persistent review marker from every delegation in one conference. */
    suspend fun markDelegationsReviewed(conferenceId: ConferenceId): Conference

    /**
     * Creates an organizer-managed reservation for high-school and/or university capacity.
     *
     * If [delegationId] is present, implementations must verify that the delegation belongs to
     * the same conference and reconcile automatic delegate links after persisting the reservation.
     */
    suspend fun createReservation(
        conferenceId: ConferenceId,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: DelegationId?,
    ): Conference

    /**
     * Updates an organizer-managed reservation and reconciles its delegate consumption.
     *
     * Implementations must reject reductions below existing manual high-school or university
     * delegate usage because manual links represent explicit organizer intent.
     */
    suspend fun updateReservation(
        conferenceId: ConferenceId,
        reservationId: ReservationId,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: DelegationId?,
    ): Conference

    /**
     * Deletes an organizer-managed reservation.
     *
     * Persisted delegate links for that reservation should be removed by the data store cascade,
     * followed by reconciliation of remaining reservations.
     */
    suspend fun deleteReservation(conferenceId: ConferenceId, reservationId: ReservationId): Conference

    /**
     * Manually consumes one reservation for one active delegate.
     *
     * Implementations must replace any previous reservation link for the delegate, enforce bucket
     * capacity for the delegate's high-school/university status, and reconcile automatic links.
     */
    suspend fun assignDelegateReservation(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        reservationId: ReservationId,
    ): Conference

    /**
     * Removes the manual reservation link for one delegate if present.
     *
     * Automatic delegation links are maintained by reconciliation and should be rejected rather
     * than deleted directly.
     */
    suspend fun removeDelegateReservation(conferenceId: ConferenceId, delegateId: DelegateId): Conference
}
