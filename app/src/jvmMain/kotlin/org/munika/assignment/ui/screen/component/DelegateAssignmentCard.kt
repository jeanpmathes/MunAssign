package org.munika.assignment.ui.screen.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munika.assignment.ui.viewmodel.DelegateAnswerIssueUiState
import org.munika.assignment.ui.viewmodel.DelegateAssignmentUiState
import org.munika.assignment.ui.viewmodel.DelegateResolvedIssueUiState
import org.munika.assignment.ui.viewmodel.DelegateStatusTone

@Composable
internal fun DelegateAssignmentCard(
    assignment: DelegateAssignmentUiState?,
    unpaidIssues: List<DelegateAnswerIssueUiState>,
    resolvedUnpaidIssues: List<DelegateResolvedIssueUiState>,
    onNavigateToPosition: (committeeId: String, positionId: String) -> Unit,
    onOpenIssues: () -> Unit,
    onResolveIssue: (DelegateAnswerIssueUiState) -> Unit,
    onUnresolveIssue: (String) -> Unit,
) {
    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)),
        shape = RoundedCornerShape(8.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Assignment", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (assignment == null) {
                Text("Unassigned", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            } else {
                AssignmentLink(
                    primary = assignment.label,
                    flagAssetName = assignment.flagAssetName,
                    secondary = assignment.status,
                    tone = assignment.tone,
                    onClick = { onNavigateToPosition(assignment.committeeId, assignment.positionId) },
                )
            }
            DelegateValidationIssueBlock(
                title = "Checks",
                issues = unpaidIssues,
                resolvedIssues = resolvedUnpaidIssues,
                onOpenIssues = onOpenIssues,
                onResolveIssue = onResolveIssue,
                onUnresolveIssue = onUnresolveIssue,
            )
        }
    }
}

@Composable
private fun AssignmentLink(
    primary: String,
    flagAssetName: String?,
    secondary: String?,
    tone: DelegateStatusTone = DelegateStatusTone.Blue,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tone.containerColor().copy(alpha = 0.34f), RoundedCornerShape(8.dp))
            .border(1.dp, tone.containerColor().copy(alpha = 0.70f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FlagAwareText(
            text = primary,
            flagAssetName = flagAssetName,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        secondary?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = tone.contentColor())
        }
    }
}
