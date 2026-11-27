package org.munika.assignment.ui.screen.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import org.munika.assignment.ui.viewmodel.DelegateCommentUiState

@Composable
internal fun DelegateCommentsContent(
    delegateId: String,
    comments: List<DelegateCommentUiState>,
    onAddComment: (body: String) -> Unit,
    onUpdateComment: (commentId: String, body: String) -> Unit,
    onDeleteComment: (commentId: String) -> Unit,
    onOpenIssues: () -> Unit,
) {
    var draft by remember(delegateId) { mutableStateOf("") }
    if (comments.isEmpty()) {
        Text("No notes yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        comments.forEach { comment ->
            CommentRow(
                comment = comment,
                onUpdateComment = onUpdateComment,
                onDeleteComment = onDeleteComment,
                onOpenIssues = onOpenIssues,
            )
        }
    }
    BoardTooltip("Type a new organizer note and press Enter to add it.") {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("New note") },
            modifier = Modifier.fillMaxWidth().onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && event.key == Key.Enter && draft.isNotBlank()) {
                    onAddComment(draft)
                    draft = ""
                    true
                } else {
                    false
                }
            },
            singleLine = true,
        )
    }
}

@Composable
private fun CommentRow(
    comment: DelegateCommentUiState,
    onUpdateComment: (commentId: String, body: String) -> Unit,
    onDeleteComment: (commentId: String) -> Unit,
    onOpenIssues: () -> Unit,
) {
    var editing by remember(comment.id) { mutableStateOf(false) }
    var editBody by remember(comment.id, comment.body) { mutableStateOf(comment.body) }
    var deleteDialogOpen by remember(comment.id) { mutableStateOf(false) }

    Card(
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(8.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (editing) {
                OutlinedTextField(value = editBody, onValueChange = { editBody = it }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onUpdateComment(comment.id, editBody)
                            editing = false
                        },
                        enabled = editBody.isNotBlank(),
                    ) {
                        Text("Save")
                    }
                    TextButton(onClick = { editing = false }) {
                        Text("Cancel")
                    }
                }
            } else {
                Text(comment.body)
                Text(
                    if (comment.readOnly) {
                        "Resolution justification ${comment.updatedAt}"
                    } else {
                        "Updated ${comment.updatedAt}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!comment.readOnly) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BoardTooltip("Edit this organizer note.") {
                            IconButton(onClick = { editing = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit note", modifier = Modifier.size(16.dp))
                            }
                        }
                        BoardTooltip("Delete this organizer note.") {
                            IconButton(onClick = { deleteDialogOpen = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete note", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BoardTooltip("Open this resolved issue.") {
                            IconButton(onClick = onOpenIssues, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Open resolved issue", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (deleteDialogOpen) {
        AlertDialog(
            onDismissRequest = { deleteDialogOpen = false },
            title = { Text("Delete note?") },
            text = { Text("This removes the organizer note from this delegate.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteComment(comment.id)
                        deleteDialogOpen = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogOpen = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
