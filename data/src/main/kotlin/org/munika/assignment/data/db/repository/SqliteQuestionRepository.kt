package org.munika.assignment.data.db.repository

import java.time.Instant
import java.util.UUID
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.tables.AnswerIssueResolutionTable
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.data.db.tables.DelegateQuestionRuleTable
import org.munika.assignment.data.db.tables.DelegateQuestionTable
import org.munika.assignment.data.db.tables.HighSchoolerAnswerMappingTable
import org.munika.assignment.data.db.tables.LanguageLevelAnswerMappingTable
import org.munika.assignment.data.db.tables.MunExperienceAnswerMappingTable
import org.munika.assignment.domain.model.AnswerIssueResolutionId
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.DelegateIssue
import org.munika.assignment.domain.model.HighSchoolerAnswerMapping
import org.munika.assignment.domain.model.LanguageLevelAnswerMapping
import org.munika.assignment.domain.model.MinimumSentenceCount
import org.munika.assignment.domain.model.MinimumTextLength
import org.munika.assignment.domain.model.MunExperienceAnswerMapping
import org.munika.assignment.domain.model.NoticeWhenAffirmative
import org.munika.assignment.domain.model.NoticeWhenNonBlank
import org.munika.assignment.domain.model.QuestionConfiguration
import org.munika.assignment.domain.model.QuestionId
import org.munika.assignment.domain.model.RequiredAnswer
import org.munika.assignment.domain.model.StandardQuestionRoles
import org.munika.assignment.domain.model.issueInventory
import org.munika.assignment.domain.model.normalizeAnswer
import org.munika.assignment.domain.repository.QuestionRepository

