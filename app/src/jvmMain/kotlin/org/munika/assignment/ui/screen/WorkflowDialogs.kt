@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package org.munika.assignment.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import org.munika.assignment.DesktopActions
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.ui.screen.dialog.MissingPreferenceCompletionDialog
import org.munika.assignment.ui.screen.dialog.QuestionConfigurationDialog
import org.munika.assignment.ui.screen.dialog.ReservationEditorDialog
import org.munika.assignment.ui.screen.dialog.ReservationManagerDialog
import org.munika.assignment.ui.viewmodel.ConferenceListItem
import org.munika.assignment.ui.viewmodel.ConferenceManagementController
import org.munika.assignment.ui.viewmodel.MymunUpdateController
import org.munika.assignment.ui.viewmodel.MymunUpdateState
import org.munika.assignment.ui.viewmodel.PendingWorkbookUpdate
import org.munika.assignment.ui.viewmodel.QuestionController
import org.munika.assignment.ui.viewmodel.QuestionPanelState
import org.munika.assignment.ui.viewmodel.ReservationController
import org.munika.assignment.ui.viewmodel.ReservationPanelState
import org.munika.assignment.ui.viewmodel.WorkspaceUiState
import org.munika.assignment.ui.viewmodel.toQuestionConfigurationListUiState
import org.munika.assignment.ui.viewmodel.toReservationManagerUiState

internal sealed interface ConferenceDialog {
    data class Rename(val conference: ConferenceListItem) : ConferenceDialog
    data object Manage : ConferenceDialog
}

@Composable
internal fun ConferenceManagementRoute(
    state: WorkspaceUiState,
    dialog: ConferenceDialog?,
    management: ConferenceManagementController,
    updates: MymunUpdateController,
    desktop: DesktopActions,
    onClose: () -> Unit,
    addDialogOpen: Boolean,
    onOpenAdd: () -> Unit,
    onCloseAdd: () -> Unit,
) {
    val error = state.management.conferenceActionError
    val dismiss = {
        management.clearConferenceActionError()
        onClose()
    }
    when (dialog) {
        is ConferenceDialog.Rename -> ConferenceNameDialog(
            title = "Rename conference",
            confirmLabel = "Rename",
            initialName = dialog.conference.name,
            error = error,
            onDismiss = dismiss,
            onConfirm = { name -> if (management.renameConference(dialog.conference.id, name)) onClose() },
        )
        ConferenceDialog.Manage -> ConferenceManagementDialog(state, management, updates, desktop, onOpenAdd, dismiss)
        null -> Unit
    }

    if (addDialogOpen) {
        AddConferenceDialog(
            error = error,
            busy = state.management.conferenceAdditionInProgress,
            onDismiss = onCloseAdd,
            onCreateLocal = { management.createConference(it) },
            onImportLocal = desktop.importConferenceAsNew,
            onCreateSynchronized = desktop.createSynchronizedConference,
            onConnectSynchronized = desktop.connectSynchronizedConference,
            onClearError = management::clearConferenceActionError,
        )
    }

    state.management.pendingConferenceReplace?.let { pending ->
        ReplaceConferenceDialog(
            conferenceName = pending.conferenceName,
            synchronizedTarget = pending.synchronizedTarget,
            synchronizedSource = pending.synchronizedSource,
            sourceName = pending.sourcePath.fileName.toString(),
            onDismiss = management::cancelPendingConferenceReplace,
            onConfirm = management::confirmPendingConferenceReplace,
        )
    }
    state.management.pendingSynchronizedImportPath?.let { path ->
        SynchronizedImportDialog(
            sourceName = path.fileName.toString(),
            onDismiss = management::cancelSynchronizedImport,
            onConnect = management::connectPendingSynchronizedImport,
            onImport = management::confirmSynchronizedImportAsNew,
        )
    }
}

