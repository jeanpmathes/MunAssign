package org.munika.assignment.data.db.repository

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.munika.assignment.data.db.mapper.ConferenceGraphMapper
import org.munika.assignment.data.db.model.AnswerIssueResolutionRow
import org.munika.assignment.data.db.model.CommitteeRow
import org.munika.assignment.data.db.model.ConferenceGraphRows
import org.munika.assignment.data.db.model.ConferenceRow
import org.munika.assignment.data.db.model.DelegateCommentRow
import org.munika.assignment.data.db.model.DelegateQuestionAnswerRow
import org.munika.assignment.data.db.model.DelegateQuestionRow
import org.munika.assignment.data.db.model.DelegateQuestionRuleRow
import org.munika.assignment.data.db.model.DelegateRow
import org.munika.assignment.data.db.model.DelegationRow
import org.munika.assignment.data.db.model.HighSchoolerAnswerMappingRow
import org.munika.assignment.data.db.model.LanguageLevelAnswerMappingRow
import org.munika.assignment.data.db.model.MunExperienceAnswerMappingRow
import org.munika.assignment.data.db.model.MymunUpdateFilenamePartRow
import org.munika.assignment.data.db.model.MymunUpdateFilenameSignatureRow
import org.munika.assignment.data.db.model.PositionRow
import org.munika.assignment.data.db.model.PreferenceCompletionRow
import org.munika.assignment.data.db.model.PreferenceRow
import org.munika.assignment.data.db.model.ReservationDelegateLinkRow
import org.munika.assignment.data.db.model.ReservationRow
import org.munika.assignment.data.db.model.SlotRow
import org.munika.assignment.data.db.tables.AnswerIssueResolutionTable
import org.munika.assignment.data.db.tables.CommitteeTable
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.data.db.tables.DelegateCommentTable
import org.munika.assignment.data.db.tables.DelegateQuestionAnswerTable
import org.munika.assignment.data.db.tables.DelegateQuestionRuleTable
import org.munika.assignment.data.db.tables.DelegateQuestionTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.DelegationTable
import org.munika.assignment.data.db.tables.HighSchoolerAnswerMappingTable
import org.munika.assignment.data.db.tables.LanguageLevelAnswerMappingTable
import org.munika.assignment.data.db.tables.MunExperienceAnswerMappingTable
import org.munika.assignment.data.db.tables.MymunUpdateFilenamePartTable
import org.munika.assignment.data.db.tables.MymunUpdateFilenameSignatureTable
import org.munika.assignment.data.db.tables.MymunUpdateIssueTable
import org.munika.assignment.data.db.tables.MymunUpdateRunTable
import org.munika.assignment.data.db.tables.PositionTable
import org.munika.assignment.data.db.tables.PreferenceCompletionTable
import org.munika.assignment.data.db.tables.PreferenceTable
import org.munika.assignment.data.db.tables.ReservationDelegateLinkTable
import org.munika.assignment.data.db.tables.ReservationTable
import org.munika.assignment.data.db.tables.SlotTable
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.repository.UpdateIssueSeverity

