package org.munika.assignment.ui.viewmodel

import org.munika.assignment.domain.model.AnswerIssueResolutionId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.QuestionConfiguration
import org.munika.assignment.domain.model.QuestionId
import org.munika.assignment.domain.repository.QuestionRepository

internal class QuestionController(
    private val session: ConferenceSession,
    private val repository: QuestionRepository,
) {
    fun openNoticeManager() = setNoticeManager(open = true)

    fun openDelegateNoticeManager(delegateId: String) = setNoticeManager(open = true, delegateId = delegateId)

    fun closeNoticeManager() = setNoticeManager(open = false)

    private fun setNoticeManager(open: Boolean, delegateId: String? = null) = session.changeQuestions {
        it.copy(noticeManagerOpen = open, noticeManagerDelegateId = delegateId)
    }

    fun openQuestionConfiguration() = setQuestionConfigurationOpen(true)

    fun closeQuestionConfiguration() = setQuestionConfigurationOpen(false)

    private fun setQuestionConfigurationOpen(open: Boolean) = session.changeQuestions {
        it.copy(questionConfigurationOpen = open, questionConfigurationError = null)
    }

    fun resolveAnswerIssue(
        delegateId: String,
        questionId: String?,
        issueKey: String,
        justification: String?,
    ) = session.mutateConference("Issue could not be resolved.", "Issue could not be resolved") { conferenceId ->
        repository.resolveAnswerIssue(
            conferenceId = conferenceId,
            delegateId = DelegateId(delegateId),
            questionId = questionId?.let(::QuestionId),
            issueKey = issueKey,
            justification = justification,
        )
    }

    fun updateAnswerIssueResolutionJustification(resolutionId: String, justification: String?) = session.mutateConference(
        "Issue justification could not be updated.",
        "Issue justification could not be updated",
    ) { conferenceId ->
        repository.updateAnswerIssueResolutionJustification(
            conferenceId = conferenceId,
            resolutionId = AnswerIssueResolutionId(resolutionId),
            justification = justification,
        )
    }

    fun unresolveAnswerIssue(resolutionId: String) = session.mutateConference(
        "Issue could not be reopened.",
        "Issue could not be reopened",
    ) { conferenceId ->
        repository.unresolveAnswerIssue(conferenceId, AnswerIssueResolutionId(resolutionId))
    }

    fun updateQuestionConfigurations(configurations: List<QuestionConfiguration>) = session.mutateConference(
        "Question configuration could not be saved.",
        "Question configuration update failed",
        feedback = MutationFeedback.QuestionConfiguration,
    ) { conferenceId ->
        repository.updateQuestionConfigurations(conferenceId, configurations)
    }
}
