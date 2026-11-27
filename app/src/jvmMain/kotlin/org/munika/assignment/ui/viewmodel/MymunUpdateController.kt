package org.munika.assignment.ui.viewmodel

import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.MymunUpdateFilenameAssessment
import org.munika.assignment.domain.model.MymunUpdateFilenameCandidate
import org.munika.assignment.domain.model.MymunUpdateFilenameSignatureId
import org.munika.assignment.domain.repository.MymunUpdateRepository
import org.munika.assignment.domain.repository.PreferenceCorrectionSelection
import org.munika.assignment.domain.repository.UpdateIssueSeverity
import org.munika.assignment.domain.repository.UpdateResult

internal class MymunUpdateController(
    private val session: ConferenceSession,
    private val repository: MymunUpdateRepository,
    private val workbookUpdater: WorkbookUpdateRunner,
) {
    fun updateFromWorkbook(path: Path) {
        val state = session.state.value
        val selectedId = state.selectedConferenceId ?: return
        val conference = state.selectedConference ?: return
        val candidate = MymunUpdateFilenameCandidate.fromFilename(path.fileName.toString())
        val assessment = candidate.assess(conference.mymunUpdateFilenameSignatures)
        val previousExportDate = conference.lastMymunExportDate?.takeIf { previous ->
            candidate.exportDate?.isBefore(previous) == true
        }
        when {
            assessment is MymunUpdateFilenameAssessment.FirstUse && previousExportDate == null ->
                applyWorkbookUpdate(selectedId, path, candidate)
            assessment is MymunUpdateFilenameAssessment.Match && previousExportDate == null ->
                applyWorkbookUpdate(selectedId, path, signatureToTrust = null)
            else -> {
                val mismatch = assessment as? MymunUpdateFilenameAssessment.Mismatch
                change {
                    it.copy(pendingWorkbookUpdate = PendingWorkbookUpdate(
                        conferenceId = selectedId,
                        path = path,
                        candidate = candidate,
                        expectedParts = mismatch?.closestSignature?.parts?.map { part -> part.displayValue }.orEmpty(),
                        missingParts = mismatch?.missingParts.orEmpty(),
                        unexpectedParts = mismatch?.unexpectedParts.orEmpty(),
                        emptyCandidate = assessment is MymunUpdateFilenameAssessment.Empty,
                        matchesTrustedSignature = assessment is MymunUpdateFilenameAssessment.Match,
                        previousExportDate = previousExportDate,
                    ))
                }
            }
        }
    }

    fun confirmPendingWorkbookUpdate() {
        val state = session.state.value
        val pending = state.updates.pendingWorkbookUpdate ?: return
        cancelPendingWorkbookUpdate()
        if (state.selectedConferenceId == pending.conferenceId) {
            applyWorkbookUpdate(pending.conferenceId, pending.path, pending.candidate.takeUnless { pending.emptyCandidate || pending.matchesTrustedSignature })
        }
    }

    fun cancelPendingWorkbookUpdate() = change { it.copy(pendingWorkbookUpdate = null) }

    fun rejectWorkbookUpdate(message: String) {
        val notice = WorkbookUpdateNotice(session.nextNoticeId(), message)
        change { it.copy(workbookUpdateNotice = notice) }
    }

    fun savePreferenceCorrections(selections: List<PreferenceCorrectionSelection>) {
        val pending = session.state.value.updates.pendingPreferenceCompletion ?: return
        if (selections.isEmpty()) {
            cancelPreferenceCompletion()
            return
        }
        session.submit {
            changeUpdates(pending.conferenceId) { it.copy(pendingPreferenceCompletion = pending.copy(error = null)) }
            try {
                val conference = repository.savePreferenceCorrections(ConferenceId(pending.conferenceId), selections)
                publishUpdate(pending.conferenceId, conference) { it.copy(pendingPreferenceCompletion = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                changeUpdates(pending.conferenceId) {
                    it.copy(pendingPreferenceCompletion = pending.copy(error = failure.readableMessage()))
                }
            }
        }
    }

    fun cancelPreferenceCompletion() = change { it.copy(pendingPreferenceCompletion = null) }

    fun resetPreferenceCorrections(conferenceId: String) = session.submit {
        session.reportManagementError(null)
        try {
            val conference = repository.resetPreferenceCorrections(ConferenceId(conferenceId))
            publishConference(conferenceId, conference)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            session.reportManagementError("Preference corrections could not be reset: ${failure.readableMessage()}")
        }
    }

    fun deleteMymunUpdateFilenameSignature(conferenceId: String, signatureId: String) = session.submit {
        try {
            val conference = repository.deleteMymunUpdateFilenameSignature(
                ConferenceId(conferenceId),
                MymunUpdateFilenameSignatureId(signatureId),
            )
            publishConference(conferenceId, conference)
            session.publishTrustedFilenames(conferenceId, conference.mymunUpdateFilenameSignatures.toList())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            session.reportTrustedFilenameError(conferenceId, failure.readableMessage())
        }
    }

    private fun applyWorkbookUpdate(conferenceId: String, path: Path, signatureToTrust: MymunUpdateFilenameCandidate?) {
        session.submit {
            changeUpdates(conferenceId) { it.copy(workbookUpdateNotice = null) }
            try {
                val result = workbookUpdater.applyUpdate(conferenceId, path, signatureToTrust)
                val conference = reloadConference(conferenceId)
                val notice = WorkbookUpdateNotice(session.nextNoticeId(), result.noticeMessage())
                val pending = if (result.success && conference != null && result.missingPreferences.isNotEmpty()) {
                    PendingPreferenceCompletion(
                        conferenceId = conferenceId,
                        preferenceRanks = result.preferenceRanks,
                        missingRanksByDelegateId = result.missingPreferences
                            .groupBy({ it.delegateId.value }, { it.rank })
                            .mapValues { (_, ranks) -> ranks.toSet() },
                    )
                } else {
                    null
                }
                publishUpdate(conferenceId, conference) {
                    it.copy(workbookUpdateNotice = notice, pendingPreferenceCompletion = pending)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val notice = WorkbookUpdateNotice(session.nextNoticeId(), "Update failed: ${failure.readableMessage()}")
                changeUpdates(conferenceId) { it.copy(workbookUpdateNotice = notice) }
            }
        }
    }

    private fun UpdateResult.noticeMessage(): String {
        if (!success || summary.blockingErrorCount > 0) {
            val message = issues.firstOrNull { it.severity == UpdateIssueSeverity.Error }?.message
                ?: "Please check the file and try again."
            return "Update failed: $message"
        }
        val warnings = maxOf(summary.warningCount, issues.count { it.severity == UpdateIssueSeverity.Warning })
        return when (warnings) {
            0 -> "Update complete."
            1 -> "Update complete with 1 warning."
            else -> "Update complete with $warnings warnings."
        }
    }

    private fun change(transform: (MymunUpdateState) -> MymunUpdateState) = session.changeUpdates(transform)
}

internal fun interface WorkbookUpdateRunner {
    suspend fun applyUpdate(
        conferenceId: String,
        path: Path,
        signatureToTrust: MymunUpdateFilenameCandidate?,
    ): UpdateResult
}
