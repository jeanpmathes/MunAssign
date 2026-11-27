@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package org.munika.assignment.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.munika.assignment.DesktopActions
import org.munika.assignment.ui.screen.component.containerColor
import org.munika.assignment.ui.screen.component.contentColor
import org.munika.assignment.ui.viewmodel.ConferenceListAvailability
import org.munika.assignment.ui.viewmodel.ConferenceListItem
import org.munika.assignment.ui.viewmodel.ConferenceListStorageKind
import org.munika.assignment.ui.viewmodel.MainViewModel

enum class WorkbookDropFeedback {
    Accepted,
    Rejected,
}

@Composable
internal fun MainScreen(
    viewModel: MainViewModel,
    desktop: DesktopActions,
    workbookDropFeedback: WorkbookDropFeedback?,
) {
    val state by viewModel.session.state.collectAsState()
    if (state.closing) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text("Finishing conference work and writing the safety export...")
                }
            }
        }
        return
    }
    val management = viewModel.management
    val reservations = viewModel.reservations
    val questions = viewModel.questions
    var conferenceDialog by remember { mutableStateOf<ConferenceDialog?>(null) }
    var addDialogOpen by remember { mutableStateOf(false) }
    var lastAdditionCompletedId by remember { mutableStateOf(state.management.conferenceAdditionCompletedId) }
    LaunchedEffect(state.management.conferenceAdditionCompletedId) {
        if (state.management.conferenceAdditionCompletedId != lastAdditionCompletedId) {
            lastAdditionCompletedId = state.management.conferenceAdditionCompletedId
            addDialogOpen = false
            conferenceDialog = null
        }
    }

    fun openAddConference() {
        management.clearConferenceActionError()
        addDialogOpen = true
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()

    fun openConferenceDialog(dialog: ConferenceDialog) {
        management.clearConferenceActionError()
        conferenceDialog = dialog
    }

    LaunchedEffect(state.updates.workbookUpdateNotice?.id) {
        state.updates.workbookUpdateNotice?.let { snackbarHostState.showSnackbar(it.message) }
    }
    LaunchedEffect(state.management.transferNotice?.id) {
        state.management.transferNotice?.let { snackbarHostState.showSnackbar(it.message) }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopBar(
                    state = state,
                    onSelectConference = viewModel.session::selectConference,
                    onOpenCreate = ::openAddConference,
                    onOpenRename = { openConferenceDialog(ConferenceDialog.Rename(it)) },
                    onOpenManagement = { openConferenceDialog(ConferenceDialog.Manage) },
                    onToggleDelegateList = if (state.delegates.delegateListOpen) {
                        viewModel.delegates::closeDelegateList
                    } else {
                        viewModel.delegates::openDelegateList
                    },
                    onToggleNoticeManager = if (state.questions.noticeManagerOpen) {
                        questions::closeNoticeManager
                    } else {
                        questions::openNoticeManager
                    },
                    onToggleDelegationOverview = if (state.reservations.delegationOverviewOpen) {
                        reservations::closeDelegationOverview
                    } else {
                        reservations::openDelegationOverview
                    },
                    onOpenReservationManager = { reservations.openReservationManager() },
                    onOpenQuestionConfiguration = questions::openQuestionConfiguration,
                    onOpenWorkbook = desktop.openWorkbook,
                    onOpenMarkdownExportFolder = desktop.openMarkdownExportFolder,
                    onCopyStatusImage = { conference ->
                        val message = desktop.copyStatusImage(conference).fold(
                            onSuccess = { "Status image copied to clipboard." },
                            onFailure = { error ->
                                "Could not copy status image: ${error.message ?: error::class.simpleName.orEmpty()}"
                            },
                        )
                        snackbarScope.launch { snackbarHostState.showSnackbar(message) }
                    },
                )
                Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    val conference = state.selectedConference
                    when {
                        state.selectionLoading || (state.loading && state.conferenceEntries.isEmpty()) -> LoadingState()
                        state.conferenceEntries.isEmpty() -> NoConferenceState(
                            onCreate = ::openAddConference,
                        )
                        conference == null -> UnavailableConferenceState(
                            entry = state.conferenceEntries.firstOrNull { it.id == state.selectedConferenceId },
                            onReload = { state.selectedConferenceId?.let(viewModel.session::selectConference) },
                            onLocate = { state.selectedConferenceId?.let(desktop.locateSynchronizedConference) },
                            onUnlink = { state.selectedConferenceId?.let(management::unlinkSynchronizedConference) },
                        )
                        conference.committees.isEmpty() -> EmptyConferenceWorkspace()
                        else -> ConferenceWorkspace(
                            conference = conference,
                            state = state,
                            board = viewModel.board,
                            delegates = viewModel.delegates,
                            reservations = reservations,
                            questions = questions,
                            updates = viewModel.updates,
                        )
                    }
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
            )
            workbookDropFeedback?.let { feedback ->
                WorkbookDropOverlay(feedback, modifier = Modifier.matchParentSize())
            }
        }
    }

    ConferenceManagementRoute(
        state = state,
        dialog = conferenceDialog,
        management = management,
        updates = viewModel.updates,
        desktop = desktop,
        onClose = { conferenceDialog = null },
        addDialogOpen = addDialogOpen,
        onOpenAdd = ::openAddConference,
        onCloseAdd = {
            addDialogOpen = false
            management.clearConferenceActionError()
        },
    )
    MymunUpdateDialogs(state.selectedConference, state.updates, state.loading, viewModel.updates)
    QuestionConfigurationRoute(state.selectedConference, state.questions, questions)
    ReservationDialogs(state.selectedConference, state.reservations, state.loading, reservations)
}

