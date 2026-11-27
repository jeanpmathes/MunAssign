package org.munika.assignment.ui.viewmodel

import kotlinx.coroutines.CancellationException
import org.munika.assignment.domain.model.CommitteeId
import org.munika.assignment.domain.model.CommitteeMode
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.PaymentTier
import org.munika.assignment.domain.model.PositionId
import org.munika.assignment.domain.model.SlotId
import org.munika.assignment.domain.repository.AssignmentRepository

internal class AssignmentBoardController(
    private val session: ConferenceSession,
    private val repository: AssignmentRepository,
) {
    fun clearBoardActionError() = session.reportWorkspaceError(null)

    fun navigateToBoardPosition(committeeId: String, positionId: String) = session.changeBoard {
        it.copy(boardScrollRequest = BoardScrollRequest(committeeId, positionId))
    }

    fun setCommitteeSlotsPerPosition(committeeId: String, slotsPerPosition: Int) {
        if (slotsPerPosition < 1) {
            session.reportWorkspaceError("Committee slot count must be at least 1.")
            return
        }
        session.mutateConference("Slot count could not be changed.", "Slot count update failed") { conferenceId ->
            repository.setCommitteeSlotsPerPosition(conferenceId, CommitteeId(committeeId), slotsPerPosition)
        }
    }

    fun setCommitteeMode(committeeId: String, mode: CommitteeMode) = session.mutateConference(
        "Committee mode could not be changed.",
        "Committee mode update failed",
    ) { conferenceId ->
        repository.setCommitteeMode(conferenceId, CommitteeId(committeeId), mode)
    }

    fun setCommitteePaymentTier(committeeId: String, paymentTier: PaymentTier) = session.mutateConference(
        "Committee payment tier could not be changed.",
        "Committee payment tier update failed",
    ) { conferenceId ->
        repository.setCommitteePaymentTier(
            conferenceId,
            CommitteeId(committeeId),
            paymentTier,
        )
    }

    fun setPositionMappedCommittee(positionId: String, mappedCommitteeId: String?) = session.mutateConference(
        "Linked committee could not be changed.",
        "Linked committee update failed",
    ) { conferenceId ->
        repository.setPositionMappedCommittee(
            conferenceId,
            PositionId(positionId),
            mappedCommitteeId?.let(::CommitteeId),
        )
    }

    fun assignDelegateToSlot(slotId: String, delegateId: String, moveExistingPending: Boolean) = session.mutateConference(
        "Assignment could not be changed.",
        "Assignment update failed",
    ) { conferenceId ->
        repository.assignDelegateToSlot(
            conferenceId = conferenceId,
            slotId = SlotId(slotId),
            delegateId = DelegateId(delegateId),
            moveExistingPending = moveExistingPending,
        )
    }

    fun setPositionPendingAssignments(positionId: String, delegateIds: List<String>) = session.mutateConference(
        "Position assignments could not be changed.",
        "Position assignment update failed",
    ) { conferenceId ->
        repository.setPositionPendingAssignments(
            conferenceId = conferenceId,
            positionId = PositionId(positionId),
            selectedDelegateIds = delegateIds.map(::DelegateId),
        )
    }

    fun clearPendingSlot(slotId: String) = session.mutateConference(
        "Pending assignment could not be cleared.",
        "Assignment clear failed",
    ) { conferenceId ->
        repository.clearPendingSlot(conferenceId, SlotId(slotId))
    }

    fun swapPendingAssignments(swap: PendingAssignmentSwapUiState) {
        val id = session.state.value.selectedConferenceId ?: return
        if (session.state.value.loading) return
        session.submit {
            reportMutationError(id, MutationFeedback.Workspace, null)
            try {
                val conference = repository.swapPendingAssignments(
                    conferenceId = ConferenceId(id),
                    sourceSlotId = SlotId(swap.sourceSlotId),
                    targetSlotId = SlotId(swap.targetSlotId),
                    expectedSourceDelegateId = DelegateId(swap.sourceDelegateId),
                    expectedTargetDelegateId = DelegateId(swap.targetDelegateId),
                )
                publishSwapResult(id, conference, null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val refreshed = try {
                    reloadConference(id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                publishSwapResult(
                    id,
                    refreshed,
                    "Swap could not be applied. Review the current assignments again: " +
                        (failure.message ?: failure::class.simpleName.orEmpty()),
                )
            }
        }
    }
}
