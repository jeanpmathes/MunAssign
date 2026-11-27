package org.munika.assignment.domain.repository

import org.munika.assignment.domain.model.CommitteeId
import org.munika.assignment.domain.model.CommitteeMode
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.PaymentTier
import org.munika.assignment.domain.model.PositionId
import org.munika.assignment.domain.model.SlotId

/** Persists assignment board changes within one conference and returns the updated graph. */
interface AssignmentRepository {
    /**
     * Sets the uniform slot count for every position in one committee.
     *
     * Implementations must create missing empty slots when increasing the count and reject
     * reductions that would remove occupied slots.
     */
    suspend fun setCommitteeSlotsPerPosition(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        slotsPerPosition: Int,
    ): Conference

    /**
     * Marks whether one committee is intended for high-school delegates.
     *
     * This organizer-managed status is assignment guidance and must be preserved across MyMUN
     * updates for retained committees.
     */
    suspend fun setCommitteeHighSchoolStatus(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        isHighSchoolCommittee: Boolean,
    ): Conference

    /**
     * Sets the organizer-managed committee assignment mode.
     *
     * Switching a committee away from [CommitteeMode.Mapped] clears its position mappings.
     * Switching a committee to [CommitteeMode.Mapped] must be rejected while other IPC positions
     * still map to it.
     */
    suspend fun setCommitteeMode(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        mode: CommitteeMode,
    ): Conference

    /** Sets one committee's organizer-managed Full or Reduced assignment tier. */
    suspend fun setCommitteePaymentTier(
        conferenceId: ConferenceId,
        committeeId: CommitteeId,
        paymentTier: PaymentTier,
    ): Conference

    /**
     * Sets or clears the non-mapped committee that an IPC position corresponds to.
     *
     * Implementations must reject mappings for positions whose owning committee is not mapped,
     * mappings to committees from another conference, and mappings to mapped committees.
     */
    suspend fun setPositionMappedCommittee(
        conferenceId: ConferenceId,
        positionId: PositionId,
        mappedCommitteeId: CommitteeId?,
    ): Conference

    /**
     * Creates or replaces a pending MunAssign assignment for one slot.
     *
     * Implementations must never overwrite MyMUN-confirmed assignments. If the chosen delegate
     * already has a pending assignment elsewhere, [moveExistingPending] controls whether that
     * existing pending assignment is moved or rejected.
     */
    suspend fun assignDelegateToSlot(
        conferenceId: ConferenceId,
        slotId: SlotId,
        delegateId: DelegateId,
        moveExistingPending: Boolean,
    ): Conference

    /**
     * Replaces the complete pending selection for one position without changing confirmed slots.
     *
     * [selectedDelegateIds] must contain exactly one delegate for every non-confirmed slot. Existing
     * selected pending occupants retain their slots; new occupants fill the remaining slots in the
     * supplied order.
     */
    suspend fun setPositionPendingAssignments(
        conferenceId: ConferenceId,
        positionId: PositionId,
        selectedDelegateIds: List<DelegateId>,
    ): Conference

    /**
     * Atomically exchanges two eligible pending occupants assigned outside their preferences.
     *
     * The source delegate must rank the target position; the target delegate may remain outside
     * their preferences. Both expected occupants and current eligibility are revalidated before
     * writing. Stale or invalid requests leave both assignments unchanged. Confirmed assignments
     * and occupants already assigned to a ranked position cannot be moved.
     */
    suspend fun swapPendingAssignments(
        conferenceId: ConferenceId,
        sourceSlotId: SlotId,
        targetSlotId: SlotId,
        expectedSourceDelegateId: DelegateId,
        expectedTargetDelegateId: DelegateId,
    ): Conference

    /**
     * Clears a pending MunAssign assignment from one slot.
     *
     * MyMUN-confirmed assignments are controlled only by later MyMUN updates and must be rejected.
     */
    suspend fun clearPendingSlot(conferenceId: ConferenceId, slotId: SlotId): Conference
}