@Composable
private fun WorkbookDropOverlay(
    feedback: WorkbookDropFeedback,
    modifier: Modifier = Modifier,
) {
    val accepted = feedback == WorkbookDropFeedback.Accepted
    val background = if (accepted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
    }
    val borderColor = if (accepted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    val containerColor = if (accepted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
    val contentColor = if (accepted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
    val message = if (accepted) {
        "Drop to update this conference"
    } else {
        "Drop one Excel file"
    }
    Box(
        modifier = modifier
            .background(background)
            .border(2.dp, borderColor),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = RoundedCornerShape(8.dp),
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(22.dp))
                Text(message, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun NoConferenceState(onCreate: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("No conferences yet", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        WithTooltip("Create, import, or connect the first conference.") {
            Button(onClick = onCreate) {
                Text("Add conference")
            }
        }
    }
}

@Composable
private fun LoadingState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun EmptyConferenceWorkspace() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("No update has been loaded yet.", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun UnavailableConferenceState(
    entry: ConferenceListItem?,
    onReload: () -> Unit,
    onLocate: () -> Unit,
    onUnlink: () -> Unit,
) {
    val synchronized = entry?.storageKind == ConferenceListStorageKind.Synchronized
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (synchronized) {
            Icon(Icons.Filled.CloudOff, contentDescription = null, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
        }
        entry?.let { Text(it.name, style = MaterialTheme.typography.headlineSmall) }
        Text(
            when (entry?.availability.takeIf { synchronized }) {
                ConferenceListAvailability.Missing -> "The synchronized file is missing from its saved location."
                ConferenceListAvailability.Invalid -> "The file at the saved location is not the expected synchronized conference."
                ConferenceListAvailability.NewerVersion -> "This synchronized conference requires a newer MunAssign version."
                ConferenceListAvailability.Inaccessible -> "The synchronized file cannot currently be accessed."
                ConferenceListAvailability.Available -> "The synchronized conference could not be loaded."
                null -> "The conference could not be loaded."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        entry?.path?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onReload) { Text("Reload") }
            if (synchronized) {
                Button(onClick = onLocate) { Text("Locate") }
                TextButton(onClick = onUnlink) { Text("Unlink") }
            }
        }
    }
}
