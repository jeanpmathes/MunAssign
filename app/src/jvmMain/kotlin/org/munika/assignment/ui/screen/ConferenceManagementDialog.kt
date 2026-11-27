@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package org.munika.assignment.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestorePage
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import org.munika.assignment.DesktopActions
import org.munika.assignment.domain.model.MymunUpdateFilenameSignature
import org.munika.assignment.ui.screen.component.containerColor
import org.munika.assignment.ui.viewmodel.ConferenceListAvailability
import org.munika.assignment.ui.viewmodel.ConferenceListItem
import org.munika.assignment.ui.viewmodel.ConferenceListStorageKind
import org.munika.assignment.ui.viewmodel.ConferenceManagementController
import org.munika.assignment.ui.viewmodel.MymunUpdateController
import org.munika.assignment.ui.viewmodel.WorkspaceUiState

@Composable
internal fun ConferenceNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Conference name") },
                    singleLine = true,
                    isError = error != null,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(name) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

internal enum class ConferenceManagementAction {
    Reload,
    Export,
    Replace,
    TrustedFilenames,
    ResetPreferenceCorrections,
    Rename,
    MoveToSynchronized,
    Locate,
    Remove,
}

internal data class ConferenceManagementMenuAction(
    val action: ConferenceManagementAction,
    val enabled: Boolean,
)

internal enum class ConferenceAddTab(val label: String) {
    CreateLocal("Create new local"),
    ImportLocal("Import as new"),
    CreateSynchronized("Create new synchronized"),
    ConnectSynchronized("Connect synchronized"),
}

internal fun ConferenceListItem.inlineManagementActions(): List<ConferenceManagementAction> =
    if (
        storageKind == ConferenceListStorageKind.Synchronized &&
        availability == ConferenceListAvailability.Available
    ) {
        listOf(ConferenceManagementAction.Reload)
    } else {
        emptyList()
    }

internal fun ConferenceListItem.overflowManagementActions(): List<ConferenceManagementMenuAction> {
    val available = availability == ConferenceListAvailability.Available
    return buildList {
        add(ConferenceManagementMenuAction(ConferenceManagementAction.Export, available))
        add(ConferenceManagementMenuAction(ConferenceManagementAction.Replace, available))
        add(ConferenceManagementMenuAction(ConferenceManagementAction.TrustedFilenames, available))
        add(ConferenceManagementMenuAction(ConferenceManagementAction.ResetPreferenceCorrections, available))
        add(ConferenceManagementMenuAction(ConferenceManagementAction.Rename, available))
        add(
            if (storageKind == ConferenceListStorageKind.Local) {
                ConferenceManagementMenuAction(ConferenceManagementAction.MoveToSynchronized, available)
            } else {
                ConferenceManagementMenuAction(ConferenceManagementAction.Locate, enabled = true)
            },
        )
        add(ConferenceManagementMenuAction(ConferenceManagementAction.Remove, enabled = true))
    }
}

