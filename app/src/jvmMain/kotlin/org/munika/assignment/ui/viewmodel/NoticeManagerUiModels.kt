package org.munika.assignment.ui.viewmodel

import org.munika.assignment.domain.model.AnswerIssueSeverity
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.Delegate
import org.munika.assignment.domain.model.DelegateIssue
import org.munika.assignment.domain.model.issueInventory

data class IssueManagerUiState(
    val openWarningCount: Int,
    val openNoticeCount: Int,
    val issues: List<IssueUiState>,
    val filteredDelegateName: String? = null,
) {
    val notices: List<IssueUiState>
        get() = issues
}

typealias NoticeManagerUiState = IssueManagerUiState

data class IssueUiState(
    val delegateId: String,
    val delegateName: String,
    val delegateIsHighSchooler: Boolean,
    val questionId: String?,
    val resolutionId: String?,
    val validationLabel: String,
    val questionText: String?,
    val answerText: String?,
    val reasonText: String,
    val justificationText: String?,
    val issueKey: String,
    val severity: String,
    val isWarning: Boolean,
    val resolved: Boolean,
    val canResolve: Boolean,
    val canAssignPaymentTier: Boolean,
) {
    val questionLabel: String
        get() = questionText ?: validationLabel
    val answer: String
        get() = answerText.orEmpty()
    val message: String
        get() = reasonText
    val justification: String?
        get() = justificationText
}

typealias NoticeUiState = IssueUiState

fun Conference.toIssueManagerUiState(delegateId: String? = null): IssueManagerUiState {
    val filteredDelegate = delegateId?.let { id ->
        delegates.firstOrNull { delegate -> delegate.id.value == id }
    }
    val issues = delegates
        .filter { delegate -> delegateId == null || delegate.id.value == delegateId }
        .flatMap { delegate -> delegate.issueRows() }
        .sortedWith(
            compareBy<IssueUiState> { it.resolved }
                .thenByDescending { it.isWarning }
                .thenBy { it.delegateName }
                .thenBy { it.validationLabel }
                .thenBy { it.questionText },
        )
    return IssueManagerUiState(
        openWarningCount = issues.count { issue -> !issue.resolved && issue.isWarning },
        openNoticeCount = issues.count { issue -> !issue.resolved && !issue.isWarning },
        issues = issues,
        filteredDelegateName = filteredDelegate?.displayName,
    )
}

fun Conference.toNoticeManagerUiState(delegateId: String? = null): IssueManagerUiState =
    toIssueManagerUiState(delegateId)

private fun Delegate.issueRows(): Sequence<IssueUiState> =
    issueInventory().map { entry ->
        val answer = (entry.source as? DelegateIssue.Source.Answer)?.answer
        val validationLabel = when (entry.source) {
            is DelegateIssue.Source.Answer -> "Question validation"
            DelegateIssue.Source.Profile -> "Profile validation"
            DelegateIssue.Source.SchoolAssignment, DelegateIssue.Source.UnpaidAssignment -> "Assignment validation"
            DelegateIssue.Source.PaymentTier -> "Payment tier"
        }
        IssueUiState(
            delegateId = id.value,
            delegateName = displayName,
            delegateIsHighSchooler = isHighSchooler,
            questionId = entry.questionId?.value,
            resolutionId = entry.resolution?.id?.value,
            validationLabel = validationLabel,
            questionText = answer?.question?.displayLabel,
            answerText = answer?.let { it.rawAnswer?.takeIf(String::isNotBlank) ?: "No answer" },
            issueKey = entry.issue.key,
            reasonText = entry.issue.message,
            severity = entry.issue.severity.name,
            isWarning = entry.issue.severity == AnswerIssueSeverity.Warning,
            resolved = entry.resolution != null,
            justificationText = entry.resolution?.justification,
            canResolve = entry.resolution == null && entry.action == DelegateIssue.Action.Acknowledge,
            canAssignPaymentTier = entry.action == DelegateIssue.Action.AssignPaymentTier,
        )
    }
