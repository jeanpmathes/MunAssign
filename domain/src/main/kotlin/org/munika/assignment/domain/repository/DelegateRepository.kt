package org.munika.assignment.domain.repository

import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateCommentId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.PaymentTier

/** Persists organizer-managed delegate status, tier, and notes. */
interface DelegateRepository {
    /** Classifies one MyMUN-paid delegate as Full or Reduced for assignment guidance. */
    suspend fun setDelegatePaymentTier(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        paymentTier: PaymentTier,
    ): Conference

    /**
     * Deactivates one delegate for local assignment workflows.
     *
     * Implementations must reject delegates with MyMUN-confirmed assignments. Pending MunAssign
     * assignments are organizer-managed and should be cleared as part of deactivation.
     */
    suspend fun deactivateDelegate(conferenceId: ConferenceId, delegateId: DelegateId): Conference

    /**
     * Reactivates one delegate for local assignment workflows.
     *
     * Reactivation restores eligibility but must not recreate any previously cleared assignment.
     */
    suspend fun reactivateDelegate(conferenceId: ConferenceId, delegateId: DelegateId): Conference

    /**
     * Adds an organizer-managed note to one delegate.
     */
    suspend fun addDelegateComment(conferenceId: ConferenceId, delegateId: DelegateId, body: String): Conference

    /**
     * Updates an organizer-managed delegate note.
     */
    suspend fun updateDelegateComment(conferenceId: ConferenceId, commentId: DelegateCommentId, body: String): Conference

    /**
     * Deletes an organizer-managed delegate note.
     */
    suspend fun deleteDelegateComment(conferenceId: ConferenceId, commentId: DelegateCommentId): Conference
}