@Composable
internal fun ConferenceManagementDialog(
    state: WorkspaceUiState,
    management: ConferenceManagementController,
    updates: MymunUpdateController,
    desktop: DesktopActions,
    onDismiss: () -> Unit,
) {
    val orderedConferences = remember { state.conferenceEntries.toMutableStateList() }
    var addDialogOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ConferenceListItem?>(null) }
    var deleteTarget by remember { mutableStateOf<ConferenceListItem?>(null) }
    var resetPreferenceTarget by remember { mutableStateOf<ConferenceListItem?>(null) }

    LaunchedEffect(state.conferenceEntries) {
        orderedConferences.replaceAll(state.conferenceEntries)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage conferences") },
        text = {
            Column(modifier = Modifier.width(560.dp).fillMaxHeight(0.72f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.management.conferenceActionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(orderedConferences, key = { _, conference -> conference.id }) { index, conference ->
                        ReorderableConferenceRow(
                            conference = conference,
                            index = index,
                            conferences = orderedConferences,
                            reorderEnabled = !state.loading,
                            onRename = {
                                management.clearConferenceActionError()
                                renameTarget = conference
                            },
                            onDelete = {
                                management.clearConferenceActionError()
                                deleteTarget = conference
                            },
                            onExport = {
                                management.clearConferenceActionError()
                                desktop.exportConference(conference.id, conference.name)
                            },
                            onReplace = {
                                management.clearConferenceActionError()
                                desktop.replaceConference(conference.id, conference.name)
                            },
                            onMoveToSynchronized = {
                                desktop.moveConferenceToSynchronized(conference.id, conference.name)
                            },
                            onLocate = { desktop.locateSynchronizedConference(conference.id) },
                            onReload = { management.reloadSynchronizedConference(conference.id) },
                            onManageFilenameSignatures = { management.openTrustedFilenames(conference) },
                            onResetPreferenceCorrections = {
                                management.clearConferenceActionError()
                                resetPreferenceTarget = conference
                            },
                            onMoved = {
                                management.reorderConferences(orderedConferences.map { it.id })
                            },
                        )
                    }
                }
                WithTooltip("Create, import, or connect a conference.") {
                    OutlinedButton(
                        onClick = {
                            management.clearConferenceActionError()
                            addDialogOpen = true
                        },
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add conference")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("OK")
            }
        },
    )

    if (addDialogOpen) {
        AddConferenceDialog(
            error = state.management.conferenceActionError,
            onDismiss = {
                addDialogOpen = false
                management.clearConferenceActionError()
            },
            onCreateLocal = { name ->
                if (management.createConference(name)) addDialogOpen = false
            },
            onImportLocal = {
                addDialogOpen = false
                desktop.importConferenceAsNew()
            },
            onCreateSynchronized = { name ->
                addDialogOpen = false
                desktop.createSynchronizedConference(name)
            },
            onConnectSynchronized = {
                addDialogOpen = false
                desktop.connectSynchronizedConference()
            },
            onClearError = management::clearConferenceActionError,
        )
    }

    renameTarget?.let { conference ->
        ConferenceNameDialog(
            title = "Rename conference",
            confirmLabel = "Rename",
            initialName = conference.name,
            error = state.management.conferenceActionError,
            onDismiss = {
                renameTarget = null
                management.clearConferenceActionError()
            },
            onConfirm = { name ->
                if (management.renameConference(conference.id, name)) {
                    renameTarget = null
                }
            },
        )
    }

    deleteTarget?.let { conference ->
        if (conference.storageKind == ConferenceListStorageKind.Synchronized) {
            RemoveSynchronizedConferenceDialog(
                conferenceName = conference.name,
                canDeleteFile = conference.availability == ConferenceListAvailability.Available,
                onDismiss = { deleteTarget = null },
                onUnlink = {
                    management.unlinkSynchronizedConference(conference.id)
                    deleteTarget = null
                },
                onDeleteFile = {
                    management.deleteSynchronizedConferenceFile(conference.id)
                    deleteTarget = null
                },
            )
        } else {
            DeleteConferenceDialog(
                conferenceName = conference.name,
                onDismiss = { deleteTarget = null },
                onConfirm = {
                    management.deleteConference(conference.id)
                    deleteTarget = null
                },
            )
        }
    }

    state.management.trustedFilenames?.let { filenames ->
        TrustedFilenameSignaturesDialog(
            conferenceName = filenames.conference.name,
            trustedSignatures = filenames.signatures,
            error = state.management.conferenceActionError,
            loading = state.loading,
            onDismiss = management::closeTrustedFilenames,
            onDelete = { signatureId ->
                updates.deleteMymunUpdateFilenameSignature(filenames.conference.id, signatureId)
            },
        )
    }

    resetPreferenceTarget?.let { conference ->
        AlertDialog(
            onDismissRequest = { resetPreferenceTarget = null },
            title = { Text("Reset preference corrections") },
            text = {
                Text(
                    "This removes every filled missing preference, intentional empty choice, and saved ordering " +
                        "correction for ${conference.name}. Raw MyMUN preferences are restored immediately.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        updates.resetPreferenceCorrections(conference.id)
                        resetPreferenceTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { resetPreferenceTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AddConferenceDialog(
    error: String?,
    onDismiss: () -> Unit,
    onCreateLocal: (String) -> Unit,
    onImportLocal: () -> Unit,
    onCreateSynchronized: (String) -> Unit,
    onConnectSynchronized: () -> Unit,
    onClearError: () -> Unit,
) {
    var selectedTab by remember { mutableStateOf(ConferenceAddTab.CreateLocal) }
    var localName by remember { mutableStateOf("") }
    var synchronizedName by remember { mutableStateOf("") }
    val name = if (selectedTab == ConferenceAddTab.CreateLocal) localName else synchronizedName
    val actionEnabled = when (selectedTab) {
        ConferenceAddTab.CreateLocal,
        ConferenceAddTab.CreateSynchronized,
        -> name.isNotBlank()
        ConferenceAddTab.ImportLocal,
        ConferenceAddTab.ConnectSynchronized,
        -> true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add conference") },
        text = {
            Column(modifier = Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                    ConferenceAddTab.entries.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = {
                                if (selectedTab != tab) onClearError()
                                selectedTab = tab
                            },
                            text = {
                                Text(
                                    tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                )
                            },
                        )
                    }
                }
                when (selectedTab) {
                    ConferenceAddTab.CreateLocal -> {
                        Text("Create a new local conference in this MunAssign installation.")
                        OutlinedTextField(
                            value = localName,
                            onValueChange = { localName = it },
                            label = { Text("Conference name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    ConferenceAddTab.ImportLocal -> Text(
                        "Choose a .munassign transfer to import as a detached local conference.",
                    )
                    ConferenceAddTab.CreateSynchronized -> {
                        Text("Create a new synchronized conference, then choose its shared file location.")
                        OutlinedTextField(
                            value = synchronizedName,
                            onValueChange = { synchronizedName = it },
                            label = { Text("Conference name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    ConferenceAddTab.ConnectSynchronized -> Text(
                        "Choose an existing synchronized conference file and keep it linked at that location.",
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                enabled = actionEnabled,
                onClick = {
                    when (selectedTab) {
                        ConferenceAddTab.CreateLocal -> onCreateLocal(localName)
                        ConferenceAddTab.ImportLocal -> onImportLocal()
                        ConferenceAddTab.CreateSynchronized -> onCreateSynchronized(synchronizedName)
                        ConferenceAddTab.ConnectSynchronized -> onConnectSynchronized()
                    }
                },
            ) {
                Text(
                    when (selectedTab) {
                        ConferenceAddTab.CreateLocal -> "Create"
                        ConferenceAddTab.ImportLocal -> "Choose file"
                        ConferenceAddTab.CreateSynchronized -> "Choose location"
                        ConferenceAddTab.ConnectSynchronized -> "Choose file"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun TrustedFilenameSignaturesDialog(
    conferenceName: String,
    trustedSignatures: List<MymunUpdateFilenameSignature>?,
    error: String?,
    loading: Boolean,
    onDismiss: () -> Unit,
    onDelete: (String) -> Unit,
) {
    var deleteTargetId by remember { mutableStateOf<String?>(null) }
    val signatures = trustedSignatures?.sortedByDescending { it.trustedAt }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trusted update filenames - $conferenceName") },
        text = {
            Column(
                modifier = Modifier.width(520.dp).fillMaxHeight(0.65f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "A selected Excel file must match one complete set of parts. " +
                        "Deleting the final set makes the next successful update the new baseline.",
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (signatures == null) {
                    if (error == null) Text("Loading trusted filenames...")
                } else if (signatures.isEmpty()) {
                    Text("No trusted filename parts are stored for this conference.")
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(signatures, key = { _, signature -> signature.id.value }) { _, signature ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    signature.parts.joinToString(" + ") { it.displayValue },
                                    modifier = Modifier.weight(1f),
                                )
                                TooltipIconButton(
                                    tooltip = "Delete this trusted filename",
                                    icon = Icons.Filled.Delete,
                                    onClick = { deleteTargetId = signature.id.value },
                                    enabled = !loading,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("OK")
            }
        },
    )

    deleteTargetId?.let { signatureId ->
        AlertDialog(
            onDismissRequest = { deleteTargetId = null },
            title = { Text("Delete trusted filename") },
            text = { Text("Future update files matching only this set of parts will require confirmation again.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(signatureId)
                        deleteTargetId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetId = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun ReorderableConferenceRow(
    conference: ConferenceListItem,
    index: Int,
    conferences: SnapshotStateList<ConferenceListItem>,
    reorderEnabled: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onReplace: () -> Unit,
    onMoveToSynchronized: () -> Unit,
    onLocate: () -> Unit,
    onReload: () -> Unit,
    onManageFilenameSignatures: () -> Unit,
    onResetPreferenceCorrections: () -> Unit,
    onMoved: () -> Unit,
) {
    var accumulatedDrag by remember { mutableFloatStateOf(0f) }
    var menuOpen by remember(conference.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth()
            .pointerInput(conference.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Release && event.button == PointerButton.Secondary) {
                            event.changes.forEach { it.consume() }
                            menuOpen = true
                        }
                    }
                }
            }
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            Icons.Filled.DragIndicator,
            contentDescription = "Drag to reorder ${conference.name}",
            modifier = Modifier.pointerInput(reorderEnabled, index, conferences.size) {
                if (!reorderEnabled) return@pointerInput
                detectVerticalDragGestures(
                    onDragEnd = { accumulatedDrag = 0f },
                    onDragCancel = { accumulatedDrag = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        accumulatedDrag += dragAmount
                        if (abs(accumulatedDrag) >= 36f) {
                            val direction = if (accumulatedDrag > 0) 1 else -1
                            val target = (index + direction).coerceIn(0, conferences.lastIndex)
                            if (target != index) {
                                conferences.move(index, target)
                                onMoved()
                            }
                            accumulatedDrag = 0f
                        }
                    },
                )
            },
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(conference.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            if (conference.storageKind == ConferenceListStorageKind.Synchronized) {
                Text(
                    when (conference.availability) {
                        ConferenceListAvailability.Available -> "Synchronized"
                        ConferenceListAvailability.Missing -> "Synchronized file missing"
                        ConferenceListAvailability.Invalid -> "Synchronized file invalid"
                        ConferenceListAvailability.NewerVersion -> "Requires newer MunAssign"
                        ConferenceListAvailability.Inaccessible -> "Synchronized file inaccessible"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (conference.availability == ConferenceListAvailability.Available) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                conference.lastLoadedAtEpochMillis?.let { loadedAt ->
                    Text(
                        "Last loaded ${formatLastLoaded(loadedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        if (ConferenceManagementAction.Reload in conference.inlineManagementActions()) {
            TooltipIconButton(
                tooltip = "Reload ${conference.name}",
                icon = Icons.Filled.Refresh,
                onClick = onReload,
                enabled = reorderEnabled,
            )
        }
        Box {
            TooltipIconButton(
                tooltip = "More actions for ${conference.name}",
                icon = Icons.Filled.ArrowDropDown,
                onClick = { menuOpen = true },
                enabled = reorderEnabled,
            )
            ConferenceManagementMenu(
                conference = conference,
                expanded = menuOpen,
                actionsEnabled = reorderEnabled,
                onDismiss = { menuOpen = false },
                onExport = onExport,
                onReplace = onReplace,
                onManageFilenameSignatures = onManageFilenameSignatures,
                onResetPreferenceCorrections = onResetPreferenceCorrections,
                onRename = onRename,
                onMoveToSynchronized = onMoveToSynchronized,
                onLocate = onLocate,
                onRemove = onDelete,
            )
        }
    }
}

@Composable
private fun ConferenceManagementMenu(
    conference: ConferenceListItem,
    expanded: Boolean,
    actionsEnabled: Boolean,
    onDismiss: () -> Unit,
    onExport: () -> Unit,
    onReplace: () -> Unit,
    onManageFilenameSignatures: () -> Unit,
    onResetPreferenceCorrections: () -> Unit,
    onRename: () -> Unit,
    onMoveToSynchronized: () -> Unit,
    onLocate: () -> Unit,
    onRemove: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        conference.overflowManagementActions().forEach { menuAction ->
            if (menuAction.action == ConferenceManagementAction.Remove) {
                HorizontalDivider()
            }
            val label = when (menuAction.action) {
                ConferenceManagementAction.Export -> "Export conference"
                ConferenceManagementAction.Replace -> "Replace from file"
                ConferenceManagementAction.TrustedFilenames -> "Trusted filename signatures"
                ConferenceManagementAction.ResetPreferenceCorrections -> "Reset preference corrections"
                ConferenceManagementAction.Rename -> "Rename conference"
                ConferenceManagementAction.MoveToSynchronized -> "Move to synchronized file"
                ConferenceManagementAction.Locate -> "Locate synchronized file"
                ConferenceManagementAction.Remove -> if (conference.storageKind == ConferenceListStorageKind.Local) {
                    "Delete conference"
                } else {
                    "Remove synchronized conference"
                }
                ConferenceManagementAction.Reload -> error("Reload is an inline conference action.")
            }
            val icon = when (menuAction.action) {
                ConferenceManagementAction.Export -> Icons.Filled.FileUpload
                ConferenceManagementAction.Replace -> Icons.Filled.RestorePage
                ConferenceManagementAction.TrustedFilenames -> Icons.Filled.Verified
                ConferenceManagementAction.ResetPreferenceCorrections -> Icons.Filled.Refresh
                ConferenceManagementAction.Rename -> Icons.Filled.Edit
                ConferenceManagementAction.MoveToSynchronized -> Icons.Filled.CloudUpload
                ConferenceManagementAction.Locate -> Icons.Filled.FolderOpen
                ConferenceManagementAction.Remove -> Icons.Filled.Delete
                ConferenceManagementAction.Reload -> Icons.Filled.Refresh
            }
            val action = when (menuAction.action) {
                ConferenceManagementAction.Export -> onExport
                ConferenceManagementAction.Replace -> onReplace
                ConferenceManagementAction.TrustedFilenames -> onManageFilenameSignatures
                ConferenceManagementAction.ResetPreferenceCorrections -> onResetPreferenceCorrections
                ConferenceManagementAction.Rename -> onRename
                ConferenceManagementAction.MoveToSynchronized -> onMoveToSynchronized
                ConferenceManagementAction.Locate -> onLocate
                ConferenceManagementAction.Remove -> onRemove
                ConferenceManagementAction.Reload -> error("Reload is an inline conference action.")
            }
            val destructive = menuAction.action == ConferenceManagementAction.Remove
            DropdownMenuItem(
                text = {
                    Text(
                        label,
                        color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
                    )
                },
                leadingIcon = {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                enabled = actionsEnabled && menuAction.enabled,
                onClick = {
                    onDismiss()
                    action()
                },
            )
        }
    }
}

@Composable
internal fun ReplaceConferenceDialog(
    conferenceName: String,
    synchronizedTarget: Boolean,
    synchronizedSource: Boolean,
    sourceName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace $conferenceName?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$sourceName will replace all current conference contents.")
                if (synchronizedTarget) {
                    Text("This is a synchronized conference, so the replacement affects every collaborator.")
                }
                if (synchronizedSource) {
                    Text("The source is synchronized. MunAssign will use a detached snapshot and leave that source unchanged.")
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
                revealLabel = "Replace conference",
                confirmLabel = "Replace",
                armTooltip = "Arm conference replacement",
                destructive = true,
                onConfirm = onConfirm,
            )
        },
    )
}

@Composable
private fun DeleteConferenceDialog(
    conferenceName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $conferenceName?") },
        text = {
            Text(
                "This removes the conference and all of its committees, positions, slots, delegates, preferences, answers, comments, delegations, and update history.",
            )
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        dismissButton = {
            ArmedConfirmationAction(
                revealLabel = "Delete conference",
                confirmLabel = "Delete",
                armTooltip = "Arm conference deletion",
                destructive = true,
                onConfirm = onConfirm,
            )
        },
    )
}

private val lastLoadedFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private fun formatLastLoaded(epochMillis: Long): String =
    lastLoadedFormatter.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

@Composable
private fun RemoveSynchronizedConferenceDialog(
    conferenceName: String,
    canDeleteFile: Boolean,
    onDismiss: () -> Unit,
    onUnlink: () -> Unit,
    onDeleteFile: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove $conferenceName?") },
        text = {
            Text(
                if (canDeleteFile) {
                    "Unlink removes only this installation's reference. Deleting the shared file makes it unavailable to every collaborator."
                } else {
                    "The linked file is unavailable. Unlink removes this installation's reference."
                },
            )
        },
        confirmButton = {
            Button(onClick = onUnlink) {
                Text("Unlink from this device")
            }
        },
        dismissButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canDeleteFile) {
                    ArmedConfirmationAction(
                        revealLabel = "Delete shared file",
                        confirmLabel = "Delete file",
                        armTooltip = "Arm shared file deletion",
                        destructive = true,
                        onConfirm = onDeleteFile,
                    )
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
internal fun SynchronizedImportDialog(
    sourceName: String,
    onDismiss: () -> Unit,
    onConnect: () -> Unit,
    onImport: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Synchronized conference selected") },
        text = {
            Text(
                "$sourceName is intended to remain linked at its current location. Connect it to collaborate, or arm importing a detached local copy.",
            )
        },
        confirmButton = {
            Button(onClick = onConnect) {
                Text("Connect instead")
            }
        },
        dismissButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ArmedConfirmationAction(
                    revealLabel = "Import detached copy",
                    confirmLabel = "Import copy",
                    armTooltip = "Arm detached import",
                    onConfirm = onImport,
                )
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}


@Composable
internal fun ArmedConfirmationAction(
    revealLabel: String,
    confirmLabel: String,
    armTooltip: String,
    onConfirm: () -> Unit,
    destructive: Boolean = false,
) {
    var state by remember { mutableStateOf(ArmedConfirmationState()) }
    if (!state.revealed) {
        OutlinedButton(
            onClick = { state = state.reveal() },
            modifier = Modifier.width(176.dp),
        ) {
            Text(revealLabel)
        }
    } else {
        Surface(
            modifier = Modifier.width(176.dp).height(40.dp).offset(y = 3.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(start = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WithTooltip(armTooltip) {
                    Switch(
                        checked = state.armed,
                        onCheckedChange = { armed -> state = state.setArmed(armed) },
                    )
                }
                Button(
                    onClick = onConfirm,
                    enabled = state.confirmationEnabled,
                    colors = if (destructive) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(confirmLabel)
                }
            }
        }
    }
}

private fun SnapshotStateList<ConferenceListItem>.replaceAll(conferences: List<ConferenceListItem>) {
    clear()
    addAll(conferences)
}

private fun SnapshotStateList<ConferenceListItem>.move(from: Int, to: Int) {
    if (from == to) return
    val item = removeAt(from)
    add(to, item)
}
