package org.munika.assignment.ui.viewmodel

import org.munika.assignment.domain.model.DelegateCommentId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.PaymentTier
import org.munika.assignment.domain.repository.DelegateRepository

internal class DelegateController(
    private val session: ConferenceSession,
    private val repository: DelegateRepository,
) {
    fun openDelegateDetail(delegateId: String) = selectDelegate(delegateId)

    fun closeDelegateDetail() = selectDelegate(null)

    private fun selectDelegate(delegateId: String?) = session.selectDelegate(delegateId)

    fun openDelegateList() = setDelegateListOpen(true)

    fun closeDelegateList() = setDelegateListOpen(false)

    private fun setDelegateListOpen(open: Boolean) = session.changeDelegates {
        it.copy(delegateListOpen = open)
    }

    fun updateDelegateListControls(controls: DelegateListControlsUiState) = session.changeDelegates {
        it.copy(delegateListControls = controls)
    }

    fun applyDelegateListPreset(preset: DelegateListPreset) = session.changeDelegates {
        it.copy(delegateListControls = it.delegateListControls.applyPreset(preset))
    }

    fun setDelegatePaymentTier(delegateId: String, paymentTier: PaymentTier) = session.mutateConference(
        "Delegate payment tier could not be changed.",
        "Delegate payment tier update failed",
    ) { conferenceId ->
        repository.setDelegatePaymentTier(
            conferenceId,
            DelegateId(delegateId),
            paymentTier,
        )
    }

    fun deactivateDelegate(delegateId: String) = session.mutateConference(
        "Delegate could not be deactivated.",
        "Delegate update failed",
    ) { conferenceId ->
        repository.deactivateDelegate(conferenceId, DelegateId(delegateId))
    }

    fun reactivateDelegate(delegateId: String) = session.mutateConference(
        "Delegate could not be reactivated.",
        "Delegate update failed",
    ) { conferenceId ->
        repository.reactivateDelegate(conferenceId, DelegateId(delegateId))
    }

    fun addDelegateComment(delegateId: String, body: String) = session.mutateConference(
        "Comment could not be added.",
        "Comment could not be added",
    ) { conferenceId ->
        repository.addDelegateComment(conferenceId, DelegateId(delegateId), body)
    }

    fun updateDelegateComment(commentId: String, body: String) = session.mutateConference(
        "Comment could not be updated.",
        "Comment could not be updated",
    ) { conferenceId ->
        repository.updateDelegateComment(conferenceId, DelegateCommentId(commentId), body)
    }

    fun deleteDelegateComment(commentId: String) = session.mutateConference(
        "Comment could not be removed.",
        "Comment could not be removed",
    ) { conferenceId ->
        repository.deleteDelegateComment(conferenceId, DelegateCommentId(commentId))
    }
}
