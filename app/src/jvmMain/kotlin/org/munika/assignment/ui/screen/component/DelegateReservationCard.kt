package org.munika.assignment.ui.screen.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munika.assignment.ui.viewmodel.DelegateReservationUiState
import org.munika.assignment.ui.viewmodel.ReservationSummaryUiState

private const val ManualReservationSourceLabel = "Manual"

@Composable
internal fun DelegateReservationCard(
    delegateId: String,
    delegateIsHighSchooler: Boolean,
    reservation: DelegateReservationUiState?,
    loading: Boolean,
    options: List<ReservationSummaryUiState>,
    actionError: String?,
    onAssignReservation: (String) -> Unit,
    onRemoveReservation: () -> Unit,
) {
    var selectionDialogOpen by remember(delegateId) { mutableStateOf(false) }
    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(8.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Reservation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (reservation == null) {
                Text("No reservation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                BoardTooltip("Assign this delegate to an existing reservation.") {
                    OutlinedButton(
                        onClick = { selectionDialogOpen = true },
                        enabled = !loading,
                    ) {
                        Text("Assign")
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(reservation.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(reservation.sourceLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BoardTooltip("Choose a different reservation for this delegate.") {
                        OutlinedButton(
                            onClick = { selectionDialogOpen = true },
                            enabled = !loading,
                        ) {
                            Text("Change")
                        }
                    }
                    if (reservation.sourceLabel == ManualReservationSourceLabel) {
                        BoardTooltip("Remove this delegate from the reservation.") {
                            TextButton(
                                onClick = onRemoveReservation,
                                enabled = !loading,
                            ) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
            actionError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (selectionDialogOpen) {
        DelegateReservationSelectionDialog(
            options = options,
            delegateIsHighSchooler = delegateIsHighSchooler,
            currentReservationId = reservation?.id,
            actionError = actionError,
            onDismiss = { selectionDialogOpen = false },
            onSelect = { reservationId ->
                onAssignReservation(reservationId)
                selectionDialogOpen = false
            },
        )
    }
}

@Composable
private fun DelegateReservationSelectionDialog(
    options: List<ReservationSummaryUiState>,
    delegateIsHighSchooler: Boolean,
    currentReservationId: String?,
    actionError: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val sortedOptions = options.sortedWith(
        compareBy<ReservationSummaryUiState> {
            it.disabledReasonFor(delegateIsHighSchooler, currentReservationId) != null
        }.thenBy { it.name },
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select reservation") },
        text = {
            Column(modifier = Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                actionError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                if (options.isEmpty()) {
                    Text("No reservations", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    ) {
                        items(sortedOptions, key = { it.id }) { option ->
                            val disabledReason = option.disabledReasonFor(delegateIsHighSchooler, currentReservationId)
                            DelegateReservationOptionRow(
                                option = option,
                                disabledReason = disabledReason,
                                onSelect = { onSelect(option.id) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun DelegateReservationOptionRow(
    option: ReservationSummaryUiState,
    disabledReason: String?,
    onSelect: () -> Unit,
) {
    BoardTooltip(disabledReason ?: "Assign delegate to ${option.name}.") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .clickable(enabled = disabledReason == null, onClick = onSelect)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(option.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    option.delegationName ?: "Unlinked reservation",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "HS ${option.remainingHighSchoolCount}/${option.highSchoolCount} · Uni ${option.remainingUniversityCount}/${option.universityCount}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (disabledReason == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            disabledReason?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun ReservationSummaryUiState.disabledReasonFor(delegateIsHighSchooler: Boolean, currentReservationId: String?): String? =
    when {
        id == currentReservationId -> "Already assigned"
        delegateIsHighSchooler && remainingHighSchoolCount <= 0 -> "No HS capacity"
        !delegateIsHighSchooler && remainingUniversityCount <= 0 -> "No Uni capacity"
        else -> null
    }
