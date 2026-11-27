package org.munika.assignment.data.db.repository

import java.time.Instant
import java.util.UUID
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.munika.assignment.data.db.tables.ConferenceTable
import org.munika.assignment.data.db.tables.MymunUpdateIssueTable
import org.munika.assignment.data.db.tables.MymunUpdateRunTable
import org.munika.assignment.data.excel.MymunSnapshotRepository
import org.munika.assignment.data.excel.MymunWorkbookSnapshot
import org.munika.assignment.data.excel.toExcelColumnName
import org.munika.assignment.domain.model.MymunUpdateFilenameCandidate
import org.munika.assignment.domain.repository.UpdateIssue
import org.munika.assignment.domain.repository.UpdateIssueSeverity
import org.munika.assignment.domain.repository.UpdateResult
import org.munika.assignment.domain.repository.UpdateSummary
import org.slf4j.LoggerFactory

/** Validates and applies one staged workbook to the authoritative database atomically. */
internal class SqliteMymunSnapshotRepository(
    private val database: ConferenceDatabase,
) : MymunSnapshotRepository {
    private val logger = LoggerFactory.getLogger(SqliteMymunSnapshotRepository::class.java)

    /**
     * Applies an already parsed MyMUN update snapshot to one conference.
     *
     * MyMUN-managed rows are reconciled by workbook identity while organizer-managed state remains
     * attached to stable local IDs whenever the referenced workbook object still exists.
     */
    override suspend fun applyMymunUpdateSnapshot(
        conferenceId: String,
        snapshot: MymunWorkbookSnapshot,
        sourceFilename: String?,
        signatureToTrust: MymunUpdateFilenameCandidate?,
    ): UpdateResult = database.inTransaction {
        logger.info(
            "Starting MyMUN update for conference={} source={} delegates={} positions={} delegations={} confirmedAssignments={} parserIssues={}",
            conferenceId,
            sourceFilename,
            snapshot.delegates.size,
            snapshot.countryPositions.size,
            snapshot.delegations.size,
            snapshot.confirmedAssignmentCandidates.size,
            snapshot.issues.size,
        )
        val updateRunId = UUID.randomUUID().toString()
        val now = Instant.now().toEpochMilli()
        val delta = MymunUpdateChanges()
        MymunUpdateRunTable.insert {
            it[MymunUpdateRunTable.id] = updateRunId
            it[MymunUpdateRunTable.conferenceId] = conferenceId
            it[MymunUpdateRunTable.startedAtEpochMillis] = now
            it[MymunUpdateRunTable.completedAtEpochMillis] = null
            it[MymunUpdateRunTable.sourceFilename] = sourceFilename
        }

        val validation = validateMymunUpdate(conferenceId, snapshot)
        val issues = mutableListOf<UpdateIssue>()
        fun recordIssue(issue: UpdateIssue) {
            issues += issue
            logUpdateIssue(issue)
            insertUpdateIssue(updateRunId, issue)
        }
        validation.issues.forEach(::recordIssue)

        if (issues.any { it.severity == UpdateIssueSeverity.Error }) {
            MymunUpdateRunTable.update({ MymunUpdateRunTable.id eq updateRunId }) {
                it[MymunUpdateRunTable.completedAtEpochMillis] = Instant.now().toEpochMilli()
            }
            val summary = delta.toSummary(issues)
            logger.warn(
                "MyMUN update aborted for conference={} source={} errors={} warnings={}",
                conferenceId,
                sourceFilename,
                summary.blockingErrorCount,
                summary.warningCount,
            )
            return@inTransaction UpdateResult(success = false, issues = issues, summary = summary)
        }

        val pendingBeforeUpdate = countPendingAssignmentsForConference(conferenceId)
        val applied = writeMymunSnapshot(conferenceId, snapshot, validation, delta)
        reconcileMymunAssignments(
            conferenceId,
            applied,
            validation.assignmentResolutions,
            pendingBeforeUpdate,
            delta,
            ::recordIssue,
        )

        ConferenceTable.update({ ConferenceTable.id eq conferenceId }) {
            it[ConferenceTable.updatedAtEpochMillis] = Instant.now().toEpochMilli()
            it[ConferenceTable.lastMymunUpdateAtEpochMillis] = Instant.now().toEpochMilli()
            it[ConferenceTable.lastMymunPreferenceRanks] = snapshot.preferenceRanks.joinToString(",")
        }
        reconcileReservations(conferenceId, Instant.now().toEpochMilli())

        signatureToTrust?.let { candidate ->
            trustMymunUpdateFilenameSignature(conferenceId, candidate, Instant.now().toEpochMilli())
        }

        MymunUpdateRunTable.update({ MymunUpdateRunTable.id eq updateRunId }) {
            it[MymunUpdateRunTable.completedAtEpochMillis] = Instant.now().toEpochMilli()
        }
        pruneOldUpdateRuns(conferenceId)

        val summary = delta.toSummary(issues)
        logger.info(
            "MyMUN update completed for conference={} source={} errors={} warnings={} delegates(+{}/~{}/-{}) committees(+{}/~{}/-{}) positions(+{}/~{}/-{}) slotsCreated={} confirmedAssignments={} pendingPreserved={} pendingCleared={} pendingDisplaced={} questions(+{}/~{}/-{}) delegations(+{}/~{}/-{}) preferences={} answers={}",
            conferenceId,
            sourceFilename,
            summary.blockingErrorCount,
            summary.warningCount,
            summary.delegatesCreated,
            summary.delegatesUpdated,
            summary.delegatesRemoved,
            summary.committeesCreated,
            summary.committeesUpdated,
            summary.committeesRemoved,
            summary.positionsCreated,
            summary.positionsUpdated,
            summary.positionsRemoved,
            summary.slotsCreated,
            summary.assignmentsConfirmed,
            summary.pendingAssignmentsPreserved,
            summary.pendingAssignmentsCleared,
            summary.pendingAssignmentsDisplaced,
            summary.questionsCreated,
            summary.questionsUpdated,
            summary.questionsRemoved,
            summary.delegationsCreated,
            summary.delegationsUpdated,
            summary.delegationsRemoved,
            summary.preferencesWritten,
            summary.answersWritten,
        )

        UpdateResult(
            success = true,
            issues = issues,
            summary = summary,
            preferenceRanks = snapshot.preferenceRanks,
            missingPreferences = applied.unresolvedMissingPreferences,
        )
    }

    /** Keeps only the newest [MaxRetainedUpdateRunsPerConference] update runs; issues cascade via FK. */
    private fun pruneOldUpdateRuns(conferenceId: String) {
        val retainedRunIds = MymunUpdateRunTable
            .selectAll()
            .where { MymunUpdateRunTable.conferenceId eq conferenceId }
            .orderBy(MymunUpdateRunTable.startedAtEpochMillis to SortOrder.DESC)
            .limit(MaxRetainedUpdateRunsPerConference)
            .map { it[MymunUpdateRunTable.id] }
            .toSet()

        MymunUpdateRunTable.deleteWhere {
            (MymunUpdateRunTable.conferenceId eq conferenceId) and (MymunUpdateRunTable.id notInList retainedRunIds)
        }
    }

    private fun insertUpdateIssue(updateRunId: String, issue: UpdateIssue) {
        MymunUpdateIssueTable.insert {
            it[MymunUpdateIssueTable.id] = UUID.randomUUID().toString()
            it[MymunUpdateIssueTable.updateRunId] = updateRunId
            it[MymunUpdateIssueTable.severity] = issue.severity.name
            it[MymunUpdateIssueTable.code] = issue.code
            it[MymunUpdateIssueTable.message] = issue.message
            it[MymunUpdateIssueTable.sheetName] = issue.sheetName
            it[MymunUpdateIssueTable.rowNumber] = issue.rowNumber
            it[MymunUpdateIssueTable.columnNumber] = issue.columnNumber
            it[MymunUpdateIssueTable.columnName] = issue.columnName
        }
    }

    private fun logUpdateIssue(issue: UpdateIssue) {
        val location = issue.locationDescription()
        when (issue.severity) {
            UpdateIssueSeverity.Error -> logger.warn(
                "MyMUN update issue severity={} code={} location={} message={}",
                issue.severity,
                issue.code,
                location,
                issue.message,
            )
            UpdateIssueSeverity.Warning -> logger.info(
                "MyMUN update issue severity={} code={} location={} message={}",
                issue.severity,
                issue.code,
                location,
                issue.message,
            )
        }
    }

    private fun UpdateIssue.locationDescription(): String {
        val sheet = sheetName ?: return "<workbook>"
        val row = rowNumber
        val column = columnNumber
        return when {
            row == null && column == null -> sheet
            column != null && row != null -> "$sheet!${column.toExcelColumnName()}$row"
            row != null -> "$sheet row $row"
            else -> sheet
        }
    }

    private companion object {
        private const val MaxRetainedUpdateRunsPerConference = 20
    }
}

