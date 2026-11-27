package org.munika.assignment.ui.screen.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munika.assignment.domain.model.PaymentTier
import org.munika.assignment.ui.theme.MunAssignColors
import org.munika.assignment.ui.viewmodel.DelegateAnswerIssueUiState
import org.munika.assignment.ui.viewmodel.DelegateDetailUiState
import org.munika.assignment.ui.viewmodel.DelegateStatusChipUiState
import org.munika.assignment.ui.viewmodel.DelegateStatusTone
import org.munika.assignment.ui.viewmodel.ReservationSummaryUiState

@Composable
fun DelegateSidePanel(
    detail: DelegateDetailUiState,
    loading: Boolean,
    onClose: () -> Unit,
    onNavigateToPosition: (committeeId: String, positionId: String) -> Unit,
    onDeactivate: (String) -> Unit,
    onReactivate: (String) -> Unit,
    onAddComment: (delegateId: String, body: String) -> Unit,
    onUpdateComment: (commentId: String, body: String) -> Unit,
    onDeleteComment: (commentId: String) -> Unit,
    reservationOptions: List<ReservationSummaryUiState> = emptyList(),
    reservationActionError: String? = null,
    onAssignDelegateReservation: (delegateId: String, reservationId: String) -> Unit = { _, _ -> },
    onRemoveDelegateReservation: (delegateId: String) -> Unit = {},
    onOpenNotices: (delegateId: String) -> Unit,
    onResolveIssue: (delegateId: String, questionId: String?, issueKey: String, justification: String?) -> Unit,
    onUnresolveIssue: (resolutionId: String) -> Unit,
    onSetPaymentTier: (delegateId: String, paymentTier: PaymentTier) -> Unit,
    onAssignDelegateToSlot: (slotId: String, delegateId: String) -> Unit,
    conferenceName: String,
    onResetPreferenceCorrections: () -> Unit,
    onOpenSwap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var deactivateDialogOpen by remember(detail.id) { mutableStateOf(false) }
    var resetPreferenceCorrectionsDialogOpen by remember(detail.id) { mutableStateOf(false) }
    var resolveTarget by remember(detail.id) { mutableStateOf<DelegateAnswerIssueUiState?>(null) }
    var profileExpanded by remember(detail.id) { mutableStateOf(true) }
    var preferencesExpanded by remember(detail.id) { mutableStateOf(true) }
    var answersExpanded by remember(detail.id) { mutableStateOf(false) }
    var commentsExpanded by remember(detail.id) { mutableStateOf(true) }

    Surface(
        modifier = modifier.width(430.dp).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            Header(
                detail = detail,
                loading = loading,
                onSetPaymentTier = { tier -> onSetPaymentTier(detail.id, tier) },
                onClose = onClose,
            )
            HorizontalDivider()
            LazyColumn(
                modifier = Modifier.weight(1f).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    DelegateAssignmentCard(
                        assignment = detail.assignment,
                        unpaidIssues = detail.unpaidAssignmentIssues,
                        resolvedUnpaidIssues = detail.resolvedUnpaidAssignmentIssues,
                        onNavigateToPosition = onNavigateToPosition,
                        onOpenIssues = { onOpenNotices(detail.id) },
                        onResolveIssue = { resolveTarget = it },
                        onUnresolveIssue = onUnresolveIssue,
                    )
                    if (detail.swapOpportunities.isNotEmpty()) {
                        BoardTooltip("Review swaps that give this delegate a ranked preference.") {
                            TextButton(onClick = onOpenSwap, enabled = !loading) {
                                Icon(Icons.Filled.SwapHoriz, contentDescription = null)
                                Text("Review swaps (${detail.swapOpportunities.size})")
                            }
                        }
                    }
                }
                item {
                    DelegateReservationCard(
                        delegateId = detail.id,
                        delegateIsHighSchooler = detail.highSchooler,
                        reservation = detail.reservation,
                        loading = loading,
                        options = reservationOptions,
                        actionError = reservationActionError,
                        onAssignReservation = { reservationId -> onAssignDelegateReservation(detail.id, reservationId) },
                        onRemoveReservation = { onRemoveDelegateReservation(detail.id) },
                    )
                }
                item {
                    FoldableSection(
                        title = "Profile",
                        expanded = profileExpanded,
                        onToggle = { profileExpanded = !profileExpanded },
                        headerContent = {
                            if (detail.profileWarningCount > 0) {
                                CountChip("${detail.profileWarningCount} warnings", DelegateStatusTone.Yellow)
                            }
                            if (detail.profileNoticeCount > 0) {
                                CountChip("${detail.profileNoticeCount} notices", DelegateStatusTone.Notice)
                            }
                            if (detail.resolvedProfileIssueCount > 0) {
                                ResolvedCountText("${detail.resolvedProfileIssueCount} resolved")
                            }
                        },
                    ) {
                        DelegateProfileContent(
                            detail = detail,
                            onOpenIssues = { onOpenNotices(detail.id) },
                            onResolveIssue = { issue -> resolveTarget = issue },
                            onUnresolveIssue = onUnresolveIssue,
                        )
                    }
                }
                item {
                    FoldableSection(
                        title = "Answers",
                        expanded = answersExpanded,
                        onToggle = { answersExpanded = !answersExpanded },
                        headerContent = {
                            if (detail.answerWarningCount > 0) {
                                CountChip("${detail.answerWarningCount} warnings", DelegateStatusTone.Yellow)
                            }
                            if (detail.answerNoticeCount > 0) {
                                CountChip("${detail.answerNoticeCount} notices", DelegateStatusTone.Notice)
                            }
                            if (detail.resolvedAnswerIssueCount > 0) {
                                ResolvedCountText("${detail.resolvedAnswerIssueCount} resolved")
                            }
                        },
                    ) {
                        DelegateAnswersContent(
                            answers = detail.answers,
                            onOpenIssues = { onOpenNotices(detail.id) },
                            onResolveIssue = { issue -> resolveTarget = issue },
                            onUnresolveIssue = onUnresolveIssue,
                        )
                    }
                }
                item {
                    FoldableSection(
                        title = "Preferences",
                        expanded = preferencesExpanded,
                        onToggle = { preferencesExpanded = !preferencesExpanded },
                        titleContent = {
                            if (detail.hasPreferenceCorrections) {
                                Text(
                                    "*",
                                    color = MunAssignColors.PreferenceCorrection,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        },
                    ) {
                        DelegatePreferencesContent(
                            delegateId = detail.id,
                            preferences = detail.preferences,
                            assignmentOptions = detail.assignmentOptions,
                            hasPreferenceCorrections = detail.hasPreferenceCorrections,
                            loading = loading,
                            onNavigateToPosition = onNavigateToPosition,
                            onAssignDelegateToSlot = { slotId -> onAssignDelegateToSlot(slotId, detail.id) },
                            onResetPreferenceCorrections = { resetPreferenceCorrectionsDialogOpen = true },
                        )
                    }
                }
                item {
                    FoldableSection(
                        title = "Comments",
                        expanded = commentsExpanded,
                        onToggle = { commentsExpanded = !commentsExpanded },
                    ) {
                        DelegateCommentsContent(
                            delegateId = detail.id,
                            comments = detail.comments,
                            onAddComment = { body -> onAddComment(detail.id, body) },
                            onUpdateComment = onUpdateComment,
                            onDeleteComment = onDeleteComment,
                            onOpenIssues = { onOpenNotices(detail.id) },
                        )
                    }
                }
            }
            HorizontalDivider()
            ActionFooter(
                detail = detail,
                loading = loading,
                onOpenDeactivateDialog = { deactivateDialogOpen = true },
                onReactivate = onReactivate,
            )
        }
    }

    if (deactivateDialogOpen) {
        AlertDialog(
            onDismissRequest = { deactivateDialogOpen = false },
            title = { Text("Deactivate ${detail.name}?") },
            text = {
                Text("This removes the delegate from assignment and management views and clears any pending assignment. Use this when the delegate should no longer take part in the conference. To undo deactivation, find the delegate in the All view of the delegate list.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeactivate(detail.id)
                        deactivateDialogOpen = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Deactivate")
                }
            },
            dismissButton = {
                TextButton(onClick = { deactivateDialogOpen = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (resetPreferenceCorrectionsDialogOpen) {
        AlertDialog(
            onDismissRequest = { resetPreferenceCorrectionsDialogOpen = false },
            title = { Text("Reset preference corrections") },
            text = {
                Text(
                    "This removes all preference corrections for $conferenceName, not only ${detail.name}. " +
                        "Raw MyMUN preferences are restored immediately, and unresolved blanks will be offered " +
                        "again after the next update.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetPreferenceCorrections()
                        resetPreferenceCorrectionsDialogOpen = false
                    },
                    enabled = !loading,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { resetPreferenceCorrectionsDialogOpen = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    resolveTarget?.let { target ->
        DelegateResolveIssueDialog(
            issue = target,
            onDismiss = { resolveTarget = null },
            onConfirm = { justification ->
                onResolveIssue(detail.id, target.questionId, target.issueKey, justification)
                resolveTarget = null
            },
        )
    }
}

@Composable
private fun Header(
    detail: DelegateDetailUiState,
    loading: Boolean,
    onSetPaymentTier: (PaymentTier) -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    detail.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (detail.active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = if (detail.active) TextDecoration.None else TextDecoration.LineThrough,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                detail.delegation?.let { delegation ->
                    BoardTooltip(delegation.tooltip) {
                        Row(
                            modifier = Modifier.clickable { }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                delegation.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Close delegate panel")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            DelegateStatusChip(detail.paymentStatus)
            detail.paymentTierStatus?.let { status ->
                PaymentTierSelector(
                    status = status,
                    currentTier = detail.paymentTier,
                    enabled = !loading,
                    onSetPaymentTier = onSetPaymentTier,
                )
            }
            detail.applicationStatus?.let { DelegateStatusChip(it) }
            detail.inactiveMarker?.let { DelegateStatusChip(it) }
            if (detail.highSchooler) {
                BoardTooltip("High-school status from the delegate's application answers.") {
                    Icon(
                        Icons.Filled.School,
                        contentDescription = "High-school delegate",
                        tint = MunAssignColors.HighSchool,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            if (detail.isHeadDelegate) {
                DelegateStatusChip(
                    DelegateStatusChipUiState(
                        label = "Head delegate",
                        tone = DelegateStatusTone.Neutral,
                        tooltip = "This delegate is marked as a head delegate in the latest update.",
                    ),
                )
            }
        }
    }
}

@Composable
private fun PaymentTierSelector(
    status: DelegateStatusChipUiState,
    currentTier: PaymentTier?,
    enabled: Boolean,
    onSetPaymentTier: (PaymentTier) -> Unit,
) {
    var expanded by remember(currentTier) { mutableStateOf(false) }
    Box {
        BoardTooltip(status.tooltip) {
            TextButton(onClick = { expanded = true }, enabled = enabled) {
                Text(status.label, fontWeight = FontWeight.SemiBold)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PaymentTier.entries.forEach { tier ->
                DropdownMenuItem(
                    text = { Text(if (tier == PaymentTier.Full) "Full tier" else "Reduced tier") },
                    onClick = {
                        expanded = false
                        if (tier != currentTier) onSetPaymentTier(tier)
                    },
                )
            }
        }
    }
}

@Composable
private fun ActionFooter(
    detail: DelegateDetailUiState,
    loading: Boolean,
    onOpenDeactivateDialog: () -> Unit,
    onReactivate: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        if (detail.active) {
            BoardTooltip(
                if (detail.canDeactivate) {
                    "Deactivate this delegate and remove any pending assignments."
                } else {
                    "Delegates with confirmed assignments cannot be deactivated."
                },
            ) {
                OutlinedButton(
                    onClick = onOpenDeactivateDialog,
                    enabled = !loading && detail.canDeactivate,
                ) {
                    Icon(Icons.Filled.PersonOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Deactivate")
                }
            }
        } else {
            BoardTooltip("Reactivate this delegate for assignment and management.") {
                Button(onClick = { onReactivate(detail.id) }, enabled = !loading) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Reactivate")
                }
            }
        }
    }
}

@Composable
private fun FoldableSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    titleContent: @Composable RowScope.() -> Unit = {},
    headerContent: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            titleContent()
            Spacer(modifier = Modifier.weight(1f))
            headerContent()
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            )
        }
        if (expanded) {
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun ResolvedCountText(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CountChip(label: String, tone: DelegateStatusTone) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = tone.contentColor(),
        modifier = Modifier.background(tone.containerColor(), RoundedCornerShape(999.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
internal fun DelegateStatusChip(chip: DelegateStatusChipUiState) {
    BoardTooltip(chip.tooltip) {
        Text(
            chip.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = chip.tone.contentColor(),
            modifier = Modifier.background(chip.tone.containerColor(), RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