/** Loads the current transaction snapshot and keeps Exposed rows outside the domain. */
internal fun loadConferenceGraph(conferenceId: String): Conference {
    val conferenceRow = ConferenceTable.selectAll().where { ConferenceTable.id eq conferenceId }
        .single().toConferenceRow()
    val positionIds = PositionTable.selectAll().where { PositionTable.conferenceId eq conferenceId }.map { it[PositionTable.id] }
    val delegateIds = DelegateTable.selectAll().where { DelegateTable.conferenceId eq conferenceId }.map { it[DelegateTable.id] }
    val reservationRows = ReservationTable.selectAll()
        .where { ReservationTable.conferenceId eq conferenceId }
        .orderBy(ReservationTable.createdAtEpochMillis to SortOrder.ASC, ReservationTable.id to SortOrder.ASC)
        .map { row -> row.toReservationRow() }
    val reservationIds = reservationRows.map { it.id }
    val questionIds = DelegateQuestionTable.selectAll().where { DelegateQuestionTable.conferenceId eq conferenceId }
        .map { it[DelegateQuestionTable.id] }
    val rows = ConferenceGraphRows(
        conference = conferenceRow,
        committees = CommitteeTable.selectAll().where { CommitteeTable.conferenceId eq conferenceId }.map { row ->
            CommitteeRow(
                id = row[CommitteeTable.id],
                conferenceId = row[CommitteeTable.conferenceId],
                mymunName = row[CommitteeTable.mymunName],
                alias = row[CommitteeTable.alias],
                slotsPerPosition = row[CommitteeTable.slotsPerPosition],
                isHighSchoolCommittee = row[CommitteeTable.isHighSchoolCommittee],
                mode = row[CommitteeTable.mode],
                paymentTier = row[CommitteeTable.paymentTier],
            )
        },
        positions = PositionTable.selectAll().where { PositionTable.conferenceId eq conferenceId }.map { row ->
            PositionRow(
                id = row[PositionTable.id],
                conferenceId = row[PositionTable.conferenceId],
                committeeId = row[PositionTable.committeeId],
                mappedCommitteeId = row[PositionTable.mappedCommitteeId],
                name = row[PositionTable.name],
            )
        },
        slots = if (positionIds.isEmpty()) emptyList() else SlotTable.selectAll().where {
            SlotTable.positionId inList positionIds
        }.map { row ->
            SlotRow(
                id = row[SlotTable.id],
                positionId = row[SlotTable.positionId],
                slotIndex = row[SlotTable.slotIndex],
                assignedDelegateId = row[SlotTable.assignedDelegateId],
                assignmentSource = row[SlotTable.assignmentSource],
                updatedAtEpochMillis = row[SlotTable.updatedAtEpochMillis],
            )
        },
        delegations = DelegationTable.selectAll().where { DelegationTable.conferenceId eq conferenceId }.map { row ->
            DelegationRow(
                id = row[DelegationTable.id],
                conferenceId = row[DelegationTable.conferenceId],
                name = row[DelegationTable.name],
                country = row[DelegationTable.country],
                expectedDelegateCount = row[DelegationTable.expectedDelegateCount],
                currentDelegateCountFromMymun = row[DelegationTable.currentDelegateCountFromMymun],
                isHighSchoolDelegation = row[DelegationTable.isHighSchoolDelegation],
                needsReview = row[DelegationTable.needsReview],
                headDelegateId = row[DelegationTable.headDelegateId],
            )
        },
        delegates = DelegateTable.selectAll().where { DelegateTable.conferenceId eq conferenceId }.map { row ->
            DelegateRow(
                id = row[DelegateTable.id],
                conferenceId = row[DelegateTable.conferenceId],
                delegationId = row[DelegateTable.delegationId],
                firstName = row[DelegateTable.firstName],
                lastName = row[DelegateTable.lastName],
                email = row[DelegateTable.email],
                country = row[DelegateTable.country],
                city = row[DelegateTable.city],
                streetAddress = row[DelegateTable.streetAddress],
                zipCode = row[DelegateTable.zipCode],
                diet = row[DelegateTable.diet],
                phone = row[DelegateTable.phone],
                nationality = row[DelegateTable.nationality],
                dateOfBirth = row[DelegateTable.dateOfBirth],
                delegationNameFromMymun = row[DelegateTable.delegationNameFromMymun],
                applicationStatus = row[DelegateTable.applicationStatus],
                paymentStatus = row[DelegateTable.paymentStatus],
                paymentTier = row[DelegateTable.paymentTier],
                active = row[DelegateTable.active],
                isHeadDelegate = row[DelegateTable.isHeadDelegate],
                createdAtFromMymunEpochMillis = row[DelegateTable.createdAtFromMymunEpochMillis],
                submittedAtEpochMillis = row[DelegateTable.submittedAtEpochMillis],
            )
        },
        reservations = reservationRows,
        reservationLinks = if (reservationIds.isEmpty()) emptyList() else ReservationDelegateLinkTable.selectAll().where {
            ReservationDelegateLinkTable.reservationId inList reservationIds
        }.orderBy(
            ReservationDelegateLinkTable.createdAtEpochMillis to SortOrder.ASC,
        ).map { row -> row.toReservationDelegateLinkRow() },
        preferences = if (delegateIds.isEmpty()) emptyList() else PreferenceTable.selectAll().where {
            PreferenceTable.delegateId inList delegateIds
        }.map { row ->
            PreferenceRow(
                id = row[PreferenceTable.id],
                delegateId = row[PreferenceTable.delegateId],
                positionId = row[PreferenceTable.positionId],
                rank = row[PreferenceTable.rank],
                rawPreferenceText = row[PreferenceTable.rawPreferenceText],
            )
        },
        comments = if (delegateIds.isEmpty()) emptyList() else DelegateCommentTable.selectAll().where {
            DelegateCommentTable.delegateId inList delegateIds
        }.map { row ->
            DelegateCommentRow(
                id = row[DelegateCommentTable.id],
                delegateId = row[DelegateCommentTable.delegateId],
                body = row[DelegateCommentTable.body],
                createdAtEpochMillis = row[DelegateCommentTable.createdAtEpochMillis],
                updatedAtEpochMillis = row[DelegateCommentTable.updatedAtEpochMillis],
            )
        },
        questions = DelegateQuestionTable.selectAll().where { DelegateQuestionTable.conferenceId eq conferenceId }.map { row ->
            DelegateQuestionRow(
                id = row[DelegateQuestionTable.id],
                conferenceId = row[DelegateQuestionTable.conferenceId],
                questionText = row[DelegateQuestionTable.questionText],
                roleId = row[DelegateQuestionTable.roleId],
                handlingTypeId = row[DelegateQuestionTable.handlingTypeId],
                visibleInDelegateDetail = row[DelegateQuestionTable.visibleInDelegateDetail],
                organizerLabel = row[DelegateQuestionTable.organizerLabel],
                displayOrder = row[DelegateQuestionTable.displayOrder],
                visibleInVersusView = row[DelegateQuestionTable.visibleInVersusView],
            )
        },
        questionRules = if (questionIds.isEmpty()) emptyList() else DelegateQuestionRuleTable.selectAll().where {
            DelegateQuestionRuleTable.questionId inList questionIds
        }.map { row ->
            DelegateQuestionRuleRow(
                id = row[DelegateQuestionRuleTable.id],
                questionId = row[DelegateQuestionRuleTable.questionId],
                ruleTypeId = row[DelegateQuestionRuleTable.ruleTypeId],
                intParameter = row[DelegateQuestionRuleTable.intParameter],
                textParameter = row[DelegateQuestionRuleTable.textParameter],
            )
        },
        munExperienceMappings = if (questionIds.isEmpty()) emptyList() else MunExperienceAnswerMappingTable.selectAll().where {
            MunExperienceAnswerMappingTable.questionId inList questionIds
        }.map { row ->
            MunExperienceAnswerMappingRow(
                id = row[MunExperienceAnswerMappingTable.id],
                questionId = row[MunExperienceAnswerMappingTable.questionId],
                rawValue = row[MunExperienceAnswerMappingTable.rawValue],
                mappedValue = row[MunExperienceAnswerMappingTable.mappedValue],
            )
        },
        highSchoolerMappings = if (questionIds.isEmpty()) emptyList() else HighSchoolerAnswerMappingTable.selectAll().where {
            HighSchoolerAnswerMappingTable.questionId inList questionIds
        }.map { row ->
            HighSchoolerAnswerMappingRow(
                id = row[HighSchoolerAnswerMappingTable.id],
                questionId = row[HighSchoolerAnswerMappingTable.questionId],
                rawValue = row[HighSchoolerAnswerMappingTable.rawValue],
                mappedValue = row[HighSchoolerAnswerMappingTable.mappedValue],
            )
        },
        languageLevelMappings = if (questionIds.isEmpty()) emptyList() else LanguageLevelAnswerMappingTable.selectAll().where {
            LanguageLevelAnswerMappingTable.questionId inList questionIds
        }.map { row ->
            LanguageLevelAnswerMappingRow(
                id = row[LanguageLevelAnswerMappingTable.id],
                questionId = row[LanguageLevelAnswerMappingTable.questionId],
                rawValue = row[LanguageLevelAnswerMappingTable.rawValue],
                mappedValue = row[LanguageLevelAnswerMappingTable.mappedValue],
            )
        },
        answers = if (delegateIds.isEmpty()) emptyList() else DelegateQuestionAnswerTable.selectAll().where {
            DelegateQuestionAnswerTable.delegateId inList delegateIds
        }.map { row ->
            DelegateQuestionAnswerRow(
                id = row[DelegateQuestionAnswerTable.id],
                delegateId = row[DelegateQuestionAnswerTable.delegateId],
                questionId = row[DelegateQuestionAnswerTable.questionId],
                answer = row[DelegateQuestionAnswerTable.answer],
            )
        },
        issueResolutions = AnswerIssueResolutionTable.selectAll().where {
            AnswerIssueResolutionTable.conferenceId eq conferenceId
        }.map { row ->
            AnswerIssueResolutionRow(
                id = row[AnswerIssueResolutionTable.id],
                conferenceId = row[AnswerIssueResolutionTable.conferenceId],
                delegateId = row[AnswerIssueResolutionTable.delegateId],
                questionId = row[AnswerIssueResolutionTable.questionId],
                issueKey = row[AnswerIssueResolutionTable.issueKey],
                issueMessage = row[AnswerIssueResolutionTable.issueMessage],
                severity = row[AnswerIssueResolutionTable.severity],
                justification = row[AnswerIssueResolutionTable.justification],
                resolvedAtEpochMillis = row[AnswerIssueResolutionTable.resolvedAtEpochMillis],
            )
        },
        preferenceCompletions = if (delegateIds.isEmpty()) emptyList() else PreferenceCompletionTable.selectAll().where {
            PreferenceCompletionTable.delegateId inList delegateIds
        }.map { row ->
            PreferenceCompletionRow(
                id = row[PreferenceCompletionTable.id],
                delegateId = row[PreferenceCompletionTable.delegateId],
                positionId = row[PreferenceCompletionTable.positionId],
                rank = row[PreferenceCompletionTable.rank],
                origin = row[PreferenceCompletionTable.origin],
                emptyAcknowledged = row[PreferenceCompletionTable.emptyAcknowledged],
                baselinePositionId = row[PreferenceCompletionTable.baselinePositionId],
                baselineRawPreferenceText = row[PreferenceCompletionTable.baselineRawPreferenceText],
                detectedRanks = row[PreferenceCompletionTable.detectedRanks],
            )
        },
        mymunUpdateFilenameSignatures = loadMymunUpdateFilenameSignatureRows(conferenceId),
        lastSuccessfulMymunSourceFilename = loadLastSuccessfulMymunSourceFilename(conferenceId),
    )
    return ConferenceGraphMapper.toDomain(rows)
}

