@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package org.munika.assignment.ui.screen

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.PaymentStatus
import org.munika.assignment.domain.model.SchoolCapacityBucket
import org.munika.assignment.domain.model.openIssueCounts
import org.munika.assignment.ui.screen.component.containerColor
import org.munika.assignment.ui.screen.component.contentColor
import org.munika.assignment.ui.theme.MunAssignColors
import org.munika.assignment.ui.viewmodel.ConferenceListAvailability
import org.munika.assignment.ui.viewmodel.ConferenceListItem
import org.munika.assignment.ui.viewmodel.ConferenceListStorageKind
import org.munika.assignment.ui.viewmodel.DelegateStatusTone
import org.munika.assignment.ui.viewmodel.WorkspaceUiState

@Composable
internal fun TopBar(
    state: WorkspaceUiState,
    onSelectConference: (String) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenRename: (ConferenceListItem) -> Unit,
    onOpenManagement: () -> Unit,
    onToggleDelegateList: () -> Unit,
    onToggleNoticeManager: () -> Unit,
    onToggleDelegationOverview: () -> Unit,
    onOpenReservationManager: () -> Unit,
    onOpenQuestionConfiguration: () -> Unit,
    onOpenWorkbook: (() -> Unit)? = null,
    onOpenMarkdownExportFolder: () -> Unit,
    onCopyStatusImage: (Conference) -> Unit,
) {
    Surface(shadowElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compact = maxWidth < 1600.dp
            Column {
                TopBarActionRow(
                    state = state,
                    compact = compact,
                    onSelectConference = onSelectConference,
                    onOpenCreate = onOpenCreate,
                    onOpenRename = onOpenRename,
                    onOpenManagement = onOpenManagement,
                    onToggleDelegateList = onToggleDelegateList,
                    onToggleNoticeManager = onToggleNoticeManager,
                    onToggleDelegationOverview = onToggleDelegationOverview,
                    onOpenReservationManager = onOpenReservationManager,
                    onOpenQuestionConfiguration = onOpenQuestionConfiguration,
                    onOpenWorkbook = onOpenWorkbook,
                    onOpenMarkdownExportFolder = onOpenMarkdownExportFolder,
                    onCopyStatusImage = onCopyStatusImage,
                )
                if (compact) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TopBarStatus(state)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBarActionRow(
    state: WorkspaceUiState,
    compact: Boolean,
    onSelectConference: (String) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenRename: (ConferenceListItem) -> Unit,
    onOpenManagement: () -> Unit,
    onToggleDelegateList: () -> Unit,
    onToggleNoticeManager: () -> Unit,
    onToggleDelegationOverview: () -> Unit,
    onOpenReservationManager: () -> Unit,
    onOpenQuestionConfiguration: () -> Unit,
    onOpenWorkbook: (() -> Unit)?,
    onOpenMarkdownExportFolder: () -> Unit,
    onCopyStatusImage: (Conference) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(if (compact) 64.dp else 72.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConferenceDropdown(
                conferences = state.conferenceEntries,
                selectedConferenceId = state.selectedConferenceId,
                enabled = state.conferenceEntries.isNotEmpty() || !state.loading,
                canManage = !state.loading,
                onSelectConference = onSelectConference,
                onOpenCreate = onOpenCreate,
                onOpenRename = onOpenRename,
            )
            TooltipIconButton(
                tooltip = "Manage conferences",
                icon = Icons.AutoMirrored.Filled.EventNote,
                onClick = onOpenManagement,
                enabled = !state.loading,
            )
            TooltipIconButton(
                tooltip = "Open textual exports folder",
                icon = Icons.Filled.FolderOpen,
                onClick = onOpenMarkdownExportFolder,
                enabled = !state.loading,
            )
            TooltipIconButton(
                tooltip = "Copy conference status image",
                icon = Icons.Filled.Image,
                onClick = { state.selectedConference?.let(onCopyStatusImage) },
                enabled = !state.loading && state.selectedConference != null,
            )
        }

        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (compact) {
                TooltipIconButton(
                    tooltip = "Update conference from a MyMUN workbook",
                    icon = Icons.Filled.UploadFile,
                    onClick = { onOpenWorkbook?.invoke() },
                    enabled = !state.loading && state.selectedConference != null && onOpenWorkbook != null,
                )
                TooltipIconButton(
                    tooltip = "Configure application questions",
                    icon = Icons.Filled.Tune,
                    onClick = onOpenQuestionConfiguration,
                    enabled = !state.loading && state.selectedConference?.questions?.isNotEmpty() == true,
                )
            } else {
                WithTooltip("Choose the Excel workbook for this conference update.") {
                    Button(
                        onClick = { onOpenWorkbook?.invoke() },
                        enabled = !state.loading && state.selectedConference != null && onOpenWorkbook != null,
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Update")
                    }
                }
                WithTooltip("Choose how application questions are shown and checked.") {
                    OutlinedButton(
                        onClick = onOpenQuestionConfiguration,
                        enabled = !state.loading && state.selectedConference?.questions?.isNotEmpty() == true,
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Questions")
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val today = LocalDate.now()
            val counts = remember(state.selectedConference, today) { state.selectedConference?.openIssueCounts(today) }
            NoticeIconButton(
                tooltip = if (state.questions.noticeManagerOpen) {
                    "Close issues"
                } else {
                    "Open issues (${counts?.total ?: 0} unresolved)"
                },
                warningCount = counts?.warningCount ?: 0,
                noticeCount = counts?.noticeCount ?: 0,
                onClick = onToggleNoticeManager,
                enabled = !state.loading && state.selectedConference != null,
            )
            TooltipIconButton(
                tooltip = if (state.delegates.delegateListOpen) "Close delegate list" else "Open delegate list",
                icon = Icons.Filled.People,
                onClick = onToggleDelegateList,
                enabled = !state.loading && state.selectedConference != null,
            )
            val unreviewedDelegationCount = state.selectedConference?.delegations?.count { it.needsReview } ?: 0
            DelegationIconButton(
                unreviewedCount = unreviewedDelegationCount,
                open = state.reservations.delegationOverviewOpen,
                onClick = onToggleDelegationOverview,
                enabled = !state.loading && state.selectedConference != null,
            )
            TooltipIconButton(
                tooltip = "Open reservation manager",
                icon = Icons.Filled.ConfirmationNumber,
                onClick = onOpenReservationManager,
                enabled = !state.loading && state.selectedConference != null,
            )
            if (!compact) {
                Spacer(Modifier.width(8.dp))
                TopBarStatus(state)
            }
        }
    }
}

@Composable
private fun TopBarStatus(state: WorkspaceUiState) {
    if (state.loading) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text("Updating", style = MaterialTheme.typography.bodyMedium)
    } else {
        state.selectedConference?.let { ConferenceStats(it) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConferenceDropdown(
    conferences: List<ConferenceListItem>,
    selectedConferenceId: String?,
    enabled: Boolean,
    canManage: Boolean,
    onSelectConference: (String) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenRename: (ConferenceListItem) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = conferences.firstOrNull { it.id == selectedConferenceId }?.name ?: "Select conference"
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text("Conference") },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled).width(200.dp),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize(),
        ) {
            conferences.forEach { conference ->
                DropdownMenuItem(
                    text = {
                        Text(conference.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    onClick = {
                        expanded = false
                        onSelectConference(conference.id)
                    },
                    leadingIcon = if (conference.storageKind == ConferenceListStorageKind.Synchronized) {
                        {
                            Icon(
                                if (conference.availability == ConferenceListAvailability.Available) {
                                    Icons.Filled.Cloud
                                } else {
                                    Icons.Filled.CloudOff
                                },
                                contentDescription = null,
                            )
                        }
                    } else {
                        null
                    },
                    trailingIcon = {
                        TooltipIconButton(
                            tooltip = "Rename ${conference.name}",
                            icon = Icons.Filled.Edit,
                            onClick = {
                                expanded = false
                                onOpenRename(conference)
                            },
                            enabled = canManage && conference.availability == ConferenceListAvailability.Available,
                            modifier = Modifier.size(32.dp),
                        )
                    },
                )
            }
            if (conferences.isNotEmpty()) {
                HorizontalDivider()
            }
            DropdownMenuItem(
                text = { Text("Add conference") },
                enabled = canManage,
                onClick = {
                    expanded = false
                    onOpenCreate()
                },
                trailingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
            )
        }
    }
}

@Composable
private fun ConferenceStats(conference: Conference) {
    val acceptedApplications = conference.delegates.filter { it.profile.isUsableForAssignment }
    val submittedApplications = conference.delegates.count { it.submittedAt != null && !it.profile.isUsableForAssignment }
    val paidApplications = acceptedApplications.count { it.paymentStatus == PaymentStatus.Paid }
    val unpaidApplications = acceptedApplications.count { it.paymentStatus == PaymentStatus.Unpaid }
    val acceptanceCapacity = conference.toAcceptanceCapacityUiState()
    val activePaidDelegates = conference.delegates.count { it.active && it.paymentStatus == PaymentStatus.Paid }
    val assignedActivePaidDelegates = conference.delegates.count {
        it.active && it.paymentStatus == PaymentStatus.Paid && it.currentSlot != null
    }
    val pendingActivePaidDelegates = conference.delegates.count {
        it.active && it.paymentStatus == PaymentStatus.Paid && it.currentSlot?.isPending == true
    }
    val totalSlots = conference.slots.size
    val filledSlots = conference.pendingSlots.size + conference.assignedSlots.size

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        StatGroup(
            label = "Applications",
            value = "${acceptedApplications.size} accepted · $paidApplications/$unpaidApplications paid/unpaid · $submittedApplications submitted",
            tooltip = "Accepted paid delegates can be assigned. Unpaid accepted delegates are counted separately because they are not confirmed for assignment yet.",
        )
        StatGroup(
            label = "Delegates",
            value = "$assignedActivePaidDelegates / $activePaidDelegates assigned · $pendingActivePaidDelegates pending",
            tooltip = "Shows how many active, paid delegates already have a pending or confirmed assignment. Pending assignments still need confirmation in a later update.",
        )
        StatGroup(
            label = "Slots",
            value = "$filledSlots / $totalSlots filled",
            tooltip = "Shows filled assignment places out of all available places. Filled includes pending and confirmed assignments.",
        )
        CapacityStatGroup(acceptanceCapacity)
    }
}

internal data class AcceptanceCapacityUiState(
    val highSchoolCount: Int,
    val universityCount: Int,
)

internal fun Conference.toAcceptanceCapacityUiState(): AcceptanceCapacityUiState {
    val acceptedDelegatesByBucket = delegates
        .filter { it.active && it.profile.isUsableForAssignment }
        .groupingBy { it.capacityBucket }
        .eachCount()
    val highSchool = SchoolCapacityBucket.HighSchool
    val university = SchoolCapacityBucket.University
    return AcceptanceCapacityUiState(
        highSchoolCount = slotsForCapacity(highSchool).size -
            (acceptedDelegatesByBucket[highSchool] ?: 0) - remainingHighSchoolReservationCount,
        universityCount = slotsForCapacity(university).size -
            (acceptedDelegatesByBucket[university] ?: 0) - remainingUniversityReservationCount,
    )
}

@Composable
private fun StatGroup(label: String, value: String, tooltip: String) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CapacityStatGroup(capacity: AcceptanceCapacityUiState) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip {
                Text("Remaining high-school and university places after accepted delegates and reservation holds are counted.")
            }
        },
        state = rememberTooltipState(),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 108.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = "Capacity",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                CapacityValue("${capacity.highSchoolCount} HS", capacity.highSchoolCount)
                Text(
                    "·",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                CapacityValue("${capacity.universityCount} Uni", capacity.universityCount)
            }
        }
    }
}