@Composable
internal fun MymunUpdateDialogs(
    conference: Conference?,
    state: MymunUpdateState,
    loading: Boolean,
    updates: MymunUpdateController,
) {
    state.pendingWorkbookUpdate?.let { pending ->
        WorkbookFilenameMismatchDialog(pending, updates::cancelPendingWorkbookUpdate, updates::confirmPendingWorkbookUpdate)
    }
    val pending = state.pendingPreferenceCompletion
    if (conference != null && pending != null) {
        MissingPreferenceCompletionDialog(
            conference = conference,
            pending = pending,
            loading = loading,
            onDismiss = updates::cancelPreferenceCompletion,
            onSave = updates::savePreferenceCorrections,
        )
    }
}

@Composable
internal fun QuestionConfigurationRoute(
    conference: Conference?,
    state: QuestionPanelState,
    questions: QuestionController,
) {
    if (!state.questionConfigurationOpen || conference == null) return
    QuestionConfigurationDialog(
        conference = conference,
        list = conference.toQuestionConfigurationListUiState(),
        error = state.questionConfigurationError,
        onDismiss = questions::closeQuestionConfiguration,
        onSave = questions::updateQuestionConfigurations,
    )
}

@Composable
internal fun ReservationDialogs(
    conference: Conference?,
    state: ReservationPanelState,
    loading: Boolean,
    reservations: ReservationController,
) {
    if (conference == null) return
    val id = conference.id.value
    val manager = remember(conference) { conference.toReservationManagerUiState() }
    state.delegationReservationDraft?.let { draft ->
        ReservationEditorDialog(
            title = "Create reservation",
            confirmLabel = "Create",
            delegations = manager.delegations,
            initialName = draft.name,
            initialHighSchoolCount = draft.highSchoolCount,
            initialUniversityCount = draft.universityCount,
            initialDelegationId = draft.delegationId,
            error = state.delegationReservationActionError,
            submitting = loading,
            onDismiss = reservations::closeDelegationReservationEditor,
            onSubmit = { name, highSchool, university, delegation ->
                reservations.createDelegationReservation(id, name, highSchool, university, delegation)
            },
        )
    }
    if (state.reservationManagerOpen) {
        ReservationManagerDialog(
            manager = manager,
            initialDelegationId = state.reservationManagerDelegationId,
            reservationActionError = state.reservationActionError,
            onCreateReservation = { name, highSchool, university, delegation ->
                reservations.createReservation(id, name, highSchool, university, delegation)
            },
            onUpdateReservation = { reservation, name, highSchool, university, delegation ->
                reservations.updateReservation(id, reservation, name, highSchool, university, delegation)
            },
            onDeleteReservation = { reservations.deleteReservation(id, it) },
            onOpenDelegation = reservations::openDelegationOverviewFor,
            onDismiss = {
                reservations.closeReservationManager()
                reservations.clearReservationActionError()
            },
        )
    }
}

@Composable
private fun WorkbookFilenameMismatchDialog(
    pending: PendingWorkbookUpdate,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (pending.previousExportDate != null) "Older update export" else "Unexpected update filename") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Selected file: ${pending.path.fileName}")
                pending.previousExportDate?.let { previous ->
                    Text("This export is dated ${pending.candidate.exportDate}; the last successful export was dated $previous.")
                    Text("Updating may restore older delegate and assignment data.")
                }
                if (pending.emptyCandidate) {
                    Text(
                        "MunAssign could not identify conference-specific parts in this filename. " +
                            "This filename will require confirmation every time.",
                    )
                } else if (pending.expectedParts.isNotEmpty() && !pending.matchesTrustedSignature) {
                    Text("This filename does not match a trusted filename for the selected conference.")
                    Text("Expected: ${pending.expectedParts.joinToString(" + ")}")
                    Text(
                        "Missing expected parts: ${pending.missingParts.ifEmpty { listOf("None") }.joinToString()}",
                    )
                    Text(
                        "Unexpected parts: ${pending.unexpectedParts.ifEmpty { listOf("None") }.joinToString()}",
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        dismissButton = {
            ArmedConfirmationAction(
                revealLabel = "Update anyway",
                confirmLabel = "Update",
                armTooltip = "Arm this update",
                onConfirm = onConfirm,
            )
        },
    )
}
