package org.munika.assignment.domain.repository

import org.munika.assignment.domain.model.AnswerIssueResolutionId
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.QuestionConfiguration
import org.munika.assignment.domain.model.QuestionId

/** Persists organizer question configuration and answer issue acknowledgements. */
interface QuestionRepository {
    /**
     * Updates organizer-managed handling for one imported MyMUN question.
     *
     * Implementations must preserve the imported question text and answers. Only local
     * configuration such as role, handling, visibility, label, rules, and typed mappings changes.
     */
    suspend fun updateQuestionConfiguration(
        conferenceId: ConferenceId,
        configuration: QuestionConfiguration,
    ): Conference

    /**
     * Updates every given question's configuration in one transaction and reorders them by their
     * display order.
     *
     * Implementations must apply all configurations and the reorder atomically, so a mid-batch
     * failure leaves no partially-saved configuration.
     */
    suspend fun updateQuestionConfigurations(
        conferenceId: ConferenceId,
        configurations: List<QuestionConfiguration>,
    ): Conference

    /**
     * Replaces the display order for imported questions in one conference.
     *
     * The provided list must contain every question in that conference exactly once.
     */
    suspend fun reorderQuestionConfigurations(
        conferenceId: ConferenceId,
        questionIdsInDisplayOrder: List<QuestionId>,
    ): Conference

    /**
     * Marks one currently derived delegate answer or delegate-level issue as resolved.
     *
     * Passing `null` for [questionId] resolves a delegate-level issue. Blank justification is
     * stored as absent text.
     */
    suspend fun resolveAnswerIssue(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        questionId: QuestionId?,
        issueKey: String,
        justification: String?,
    ): Conference

    /**
     * Updates the organizer justification on an existing resolved answer or delegate-level issue.
     */
    suspend fun updateAnswerIssueResolutionJustification(
        conferenceId: ConferenceId,
        resolutionId: AnswerIssueResolutionId,
        justification: String?,
    ): Conference

    /**
     * Reopens a previously resolved answer or delegate-level issue by deleting its resolution row.
     */
    suspend fun unresolveAnswerIssue(conferenceId: ConferenceId, resolutionId: AnswerIssueResolutionId): Conference
}
