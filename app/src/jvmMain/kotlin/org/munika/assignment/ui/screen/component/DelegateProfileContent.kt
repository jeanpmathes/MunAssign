package org.munika.assignment.ui.screen.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.net.URI
import org.munika.assignment.ui.theme.MunAssignColors
import org.munika.assignment.ui.viewmodel.DelegateAnswerIssueUiState
import org.munika.assignment.ui.viewmodel.DelegateDetailUiState
import org.munika.assignment.ui.viewmodel.DelegateStatusChipUiState

@Composable
internal fun DelegateProfileContent(
    detail: DelegateDetailUiState,
    onOpenIssues: () -> Unit,
    onResolveIssue: (DelegateAnswerIssueUiState) -> Unit,
    onUnresolveIssue: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    if (detail.email == null &&
        detail.phone == null &&
        detail.address == null &&
        detail.nationality == null &&
        detail.age == null &&
        detail.diet == null &&
        detail.experience == null &&
        detail.language == null
    ) {
        if (detail.profileIssues.isEmpty() && detail.resolvedProfileIssues.isEmpty()) {
            Text("No profile details available", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        detail.age?.let {
            BoardTooltip(it.dateOfBirthTooltip) {
                MetricBlock("Age", it.label, Modifier.weight(1f))
            }
        }
        detail.nationality?.let {
            BoardTooltip("Nationality from the application.") {
                MetricBlock("Nationality", it, Modifier.weight(1f))
            }
        }
        detail.diet?.let {
            BoardTooltip("Dietary information from the application.") {
                MetricBlock("Diet", it, Modifier.weight(1f))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        detail.experience?.let { experience ->
            BoardTooltip(experience.tooltip) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Experience", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(experience.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        repeat(experience.starCount) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = null,
                                tint = MunAssignColors.ExperienceStar,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
        detail.language?.let { language ->
            BoardTooltip(language.tooltip) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Language", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DelegateStatusChip(
                        DelegateStatusChipUiState(
                            label = language.label,
                            tone = language.tone,
                            tooltip = language.tooltip,
                        ),
                    )
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        detail.email?.let {
            BoardTooltip("Email address from the application.") {
                EmailBlock(
                    email = it,
                    modifier = Modifier.weight(1f),
                    onClick = { uriHandler.openUri(URI("mailto", it, null).toString()) },
                )
            }
        }
        detail.phone?.let {
            BoardTooltip("Phone number from the application.") {
                MetricBlock("Phone", it, Modifier.weight(1f))
            }
        }
    }
    detail.address?.let {
        BoardTooltip("Address from the application profile.") {
            MetricBlock("Address", it, Modifier.fillMaxWidth())
        }
    }
    DelegateValidationIssueBlock(
        title = "Checks",
        issues = detail.profileIssues,
        resolvedIssues = detail.resolvedProfileIssues,
        onOpenIssues = onOpenIssues,
        onResolveIssue = onResolveIssue,
        onUnresolveIssue = onUnresolveIssue,
    )
}

@Composable
private fun MetricBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmailBlock(email: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Email", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            email,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onClick),
        )
    }
}
