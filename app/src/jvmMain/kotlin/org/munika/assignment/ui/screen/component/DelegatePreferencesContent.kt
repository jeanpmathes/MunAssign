package org.munika.assignment.ui.screen.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munika.assignment.ui.theme.MunAssignColors
import org.munika.assignment.ui.viewmodel.DelegateAssignmentOptionsUiState
import org.munika.assignment.ui.viewmodel.DelegatePreferenceUiState
import org.munika.assignment.ui.viewmodel.DelegateStatusChipUiState

@Composable
internal fun DelegatePreferencesContent(
    delegateId: String,
    preferences: List<DelegatePreferenceUiState>,
    assignmentOptions: DelegateAssignmentOptionsUiState?,
    hasPreferenceCorrections: Boolean,
    loading: Boolean,
    onNavigateToPosition: (committeeId: String, positionId: String) -> Unit,
    onAssignDelegateToSlot: (slotId: String) -> Unit,
    onResetPreferenceCorrections: () -> Unit,
) {
    var replacementPreference by remember(delegateId) { mutableStateOf<DelegatePreferenceUiState?>(null) }
    var assignmentChooserOpen by remember(delegateId) { mutableStateOf(false) }
    if (preferences.isEmpty()) {
        Text("No preferences", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        preferences.forEach { preference ->
            PreferenceRow(
                preference = preference,
                assignmentEnabled = assignmentOptions != null && !loading,
                onAssign = {
                    val openSlotId = preference.openSlotId
                    if (openSlotId != null) {
                        onAssignDelegateToSlot(openSlotId)
                    } else if (preference.replaceablePendingSlots.isNotEmpty()) {
                        replacementPreference = preference
                    }
                },
                onNavigateToPosition = onNavigateToPosition,
            )
        }
    }
    if (assignmentOptions?.showAssignOther == true) {
        BoardTooltip(
            if (assignmentOptions.committees.isEmpty()) {
                "No open positions remain in this conference."
            } else {
                "Choose an open position outside this delegate's currently open preferences."
            },
        ) {
            OutlinedButton(
                onClick = { assignmentChooserOpen = true },
                enabled = !loading && assignmentOptions.committees.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Assign other")
            }
        }
    }
    if (hasPreferenceCorrections) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                "*",
                style = MaterialTheme.typography.bodySmall,
                color = MunAssignColors.PreferenceCorrection,
                fontWeight = FontWeight.Bold,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Rank and/or content of preferences corrected during update.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Click here to reset and choose a new correction on the next update.",
                    modifier = Modifier.clickable(enabled = !loading, onClick = onResetPreferenceCorrections),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (loading) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }

    replacementPreference?.let { preference ->
        ReplacePendingPreferenceDialog(
            preference = preference,
            onDismiss = { replacementPreference = null },
            onReplace = { slotId ->
                onAssignDelegateToSlot(slotId)
                replacementPreference = null
            },
        )
    }
    if (assignmentChooserOpen && assignmentOptions != null) {
        DelegateAssignmentChooserDialog(
            committees = assignmentOptions.committees,
            onDismiss = { assignmentChooserOpen = false },
            onAssign = { slotId ->
                onAssignDelegateToSlot(slotId)
                assignmentChooserOpen = false
            },
        )
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
private fun PreferenceRow(
    preference: DelegatePreferenceUiState,
    assignmentEnabled: Boolean,
    onAssign: () -> Unit,
    onNavigateToPosition: (committeeId: String, positionId: String) -> Unit,
) {
    var menuOpen by remember(preference.positionId) { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(preference.status.tone.containerColor().copy(alpha = 0.26f), RoundedCornerShape(8.dp))
                .border(1.dp, preference.status.tone.containerColor().copy(alpha = 0.52f), RoundedCornerShape(8.dp))
                .pointerInput(preference.positionId, assignmentEnabled) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (
                                assignmentEnabled &&
                                event.type == PointerEventType.Release &&
                                event.button == PointerButton.Secondary
                            ) {
                                event.changes.forEach { it.consume() }
                                menuOpen = true
                            }
                        }
                    }
                }
                .clickable { onNavigateToPosition(preference.committeeId, preference.positionId) }
                .padding(9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "#${preference.rank}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = preference.status.tone.contentColor(),
                modifier = Modifier
                    .background(preference.status.tone.containerColor(), RoundedCornerShape(999.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlagAwareText(
                    text = preference.label,
                    flagAssetName = preference.flagAssetName,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                preference.status.detail?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            preference.heartbreakTooltip?.let { tooltip ->
                BoardTooltip(tooltip) {
                    Icon(
                        Icons.Filled.HeartBroken,
                        contentDescription = tooltip,
                        tint = MunAssignColors.UnrankedAssignment,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            BoardTooltip(preference.status.tooltip) {
                DelegateStatusChip(
                    DelegateStatusChipUiState(
                        label = preference.status.label,
                        tone = preference.status.tone,
                        tooltip = preference.status.tooltip,
                    ),
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Assign") },
                enabled = preference.canAssign,
                onClick = {
                    menuOpen = false
                    onAssign()
                },
                leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null) },
            )
        }
    }
}
