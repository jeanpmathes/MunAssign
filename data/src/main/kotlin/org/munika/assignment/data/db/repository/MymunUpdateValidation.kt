package org.munika.assignment.data.db.repository

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.tables.CommitteeTable
import org.munika.assignment.data.db.tables.DelegateQuestionAnswerTable
import org.munika.assignment.data.db.tables.DelegateQuestionTable
import org.munika.assignment.data.db.tables.DelegateTable
import org.munika.assignment.data.db.tables.DelegationTable
import org.munika.assignment.data.db.tables.HighSchoolerAnswerMappingTable
import org.munika.assignment.data.db.tables.LanguageLevelAnswerMappingTable
import org.munika.assignment.data.db.tables.MunExperienceAnswerMappingTable
import org.munika.assignment.data.db.tables.PositionTable
import org.munika.assignment.data.excel.CellLocation
import org.munika.assignment.data.excel.MymunConfirmedAssignmentCandidate
import org.munika.assignment.data.excel.MymunDelegateRow
import org.munika.assignment.data.excel.MymunValidationIssue
import org.munika.assignment.data.excel.MymunValidationSeverity
import org.munika.assignment.data.excel.MymunWorkbookSnapshot
import org.munika.assignment.data.excel.normalizeMymunLookup
import org.munika.assignment.domain.model.StandardQuestionRoles
import org.munika.assignment.domain.model.TypedAnswerMappings
import org.munika.assignment.domain.model.normalizeAnswer
import org.munika.assignment.domain.repository.UpdateIssue
import org.munika.assignment.domain.repository.UpdateIssueSeverity

/** Pre-update rows and workbook references resolved before conference data is changed. */
internal data class MymunUpdateValidation(
    val existingCommittees: Map<String, ResultRow>,
    val existingPositions: Map<Pair<String, String>, ResultRow>,
    val existingDelegations: Map<String, ResultRow>,
    val existingDelegateRowsById: Map<String, ResultRow>,
    val existingQuestions: Map<String, ResultRow>,
    val resolvedIdByRow: Map<Int, String?>,
    val requiredSlotsByCommittee: Map<String, Int>,
    val assignmentResolutions: List<Pair<MymunConfirmedAssignmentCandidate, MymunDelegateRow>>,
    val issues: List<UpdateIssue>,
)

