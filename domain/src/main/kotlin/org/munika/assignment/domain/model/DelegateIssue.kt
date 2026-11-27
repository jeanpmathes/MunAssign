package org.munika.assignment.domain.model

import java.time.LocalDate

/** A currently applicable issue and its saved acknowledgement, if the rule allows acknowledgement. */
data class DelegateIssue(
    val source: Source,
    val issue: AnswerIssue,
    val resolution: AnswerIssueResolution?,
    val action: Action,
) {
    val questionId: QuestionId?
        get() = (source as? Source.Answer)?.answer?.question?.id

    /** Identifies the rule or answer that raised the issue. */
    sealed interface Source {
        data class Answer(val answer: QuestionAnswer) : Source
        data object Profile : Source
        data object SchoolAssignment : Source
        data object UnpaidAssignment : Source
        data object PaymentTier : Source
    }

    /** The organizer action that can address an open issue. */
    enum class Action {
        Acknowledge,
        AssignPaymentTier,
    }
}

/** Applies each rule once and attaches acknowledgements in their original delegate or question scope. */
fun Delegate.issueInventory(today: LocalDate = LocalDate.now()): Sequence<DelegateIssue> = sequence {
    for (answer in answers) {
        val source = DelegateIssue.Source.Answer(answer)
        for (issue in answer.issues) yield(issueEntry(source, issue))
    }
    for (issue in profileIssues(today)) yield(issueEntry(DelegateIssue.Source.Profile, issue))
    for (issue in schoolAssignmentIssues()) yield(issueEntry(DelegateIssue.Source.SchoolAssignment, issue))
    for (issue in unpaidAssignmentIssues()) yield(issueEntry(DelegateIssue.Source.UnpaidAssignment, issue))
    for (issue in paymentTierIssues()) yield(issueEntry(DelegateIssue.Source.PaymentTier, issue))
}

/** Counts all currently open delegate issues without building the issue manager's display rows. */
fun Conference.openIssueCounts(today: LocalDate = LocalDate.now()): OpenIssueCounts =
    delegates.asSequence().flatMap { it.issueInventory(today) }.countOpenIssues()

internal fun Sequence<DelegateIssue>.countOpenIssues(): OpenIssueCounts {
    var warnings = 0
    var notices = 0
    for (entry in this) {
        if (entry.resolution != null) continue
        when (entry.issue.severity) {
            AnswerIssueSeverity.Warning -> warnings++
            AnswerIssueSeverity.Notice -> notices++
        }
    }
    return OpenIssueCounts(warnings, notices)
}

private fun Delegate.issueEntry(source: DelegateIssue.Source, issue: AnswerIssue): DelegateIssue {
    val questionId = (source as? DelegateIssue.Source.Answer)?.answer?.question?.id
    val action = if (source == DelegateIssue.Source.PaymentTier && issue.key == Delegate.PaymentTierMissingIssueKey) {
        DelegateIssue.Action.AssignPaymentTier
    } else {
        DelegateIssue.Action.Acknowledge
    }
    val resolution = if (action == DelegateIssue.Action.Acknowledge) resolutionFor(questionId, issue) else null
    return DelegateIssue(source, issue, resolution, action)
}