@Composable
private fun CapacityValue(text: String, value: Int) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (value < 0) MunAssignColors.CapacityExceeded else MunAssignColors.CapacityAvailable,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
internal fun TooltipIconButton(
    tooltip: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = modifier) {
            Icon(icon, contentDescription = tooltip, tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
        }
    }
}

@Composable
private fun NoticeIconButton(
    tooltip: String,
    warningCount: Int,
    noticeCount: Int,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
    ) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onClick, enabled = enabled) {
                Icon(
                    Icons.Filled.Notifications,
                    contentDescription = tooltip,
                    tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                )
            }
            NoticeBadgeRow(
                warningCount = warningCount,
                noticeCount = noticeCount,
                modifier = Modifier.align(Alignment.BottomCenter).padding(top = 27.dp),
            )
        }
    }
}

@Composable
private fun DelegationIconButton(
    unreviewedCount: Int,
    open: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    val tooltip = if (open) {
        "Close delegation overview"
    } else if (unreviewedCount > 0) {
        "Open delegation overview ($unreviewedCount new)"
    } else {
        "Open delegation overview"
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
    ) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onClick, enabled = enabled) {
                Icon(
                    Icons.Filled.AccountTree,
                    contentDescription = tooltip,
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                )
            }
            if (unreviewedCount > 0) {
                Box(modifier = Modifier.align(Alignment.BottomCenter).padding(top = 27.dp)) {
                    NoticeCountBadge(
                        count = unreviewedCount,
                        tone = DelegateStatusTone.Yellow,
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeBadgeRow(warningCount: Int, noticeCount: Int, modifier: Modifier = Modifier) {
    if (warningCount == 0 && noticeCount == 0) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (warningCount > 0) {
            NoticeCountBadge(warningCount, DelegateStatusTone.Yellow)
        }
        if (noticeCount > 0) {
            NoticeCountBadge(noticeCount, DelegateStatusTone.Notice)
        }
    }
}

@Composable
private fun NoticeCountBadge(count: Int, tone: DelegateStatusTone) {
    Surface(
        color = tone.containerColor(),
        contentColor = tone.contentColor(),
        shape = RoundedCornerShape(5.dp),
        shadowElevation = 1.dp,
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.widthIn(min = 14.dp).padding(horizontal = 3.dp, vertical = 1.dp),
        )
    }
}


@Composable
internal fun WithTooltip(tooltip: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
    ) {
        content()
    }
}