internal fun validateMymunUpdate(conferenceId: String, snapshot: MymunWorkbookSnapshot): MymunUpdateValidation {
    val issues = snapshot.issues.map { it.toUpdateIssue() }.toMutableList()

    val existingCommittees = CommitteeTable
        .selectAll()
        .where { CommitteeTable.conferenceId eq conferenceId }
        .associateBy { normalizeMymunLookup(it[CommitteeTable.normalizedMymunName]) }
    val existingPositions = PositionTable
        .selectAll()
        .where { PositionTable.conferenceId eq conferenceId }
        .associateBy { it[PositionTable.committeeId] to normalizeMymunLookup(it[PositionTable.normalizedName]) }
    val existingDelegations = DelegationTable
        .selectAll()
        .where { DelegationTable.conferenceId eq conferenceId }
        .associateBy { normalizeMymunLookup(it[DelegationTable.normalizedName]) }
    val existingDelegateRows = DelegateTable
        .selectAll()
        .where { DelegateTable.conferenceId eq conferenceId }
        .toList()
    val existingDelegates = existingDelegateRows.map { ExistingDelegate.from(it) }
    val existingDelegateRowsById = existingDelegateRows.associateBy { it[DelegateTable.id] }
    val existingQuestions = DelegateQuestionTable
        .selectAll()
        .where { DelegateQuestionTable.conferenceId eq conferenceId }
        .associateBy { normalizeMymunLookup(it[DelegateQuestionTable.normalizedQuestionText]) }

    val resolvedIdByRow: Map<Int, String?> = snapshot.delegates.associate { delegate ->
        delegate.rowNumber to resolveExistingDelegate(delegate, existingDelegates)?.id
    }
    resolvedIdByRow.entries
        .mapNotNull { (rowNumber, id) -> id?.let { it to rowNumber } }
        .groupBy({ it.first }, { it.second })
        .filterValues { it.size > 1 }
        .forEach { (existingDelegateId, rowNumbers) ->
            val existingName = existingDelegateRowsById[existingDelegateId]?.let {
                "${it[DelegateTable.firstName]} ${it[DelegateTable.lastName]}"
            } ?: "an existing delegate"
            issues += UpdateIssue(
                severity = UpdateIssueSeverity.Error,
                code = "ambiguous_delegate_match",
                message = "Delegates rows ${rowNumbers.sorted().joinToString()} all match $existingName and cannot be " +
                    "told apart. Add a distinguishing email, zip code, or date of birth before updating.",
                sheetName = "Delegates",
            )
        }

    val requiredSlotsByCommittee = snapshot.confirmedAssignmentCandidates
        .groupBy { normalizeMymunLookup(it.committeeName) }
        .mapValues { (_, candidates) -> candidates.maxOfOrNull { it.slotIndex } ?: 1 }

    requiredSlotsByCommittee.forEach { (committee, requiredSlots) ->
        val configured = existingCommittees[committee]?.get(CommitteeTable.slotsPerPosition)
        if (configured != null && requiredSlots > configured) {
            val location = snapshot.confirmedAssignmentCandidates
                .filter { normalizeMymunLookup(it.committeeName) == committee }
                .maxByOrNull { it.slotIndex }
                ?.countriesDelegatesLocation()
            issues += UpdateIssue(
                severity = UpdateIssueSeverity.Error,
                code = "slot_count_mismatch",
                message = "Committee $committee has $configured slots configured but workbook requires $requiredSlots.",
                sheetName = location?.sheetName,
                rowNumber = location?.rowNumber,
                columnNumber = location?.columnNumber,
                columnName = location?.columnName,
            )
        }
    }

    val assignmentResolutions = snapshot.confirmedAssignmentCandidates.mapNotNull { candidate ->
        when (val resolution = resolveConfirmedAssignment(candidate, snapshot.delegates)) {
            is AssignmentResolution.Resolved -> candidate to resolution.delegate
            is AssignmentResolution.WarningMatch -> {
                issues += UpdateIssue(
                    severity = UpdateIssueSeverity.Warning,
                    code = "first_name_only_assignment",
                    message = resolution.message,
                    sheetName = candidate.countriesDelegatesLocation().sheetName,
                    rowNumber = candidate.countriesDelegatesLocation().rowNumber,
                    columnNumber = candidate.countriesDelegatesLocation().columnNumber,
                    columnName = candidate.countriesDelegatesLocation().columnName,
                )
                candidate to resolution.delegate
            }
            is AssignmentResolution.Unresolved -> {
                issues += UpdateIssue(
                    severity = UpdateIssueSeverity.Error,
                    code = "unmatched_confirmed_delegate",
                    message = resolution.message,
                    sheetName = candidate.countriesDelegatesLocation().sheetName,
                    rowNumber = candidate.countriesDelegatesLocation().rowNumber,
                    columnNumber = candidate.countriesDelegatesLocation().columnNumber,
                    columnName = candidate.countriesDelegatesLocation().columnName,
                )
                null
            }
        }
    }
    assignmentResolutions
        .groupBy { (_, delegate) -> delegate.matchingIdentity }
        .filterValues { it.size > 1 }
        .forEach { (_, assignments) ->
            val delegate = assignments.first().second
            val positions = assignments.joinToString { (candidate, _) -> "${candidate.committeeName} (${candidate.positionName})" }
            issues += UpdateIssue(
                severity = UpdateIssueSeverity.Error,
                code = "duplicate_confirmed_assignment",
                message = "Confirmed assignment delegate '${delegate.displayName}' appears in more than one slot: $positions.",
            )
        }

    val observedAnswersByQuestionId = existingQuestions.values.associate { question ->
        val questionId = question[DelegateQuestionTable.id]
        questionId to observedAnswers(questionId)
    }
    snapshot.questionAnswers
        .filter { !it.answer.isNullOrBlank() }
        .distinctBy { normalizeMymunLookup(it.questionColumn.questionText) to normalizeAnswer(it.answer.orEmpty()) }
        .forEach { answerCell ->
            val rawAnswer = answerCell.answer ?: return@forEach
            val normalizedQuestion = normalizeMymunLookup(answerCell.questionColumn.questionText)
            val existingQuestion = existingQuestions[normalizedQuestion]
            val roleId = if (existingQuestion == null) {
                inferQuestionRoleId(answerCell.questionColumn.questionText)
            } else {
                existingQuestion[DelegateQuestionTable.roleId]
            }
            val mappedAnswers = mappedAnswers(existingQuestion?.get(DelegateQuestionTable.id), roleId)
            val observedAnswers = existingQuestion
                ?.get(DelegateQuestionTable.id)
                ?.let(observedAnswersByQuestionId::get)
                .orEmpty()
            val normalizedAnswer = normalizeAnswer(rawAnswer)
            if (roleId != null && normalizedAnswer !in mappedAnswers && normalizedAnswer !in observedAnswers) {
                issues += UpdateIssue(
                    severity = UpdateIssueSeverity.Warning,
                    code = "unmapped_role_answer",
                    message = "Question '${answerCell.questionColumn.questionText}' has unmapped answer '$rawAnswer'.",
                    sheetName = answerCell.location.sheetName,
                    rowNumber = answerCell.location.rowNumber,
                    columnNumber = answerCell.location.columnNumber,
                    columnName = answerCell.location.columnName,
                )
            }
        }

    return MymunUpdateValidation(
        existingCommittees = existingCommittees,
        existingPositions = existingPositions,
        existingDelegations = existingDelegations,
        existingDelegateRowsById = existingDelegateRowsById,
        existingQuestions = existingQuestions,
        resolvedIdByRow = resolvedIdByRow,
        requiredSlotsByCommittee = requiredSlotsByCommittee,
        assignmentResolutions = assignmentResolutions,
        issues = issues,
    )
}