private fun loadLastSuccessfulMymunSourceFilename(conferenceId: String): String? =
    MymunUpdateRunTable.selectAll()
        .where { MymunUpdateRunTable.conferenceId eq conferenceId }
        .orderBy(
            MymunUpdateRunTable.completedAtEpochMillis to SortOrder.DESC,
            MymunUpdateRunTable.startedAtEpochMillis to SortOrder.DESC,
        )
        .firstOrNull { run ->
            run[MymunUpdateRunTable.completedAtEpochMillis] != null &&
                MymunUpdateIssueTable.selectAll().where {
                    (MymunUpdateIssueTable.updateRunId eq run[MymunUpdateRunTable.id]) and
                        (MymunUpdateIssueTable.severity eq UpdateIssueSeverity.Error.name)
                }.none()
        }
        ?.get(MymunUpdateRunTable.sourceFilename)

internal fun loadMymunUpdateFilenameSignatureRows(conferenceId: String): List<MymunUpdateFilenameSignatureRow> =
    MymunUpdateFilenameSignatureTable.selectAll()
        .where { MymunUpdateFilenameSignatureTable.conferenceId eq conferenceId }
        .orderBy(MymunUpdateFilenameSignatureTable.trustedAtEpochMillis to SortOrder.DESC)
        .toList()
        .map { signature ->
            val signatureId = signature[MymunUpdateFilenameSignatureTable.id]
            MymunUpdateFilenameSignatureRow(
                id = signatureId,
                conferenceId = conferenceId,
                trustedAtEpochMillis = signature[MymunUpdateFilenameSignatureTable.trustedAtEpochMillis],
                parts = MymunUpdateFilenamePartTable.selectAll()
                    .where { MymunUpdateFilenamePartTable.signatureId eq signatureId }
                    .orderBy(MymunUpdateFilenamePartTable.displayOrder to SortOrder.ASC)
                    .map { part ->
                        MymunUpdateFilenamePartRow(
                            displayOrder = part[MymunUpdateFilenamePartTable.displayOrder],
                            displayValue = part[MymunUpdateFilenamePartTable.displayValue],
                            normalizedValue = part[MymunUpdateFilenamePartTable.normalizedValue],
                        )
                    },
            )
        }

