package org.munika.assignment.ui.screen.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munika.assignment.ui.viewmodel.DelegateAnswerIssueUiState
import org.munika.assignment.ui.viewmodel.DelegateAnswerUiState
import org.munika.assignment.ui.viewmodel.DelegateResolvedIssueUiState
import org.munika.assignment.ui.viewmodel.DelegateStatusTone

@Composable
internal fun DelegateAnswersContent(
    answers: List<DelegateAnswerUiState>,
    onOpenIssues: () -> Unit,
    onResolveIssue: (DelegateAnswerIssueUiState) -> Unit,
    onUnresolveIssue: (String) -> Unit,
) {
    if (answers.isEmpty()) {
        Text("No configured answers", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    answers.forEach { answer ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f), RoundedCornerShape(8.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                answer.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                answer.answer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            answer.issues.forEach { issue ->
                AnswerIssuePill(
                    issue = issue,
                    onOpenIssues = onOpenIssues,
                    onResolveIssue = { onResolveIssue(issue) },
                )
            }
            answer.resolvedIssues.forEach { issue -> ResolvedAnswerIssueLine(issue, onOpenIssues, onUnresolveIssue) }
        }
    }
}

@Composable
internal fun DelegateValidationIssueBlock(
    title: String,
    issues: List<DelegateAnswerIssueUiState>,
    resolvedIssues: List<DelegateResolvedIssueUiState>,
    onOpenIssues: () -> Unit,
    onResolveIssue: (DelegateAnswerIssueUiState) -> Unit,
    onUnresolveIssue: (String) -> Unit,
) {
    if (issues.isEmpty() && resolvedIssues.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        issues.forEach { issue ->
            AnswerIssuePill(
                issue = issue,
                onOpenIssues = onOpenIssues,
                onResolveIssue = { onResolveIssue(issue) },
            )
        }
        resolvedIssues.forEach { issue -> ResolvedAnswerIssueLine(issue, onOpenIssues, onUnresolveIssue) }
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
private fun ResolvedAnswerIssueLine(
    issue: DelegateResolvedIssueUiState,
    onOpenIssues: () -> Unit,
    onUnresolveIssue: (String) -> Unit,
) {
    var menuOpen by remember(issue.resolutionId) { mutableStateOf(false) }
    BoardTooltip(issue.justification?.let { "Issue resolved, justification: $it" } ?: "Issue resolved.") {
        Box {
            Text(
                issue.message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough,
                modifier = Modifier
                    .pointerInput(issue.resolutionId) {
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
                    .clickable(onClick = onOpenIssues),
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Reopen") },
                    onClick = {
                        menuOpen = false
                        onUnresolveIssue(issue.resolutionId)
                    },
                    leadingIcon = { Icon(Icons.Filled.Restore, contentDescription = null) },
                )
            }
        }
    }
}

@Composable
internal fun DelegateResolveIssueDialog(
    issue: DelegateAnswerIssueUiState,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit,
) {
    var justification by remember(issue.issueKey) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Resolve issue") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(issue.message)
                OutlinedTextField(
                    value = justification,
                    onValueChange = { justification = it },
                    label = { Text("Justification") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(justification.takeIf { it.isNotBlank() }) }) {
                Text("Resolve")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
private fun AnswerIssuePill(
    issue: DelegateAnswerIssueUiState,
    onOpenIssues: () -> Unit,
    onResolveIssue: () -> Unit,
) {
    val tone = if (issue.isWarning) DelegateStatusTone.Yellow else DelegateStatusTone.Notice
    var menuOpen by remember(issue.issueKey) { mutableStateOf(false) }
    Box {
        Text(
            "${issue.severity}: ${issue.message}",
            style = MaterialTheme.typography.labelSmall,
            color = tone.contentColor(),
            modifier = Modifier
                .background(tone.containerColor(), RoundedCornerShape(999.dp))
                .pointerInput(issue.issueKey) {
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
                .clickable(onClick = onOpenIssues)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Resolve") },
                onClick = {
                    menuOpen = false
                    onResolveIssue()
                },
                leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null) },
            )
        }
    }
}