internal fun inferQuestionRoleId(questionText: String): String? {
    val normalized = normalizeMymunLookup(questionText)
    return when {
        Regex("""\bhigh[- ]?school(er|ers)?\b""").containsMatchIn(normalized) ->
            StandardQuestionRoles.HighSchoolerStatus.id
        Regex("""\b(mun|model united nations)\s+experience\b""").containsMatchIn(normalized) ||
            "experience level" in normalized ||
            Regex("""\bhow\s+(much\s+)?(mun\s+)?experience\b""").containsMatchIn(normalized) ->
            StandardQuestionRoles.ExperienceLevel.id
        "english level" in normalized ||
            "level of english" in normalized ||
            "language level" in normalized ||
            Regex("""\b(english|language)\s+proficiency\b""").containsMatchIn(normalized) ->
            StandardQuestionRoles.LanguageLevel.id
        else -> null
    }
}

internal val MymunDelegateRow.matchingIdentity: DelegateMatchingIdentity
    get() = DelegateMatchingIdentity(
        firstName = normalizeMymunLookup(firstName),
        lastName = normalizeMymunLookup(lastName),
        email = normalizedEmail.ifBlank { null },
        zipCode = normalizeMymunLookup(zipCode.orEmpty()),
        dateOfBirth = dateOfBirth?.toString(),
    )

internal data class DelegateMatchingIdentity(
    val firstName: String,
    val lastName: String,
    val email: String?,
    val zipCode: String,
    val dateOfBirth: String?,
)

private fun resolveConfirmedAssignment(
    candidate: MymunConfirmedAssignmentCandidate,
    delegates: List<MymunDelegateRow>,
): AssignmentResolution {
    val normalizedDisplay = normalizeMymunLookup(candidate.delegateDisplayName)
    val exactMatches = delegates.filter { normalizeMymunLookup(it.displayName) == normalizedDisplay }
    if (exactMatches.size == 1) return AssignmentResolution.Resolved(exactMatches.single())
    if (exactMatches.size > 1) {
        return AssignmentResolution.Unresolved(
            "Confirmed assignment delegate '${candidate.delegateDisplayName}' for ${candidate.committeeName} (${candidate.positionName}) is ambiguous.",
        )
    }

    val firstNameMatches = delegates.filter { normalizeMymunLookup(it.firstName) == normalizedDisplay }
    if (normalizedDisplay.split(" ").size == 1 && firstNameMatches.size == 1) {
        return AssignmentResolution.WarningMatch(
            delegate = firstNameMatches.single(),
            message = "Assignment '${candidate.delegateDisplayName}' for ${candidate.committeeName} (${candidate.positionName}) was matched by first name only.",
        )
    }

    return AssignmentResolution.Unresolved(
        "Could not match confirmed assignment delegate '${candidate.delegateDisplayName}' for ${candidate.committeeName} (${candidate.positionName}).",
    )
}

