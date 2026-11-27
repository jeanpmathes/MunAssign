package org.munika.assignment.ui.viewmodel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.munika.assignment.LastSelectedConferenceStore
import org.munika.assignment.domain.repository.ConferenceRepository
import org.munika.assignment.export.MarkdownSafetyExportRunner

/** Composes the workflow controllers for the lifetime of the desktop window. */
internal class MainViewModel(
    repository: ConferenceRepository,
    workbookUpdater: WorkbookUpdateRunner,
    conferenceTransfer: ConferenceTransferRunner,
    markdownSafetyExport: MarkdownSafetyExportRunner,
    lastSelectedConferenceStore: LastSelectedConferenceStore,
    workspace: ConferenceWorkspaceRunner? = null,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    val session = ConferenceSession(repository, workspace, lastSelectedConferenceStore, markdownSafetyExport, scope)
    val management = ConferenceManagementController(session, repository, conferenceTransfer, workspace)
    val board = AssignmentBoardController(session, repository)
    val delegates = DelegateController(session, repository)
    val updates = MymunUpdateController(session, repository, workbookUpdater)
    val reservations = ReservationController(session, repository)
    val questions = QuestionController(session, repository)

    suspend fun shutdown(): String? = session.shutdown()
}