internal fun ResultRow.toConferenceRow(): ConferenceRow =
    ConferenceRow(
        id = this[ConferenceTable.id],
        name = this[ConferenceTable.name],
        displayOrder = this[ConferenceTable.displayOrder],
        createdAtEpochMillis = this[ConferenceTable.createdAtEpochMillis],
        updatedAtEpochMillis = this[ConferenceTable.updatedAtEpochMillis],
        lastMymunUpdateAtEpochMillis = this[ConferenceTable.lastMymunUpdateAtEpochMillis],
    )

private fun ResultRow.toReservationRow(): ReservationRow =
    ReservationRow(
        id = this[ReservationTable.id],
        conferenceId = this[ReservationTable.conferenceId],
        name = this[ReservationTable.name],
        highSchoolCount = this[ReservationTable.highSchoolCount],
        universityCount = this[ReservationTable.universityCount],
        delegationId = this[ReservationTable.delegationId],
        createdAtEpochMillis = this[ReservationTable.createdAtEpochMillis],
        updatedAtEpochMillis = this[ReservationTable.updatedAtEpochMillis],
    )

private fun ResultRow.toReservationDelegateLinkRow(): ReservationDelegateLinkRow =
    ReservationDelegateLinkRow(
        id = this[ReservationDelegateLinkTable.id],
        reservationId = this[ReservationDelegateLinkTable.reservationId],
        delegateId = this[ReservationDelegateLinkTable.delegateId],
        source = this[ReservationDelegateLinkTable.linkSource],
        createdAtEpochMillis = this[ReservationDelegateLinkTable.createdAtEpochMillis],
        updatedAtEpochMillis = this[ReservationDelegateLinkTable.updatedAtEpochMillis],
    )