internal class MymunUpdateChanges(
    var delegatesCreated: Int = 0,
    var delegatesUpdated: Int = 0,
    var delegatesRemoved: Int = 0,
    var committeesCreated: Int = 0,
    var committeesUpdated: Int = 0,
    var committeesRemoved: Int = 0,
    var positionsCreated: Int = 0,
    var positionsUpdated: Int = 0,
    var positionsRemoved: Int = 0,
    var slotsCreated: Int = 0,
    var assignmentsConfirmed: Int = 0,
    var pendingAssignmentsPreserved: Int = 0,
    var pendingAssignmentsCleared: Int = 0,
    var pendingAssignmentsDisplaced: Int = 0,
    var questionsCreated: Int = 0,
    var questionsUpdated: Int = 0,
    var questionsRemoved: Int = 0,
    var delegationsCreated: Int = 0,
    var delegationsUpdated: Int = 0,
    var delegationsRemoved: Int = 0,
    var preferencesWritten: Int = 0,
    var answersWritten: Int = 0,
) {
    fun toSummary(issues: List<UpdateIssue>): UpdateSummary =
        UpdateSummary(
            blockingErrorCount = issues.count { it.severity == UpdateIssueSeverity.Error },
            warningCount = issues.count { it.severity == UpdateIssueSeverity.Warning },
            delegatesCreated = delegatesCreated,
            delegatesUpdated = delegatesUpdated,
            delegatesRemoved = delegatesRemoved,
            committeesCreated = committeesCreated,
            committeesUpdated = committeesUpdated,
            committeesRemoved = committeesRemoved,
            positionsCreated = positionsCreated,
            positionsUpdated = positionsUpdated,
            positionsRemoved = positionsRemoved,
            slotsCreated = slotsCreated,
            assignmentsConfirmed = assignmentsConfirmed,
            pendingAssignmentsPreserved = pendingAssignmentsPreserved,
            pendingAssignmentsCleared = pendingAssignmentsCleared,
            pendingAssignmentsDisplaced = pendingAssignmentsDisplaced,
            questionsCreated = questionsCreated,
            questionsUpdated = questionsUpdated,
            questionsRemoved = questionsRemoved,
            delegationsCreated = delegationsCreated,
            delegationsUpdated = delegationsUpdated,
            delegationsRemoved = delegationsRemoved,
            preferencesWritten = preferencesWritten,
            answersWritten = answersWritten,
        )
}