internal class SqliteQuestionRepository(
    private val database: ConferenceDatabase,
) : QuestionRepository {
    override suspend fun updateQuestionConfiguration(
        conferenceId: ConferenceId,
        configuration: QuestionConfiguration,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        applyQuestionConfiguration(conferenceId, configuration)
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    /**
     * Updates every given question's configuration and their shared display order in one
     * transaction, so a mid-batch failure leaves no partially-saved configuration.
     */
    override suspend fun updateQuestionConfigurations(
        conferenceId: ConferenceId,
        configurations: List<QuestionConfiguration>,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        configurations.forEach { configuration -> applyQuestionConfiguration(conferenceId, configuration) }
        reorderQuestionConfigurationsInTransaction(
            conferenceId,
            configurations.sortedBy { it.displayOrder }.map { it.questionId.value },
        )
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun reorderQuestionConfigurations(
        conferenceId: ConferenceId,
        questionIdsInDisplayOrder: List<QuestionId>,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val questionIdsInDisplayOrder = questionIdsInDisplayOrder.map { it.value }
        reorderQuestionConfigurationsInTransaction(conferenceId, questionIdsInDisplayOrder)
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun resolveAnswerIssue(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        questionId: QuestionId?,
        issueKey: String,
        justification: String?,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val delegateId = delegateId.value
        val questionId = questionId?.value
        val conference = loadConferenceGraph(conferenceId)
        val delegate = requireNotNull(conference.delegates.firstOrNull { it.id.value == delegateId }) {
            "Delegate $delegateId does not belong to conference $conferenceId."
        }
        val currentIssue = delegate.issueInventory().firstOrNull { entry ->
            entry.questionId?.value == questionId &&
                entry.issue.key == issueKey &&
                entry.action == DelegateIssue.Action.Acknowledge
        }?.issue
        requireNotNull(currentIssue) { "Issue is no longer present for this delegate." }

        val trimmedJustification = justification?.trim()?.takeIf { it.isNotBlank() }
        val now = Instant.now().toEpochMilli()
        val existing = AnswerIssueResolutionTable.selectAll().where {
            (AnswerIssueResolutionTable.conferenceId eq conferenceId) and
                (AnswerIssueResolutionTable.delegateId eq delegateId) and
                (AnswerIssueResolutionTable.issueKey eq issueKey)
        }.firstOrNull { row -> row[AnswerIssueResolutionTable.questionId] == questionId }

        if (existing == null) {
            AnswerIssueResolutionTable.insert {
                it[id] = UUID.randomUUID().toString()
                it[AnswerIssueResolutionTable.conferenceId] = conferenceId
                it[AnswerIssueResolutionTable.delegateId] = delegateId
                it[AnswerIssueResolutionTable.questionId] = questionId
                it[AnswerIssueResolutionTable.issueKey] = issueKey
                it[issueMessage] = currentIssue.message
                it[severity] = currentIssue.severity.name
                it[AnswerIssueResolutionTable.justification] = trimmedJustification
                it[resolvedAtEpochMillis] = now
            }
        } else {
            AnswerIssueResolutionTable.update({ AnswerIssueResolutionTable.id eq existing[AnswerIssueResolutionTable.id] }) {
                it[issueMessage] = currentIssue.message
                it[severity] = currentIssue.severity.name
                it[AnswerIssueResolutionTable.justification] = trimmedJustification
                it[resolvedAtEpochMillis] = now
            }
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun updateAnswerIssueResolutionJustification(
        conferenceId: ConferenceId,
        resolutionId: AnswerIssueResolutionId,
        justification: String?,
    ): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val resolutionId = resolutionId.value
        requireAnswerIssueResolutionInConference(conferenceId, resolutionId)
        val trimmedJustification = justification?.trim()?.takeIf { it.isNotBlank() }
        val now = Instant.now().toEpochMilli()
        AnswerIssueResolutionTable.update({ AnswerIssueResolutionTable.id eq resolutionId }) {
            it[AnswerIssueResolutionTable.justification] = trimmedJustification
            it[resolvedAtEpochMillis] = now
        }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = now
        }
        loadConferenceGraph(conferenceId)
    }

    override suspend fun unresolveAnswerIssue(conferenceId: ConferenceId, resolutionId: AnswerIssueResolutionId): Conference = database.inTransaction {
        val conferenceId = conferenceId.value
        val resolutionId = resolutionId.value
        requireAnswerIssueResolutionInConference(conferenceId, resolutionId)
        AnswerIssueResolutionTable.deleteWhere { id eq resolutionId }
        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[updatedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        loadConferenceGraph(conferenceId)
    }

    private fun applyQuestionConfiguration(conferenceId: String, configuration: QuestionConfiguration) {
        val questionId = configuration.questionId.value
        val question = requireNotNull(
            DelegateQuestionTable.selectAll()
                .where { (DelegateQuestionTable.id eq questionId) and (DelegateQuestionTable.conferenceId eq conferenceId) }
                .singleOrNull(),
        ) { "Question $questionId does not belong to conference $conferenceId." }
        require(question[DelegateQuestionTable.questionText] == configuration.questionText) {
            "Imported question text is controlled by MyMUN updates."
        }

        DelegateQuestionTable.update({ DelegateQuestionTable.id eq questionId }) {
            it[roleId] = configuration.role?.id
            it[handlingTypeId] = configuration.handling.id
            it[visibleInDelegateDetail] = configuration.role == null && configuration.visibleInDelegateDetail
            it[visibleInVersusView] = configuration.visibleInVersusView
            it[organizerLabel] = configuration.organizerLabel?.trim()?.takeIf(String::isNotBlank)
            it[displayOrder] = configuration.displayOrder
        }
        replaceQuestionRules(questionId, configuration)
        when (configuration.role) {
            StandardQuestionRoles.ExperienceLevel -> replaceMunExperienceMappings(questionId, configuration.mappings.munExperience)
            StandardQuestionRoles.HighSchoolerStatus -> replaceHighSchoolerMappings(questionId, configuration.mappings.highSchooler)
            StandardQuestionRoles.LanguageLevel -> replaceLanguageLevelMappings(questionId, configuration.mappings.languageLevel)
            null -> Unit
        }
    }

    private fun reorderQuestionConfigurationsInTransaction(conferenceId: String, questionIdsInDisplayOrder: List<String>) {
        val knownIds = DelegateQuestionTable.selectAll()
            .where { DelegateQuestionTable.conferenceId eq conferenceId }
            .map { it[DelegateQuestionTable.id] }
            .toSet()
        require(questionIdsInDisplayOrder.toSet() == knownIds && questionIdsInDisplayOrder.size == knownIds.size) {
            "Question reorder must include every known question exactly once."
        }
        questionIdsInDisplayOrder.forEachIndexed { index, questionId ->
            DelegateQuestionTable.update({ DelegateQuestionTable.id eq questionId }) {
                it[displayOrder] = index
            }
        }
    }

    private fun requireAnswerIssueResolutionInConference(conferenceId: String, resolutionId: String): ResultRow =
        requireNotNull(
            AnswerIssueResolutionTable.selectAll()
                .where { (AnswerIssueResolutionTable.id eq resolutionId) and (AnswerIssueResolutionTable.conferenceId eq conferenceId) }
                .singleOrNull(),
        ) { "Issue resolution $resolutionId does not belong to conference $conferenceId." }

    private fun replaceQuestionRules(questionId: String, configuration: QuestionConfiguration) {
        DelegateQuestionRuleTable.deleteWhere { DelegateQuestionRuleTable.questionId eq questionId }
        configuration.rules.forEach { rule ->
            DelegateQuestionRuleTable.insert {
                it[id] = UUID.randomUUID().toString()
                it[DelegateQuestionRuleTable.questionId] = questionId
                when (rule) {
                    is MinimumSentenceCount -> {
                        it[ruleTypeId] = "minimum_sentence_count"
                        it[intParameter] = rule.count
                        it[textParameter] = null
                    }
                    is MinimumTextLength -> {
                        it[ruleTypeId] = "minimum_text_length"
                        it[intParameter] = rule.length
                        it[textParameter] = null
                    }
                    is NoticeWhenNonBlank -> {
                        it[ruleTypeId] = "notice_when_non_blank"
                        it[intParameter] = null
                        it[textParameter] = rule.message
                    }
                    is NoticeWhenAffirmative -> {
                        it[ruleTypeId] = "notice_when_affirmative"
                        it[intParameter] = null
                        it[textParameter] = rule.message
                    }
                    is RequiredAnswer -> {
                        it[ruleTypeId] = "required_answer"
                        it[intParameter] = null
                        it[textParameter] = rule.message
                    }
                }
            }
        }
    }

    private fun replaceMunExperienceMappings(questionId: String, mappings: List<MunExperienceAnswerMapping>) {
        MunExperienceAnswerMappingTable.deleteWhere { MunExperienceAnswerMappingTable.questionId eq questionId }
        mappings.forEach { mapping ->
            MunExperienceAnswerMappingTable.insert {
                it[id] = UUID.randomUUID().toString()
                it[MunExperienceAnswerMappingTable.questionId] = questionId
                it[rawValue] = mapping.rawValue.trim()
                it[normalizedRawValue] = normalizeAnswer(mapping.rawValue)
                it[mappedValue] = mapping.value.name
            }
        }
    }

    private fun replaceHighSchoolerMappings(questionId: String, mappings: List<HighSchoolerAnswerMapping>) {
        HighSchoolerAnswerMappingTable.deleteWhere { HighSchoolerAnswerMappingTable.questionId eq questionId }
        mappings.forEach { mapping ->
            HighSchoolerAnswerMappingTable.insert {
                it[id] = UUID.randomUUID().toString()
                it[HighSchoolerAnswerMappingTable.questionId] = questionId
                it[rawValue] = mapping.rawValue.trim()
                it[normalizedRawValue] = normalizeAnswer(mapping.rawValue)
                it[mappedValue] = mapping.value.name
            }
        }
    }

    private fun replaceLanguageLevelMappings(questionId: String, mappings: List<LanguageLevelAnswerMapping>) {
        LanguageLevelAnswerMappingTable.deleteWhere { LanguageLevelAnswerMappingTable.questionId eq questionId }
        mappings.forEach { mapping ->
            LanguageLevelAnswerMappingTable.insert {
                it[id] = UUID.randomUUID().toString()
                it[LanguageLevelAnswerMappingTable.questionId] = questionId
                it[rawValue] = mapping.rawValue.trim()
                it[normalizedRawValue] = normalizeAnswer(mapping.rawValue)
                it[mappedValue] = mapping.value.name
            }
        }
    }
}