private fun resolveExistingDelegate(
    incoming: MymunDelegateRow,
    existingDelegates: List<ExistingDelegate>,
): ExistingDelegate? {
    val sameName = existingDelegates.filter {
        it.normalizedFirstName == normalizeMymunLookup(incoming.firstName) && it.normalizedLastName == normalizeMymunLookup(incoming.lastName)
    }
    if (sameName.size == 1) return sameName.single()

    val sameEmail = sameName.filter {
        it.normalizedEmail != null && it.normalizedEmail == incoming.normalizedEmail.ifBlank { null }
    }
    if (sameEmail.size == 1) return sameEmail.single()

    val sameIdentity = sameEmail.filter {
        it.normalizedZipCode == normalizeMymunLookup(incoming.zipCode.orEmpty()) && it.dateOfBirth == incoming.dateOfBirth?.toString()
    }
    return sameIdentity.singleOrNull()
}

private fun mappedAnswers(questionId: String?, roleId: String?): Set<String> {
    val persisted = when (roleId) {
        StandardQuestionRoles.ExperienceLevel.id -> questionId?.let { id ->
            MunExperienceAnswerMappingTable.selectAll()
                .where { MunExperienceAnswerMappingTable.questionId eq id }
                .map { it[MunExperienceAnswerMappingTable.normalizedRawValue] }
        }.orEmpty()
        StandardQuestionRoles.HighSchoolerStatus.id -> questionId?.let { id ->
            HighSchoolerAnswerMappingTable.selectAll()
                .where { HighSchoolerAnswerMappingTable.questionId eq id }
                .map { it[HighSchoolerAnswerMappingTable.normalizedRawValue] }
        }.orEmpty()
        StandardQuestionRoles.LanguageLevel.id -> questionId?.let { id ->
            LanguageLevelAnswerMappingTable.selectAll()
                .where { LanguageLevelAnswerMappingTable.questionId eq id }
                .map { it[LanguageLevelAnswerMappingTable.normalizedRawValue] }
        }.orEmpty()
        else -> emptyList()
    }
    if (persisted.isNotEmpty()) return persisted.toSet()

    val defaults = TypedAnswerMappings.defaults()
    return when (roleId) {
        StandardQuestionRoles.ExperienceLevel.id -> defaults.munExperience.mapTo(mutableSetOf()) { normalizeAnswer(it.rawValue) }
        StandardQuestionRoles.HighSchoolerStatus.id -> defaults.highSchooler.mapTo(mutableSetOf()) { normalizeAnswer(it.rawValue) }
        StandardQuestionRoles.LanguageLevel.id -> defaults.languageLevel.mapTo(mutableSetOf()) { normalizeAnswer(it.rawValue) }
        else -> emptySet()
    }
}

private fun observedAnswers(questionId: String): Set<String> =
    DelegateQuestionAnswerTable.selectAll()
        .where { DelegateQuestionAnswerTable.questionId eq questionId }
        .mapNotNullTo(mutableSetOf()) { it[DelegateQuestionAnswerTable.answer]?.takeIf(String::isNotBlank)?.let(::normalizeAnswer) }

private fun MymunValidationIssue.toUpdateIssue(): UpdateIssue =
    UpdateIssue(
        severity = if (severity == MymunValidationSeverity.Error) UpdateIssueSeverity.Error else UpdateIssueSeverity.Warning,
        code = code,
        message = message,
        sheetName = location?.sheetName,
        rowNumber = location?.rowNumber,
        columnNumber = location?.columnNumber,
        columnName = location?.columnName,
    )

private fun MymunConfirmedAssignmentCandidate.countriesDelegatesLocation(): CellLocation =
    CellLocation(
        sheetName = "Countries",
        rowNumber = countryRowNumber,
        columnNumber = 4,
        columnName = "Delegates",
    )

private sealed interface AssignmentResolution {
    data class Resolved(val delegate: MymunDelegateRow) : AssignmentResolution

    data class WarningMatch(
        val delegate: MymunDelegateRow,
        val message: String,
    ) : AssignmentResolution

    data class Unresolved(val message: String) : AssignmentResolution
}

private data class ExistingDelegate(
    val id: String,
    val normalizedFirstName: String,
    val normalizedLastName: String,
    val normalizedEmail: String?,
    val normalizedZipCode: String,
    val dateOfBirth: String?,
) {
    companion object {
        fun from(row: ResultRow): ExistingDelegate =
            ExistingDelegate(
                id = row[DelegateTable.id],
                normalizedFirstName = row[DelegateTable.normalizedFirstName],
                normalizedLastName = row[DelegateTable.normalizedLastName],
                normalizedEmail = row[DelegateTable.normalizedEmail],
                normalizedZipCode = normalizeMymunLookup(row[DelegateTable.zipCode].orEmpty()),
                dateOfBirth = row[DelegateTable.dateOfBirth],
            )
    }
}
