package org.munika.assignment.ui.viewmodel

import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.DelegationId
import org.munika.assignment.domain.model.ReservationId
import org.munika.assignment.domain.repository.ReservationRepository

internal class ReservationController(
    private val session: ConferenceSession,
    private val repository: ReservationRepository,
) {
    fun openDelegationOverview(): Unit {
        change { it.copy(delegationOverviewOpen = true, delegationOverviewTargetId = null) }
    }

    fun openDelegationOverviewFor(delegationId: String): Unit {
        change {
            it.copy(
                delegationOverviewOpen = true,
                delegationOverviewTargetId = delegationId,
                reservationManagerOpen = false,
                reservationManagerDelegationId = null,
                reservationActionError = null,
            )
        }
    }

    fun closeDelegationOverview() {
        val conference = session.state.value.selectedConference
        change { it.copy(delegationOverviewOpen = false, delegationOverviewTargetId = null) }
        if (conference?.delegations?.any { it.needsReview } == true) {
            session.mutateConference(
                "Delegations could not be marked as reviewed.",
                "Delegation review update failed",
                conferenceId = conference.id.value,
                clearOnStart = false,
                action = repository::markDelegationsReviewed,
            )
        }
    }

    fun setDelegationHighSchoolStatus(delegationId: String, isHighSchoolDelegation: Boolean): Unit = session.mutateConference(
        "Delegation school level could not be changed.",
        "Delegation school level update failed",
    ) { conferenceId ->
        repository.setDelegationHighSchoolStatus(
            conferenceId = conferenceId,
            delegationId = DelegationId(delegationId),
            isHighSchoolDelegation = isHighSchoolDelegation,
        )
    }

    fun openDelegationReservationEditor(delegationId: String): Unit {
        val delegation = session.state.value.selectedConference?.delegations?.firstOrNull { it.id.value == delegationId } ?: return
        change {
            it.copy(
                delegationReservationDraft = delegation.toQuickReservationDraftUiState(),
                delegationReservationActionError = null,
            )
        }
    }

    fun closeDelegationReservationEditor(): Unit {
        change {
            it.copy(
                delegationReservationDraft = null,
                delegationReservationActionError = null,
            )
        }
    }

    fun openReservationManager(delegationId: String? = null): Unit {
        change {
            it.copy(
                reservationManagerOpen = true,
                reservationManagerDelegationId = delegationId,
            )
        }
    }

    fun closeReservationManager(): Unit {
        change {
            it.copy(
                reservationManagerOpen = false,
                reservationManagerDelegationId = null,
            )
        }
    }

    fun clearReservationActionError(): Unit {
        change { it.copy(reservationActionError = null, delegateReservationActionError = null) }
    }

    fun createReservation(
        conferenceId: String,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: String?,
    ): Unit {
        updateReservationState(conferenceId) {
            repository.createReservation(
                conferenceId = ConferenceId(conferenceId),
                name = name,
                highSchoolCount = highSchoolCount,
                universityCount = universityCount,
                delegationId = delegationId?.let(::DelegationId),
            )
        }
    }

    fun updateReservation(
        conferenceId: String,
        reservationId: String,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: String?,
    ): Unit {
        updateReservationState(conferenceId) {
            repository.updateReservation(
                conferenceId = ConferenceId(conferenceId),
                reservationId = ReservationId(reservationId),
                name = name,
                highSchoolCount = highSchoolCount,
                universityCount = universityCount,
                delegationId = delegationId?.let(::DelegationId),
            )
        }
    }

    fun deleteReservation(conferenceId: String, reservationId: String): Unit {
        updateReservationState(conferenceId) {
            repository.deleteReservation(
                conferenceId = ConferenceId(conferenceId),
                reservationId = ReservationId(reservationId),
            )
        }
    }

    fun assignDelegateReservation(conferenceId: String, delegateId: String, reservationId: String): Unit {
        updateReservationState(conferenceId, MutationFeedback.DelegateReservation) {
            repository.assignDelegateReservation(
                conferenceId = ConferenceId(conferenceId),
                delegateId = DelegateId(delegateId),
                reservationId = ReservationId(reservationId),
            )
        }
    }

    fun removeDelegateReservation(conferenceId: String, delegateId: String): Unit {
        updateReservationState(conferenceId, MutationFeedback.DelegateReservation) {
            repository.removeDelegateReservation(
                conferenceId = ConferenceId(conferenceId),
                delegateId = DelegateId(delegateId),
            )
        }
    }

    fun createDelegationReservation(
        conferenceId: String,
        name: String,
        highSchoolCount: Int,
        universityCount: Int,
        delegationId: String?,
    ) = session.mutateConference(
        "Reservation could not be created.",
        "Reservation creation failed",
        conferenceId = conferenceId,
        feedback = MutationFeedback.DelegationReservation,
    ) { id ->
        repository.createReservation(id, name, highSchoolCount, universityCount, delegationId?.let(::DelegationId))
    }

    private fun updateReservationState(
        conferenceId: String,
        feedback: MutationFeedback = MutationFeedback.ReservationManager,
        action: suspend () -> Conference,
    ) = session.mutateConference(
        "Reservation could not be changed.",
        "Reservation update failed",
        conferenceId = conferenceId,
        feedback = feedback,
    ) { action() }

    private fun change(transform: (ReservationPanelState) -> ReservationPanelState) =
        session.changeReservations(transform)
}
