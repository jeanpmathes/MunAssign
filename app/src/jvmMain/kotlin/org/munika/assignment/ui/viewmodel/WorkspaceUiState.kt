package org.munika.assignment.ui.viewmodel

import java.nio.file.Path
import java.time.LocalDate
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.MymunUpdateFilenameCandidate
import org.munika.assignment.domain.model.MymunUpdateFilenameSignature

internal data class WorkspaceUiState(
    val startupLoading: Boolean = true,
    val outstandingOperations: Int = 0,
    val selectionLoading: Boolean = false,
    val closing: Boolean = false,
    val conferenceEntries: List<ConferenceListItem> = emptyList(),
    val selectedConferenceId: String? = null,
    val selectedConference: Conference? = null,
    val workspaceActionError: String? = null,
    val management: ConferenceManagementState = ConferenceManagementState(),
    val board: AssignmentBoardState = AssignmentBoardState(),
    val delegates: DelegatePanelState = DelegatePanelState(),
    val updates: MymunUpdateState = MymunUpdateState(),
    val reservations: ReservationPanelState = ReservationPanelState(),
    val questions: QuestionPanelState = QuestionPanelState(),
) {
    val loading: Boolean
        get() = startupLoading || closing || outstandingOperations > 0

    fun select(id: String?, conference: Conference?): WorkspaceUiState = copy(
        selectedConferenceId = id,
        selectedConference = conference,
        selectionLoading = id != null && conference == null,
        workspaceActionError = null,
        board = AssignmentBoardState(),
        delegates = DelegatePanelState(delegateListControls = delegates.delegateListControls),
        updates = MymunUpdateState(),
        reservations = ReservationPanelState(),
        questions = QuestionPanelState(),
    )
}

internal data class ConferenceManagementState(
    val conferenceActionError: String? = null,
    val conferenceAdditionInProgress: Boolean = false,
    val conferenceAdditionCompletedId: Long = 0L,
    val transferNotice: TransferNotice? = null,
    val pendingSynchronizedImportPath: Path? = null,
    val pendingConferenceReplace: PendingConferenceReplace? = null,
    val trustedFilenames: TrustedFilenamesState? = null,
)

internal data class TrustedFilenamesState(
    val conference: ConferenceListItem,
    val signatures: List<MymunUpdateFilenameSignature>? = null,
)

internal data class AssignmentBoardState(
    val boardScrollRequest: BoardScrollRequest? = null,
)

internal data class DelegatePanelState(
    val selectedDelegateId: String? = null,
    val delegateListOpen: Boolean = false,
    val delegateListControls: DelegateListControlsUiState = DelegateListControlsUiState(),
)

internal data class MymunUpdateState(
    val workbookUpdateNotice: WorkbookUpdateNotice? = null,
    val pendingWorkbookUpdate: PendingWorkbookUpdate? = null,
    val pendingPreferenceCompletion: PendingPreferenceCompletion? = null,
)

internal data class ReservationPanelState(
    val delegationOverviewOpen: Boolean = false,
    val delegationOverviewTargetId: String? = null,
    val delegationReservationDraft: DelegationReservationDraftUiState? = null,
    val delegationReservationActionError: String? = null,
    val reservationManagerOpen: Boolean = false,
    val reservationManagerDelegationId: String? = null,
    val reservationActionError: String? = null,
    val delegateReservationActionError: String? = null,
)

internal data class QuestionPanelState(
    val noticeManagerOpen: Boolean = false,
    val noticeManagerDelegateId: String? = null,
    val questionConfigurationOpen: Boolean = false,
    val questionConfigurationError: String? = null,
)

data class PendingPreferenceCompletion(
    val conferenceId: String,
    val preferenceRanks: List<Int>,
    val missingRanksByDelegateId: Map<String, Set<Int>>,
    val error: String? = null,
)

data class ConferenceListItem(
    val id: String,
    val name: String,
    val displayOrder: Int,
    val storageKind: ConferenceListStorageKind,
    val availability: ConferenceListAvailability,
    val path: String? = null,
    val lastLoadedAtEpochMillis: Long? = null,
)

enum class ConferenceListStorageKind {
    Local,
    Synchronized,
}

enum class ConferenceListAvailability {
    Available,
    Missing,
    Invalid,
    NewerVersion,
    Inaccessible,
}

data class PendingConferenceReplace(
    val conferenceId: String,
    val conferenceName: String,
    val sourcePath: Path,
    val synchronizedTarget: Boolean,
    val synchronizedSource: Boolean,
)

data class ConferenceFileInspection(
    val kind: ConferenceFileKind,
    val message: String? = null,
)

enum class ConferenceFileKind {
    ApplicationDatabase,
    ConferenceTransfer,
    SynchronizedConference,
    LegacyTransfer,
    Invalid,
}

data class PendingWorkbookUpdate(
    val conferenceId: String,
    val path: Path,
    val candidate: MymunUpdateFilenameCandidate,
    val expectedParts: List<String>,
    val missingParts: List<String>,
    val unexpectedParts: List<String>,
    val emptyCandidate: Boolean,
    val matchesTrustedSignature: Boolean = false,
    val previousExportDate: LocalDate? = null,
)

data class WorkbookUpdateNotice(
    val id: Long,
    val message: String,
)

data class TransferNotice(
    val id: Long,
    val message: String,
)
