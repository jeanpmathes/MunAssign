package org.munika.assignment.ui.screen.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import org.munika.assignment.ui.theme.MunAssignColors
import org.munika.assignment.ui.viewmodel.DelegateStatusTone

@Composable
internal fun DelegateStatusTone.containerColor(): Color =
    when (this) {
        DelegateStatusTone.Green -> MunAssignColors.SuccessContainer
        DelegateStatusTone.Red -> MaterialTheme.colorScheme.errorContainer
        DelegateStatusTone.Blue -> MaterialTheme.colorScheme.primaryContainer
        DelegateStatusTone.Yellow -> MunAssignColors.CautionContainer
        DelegateStatusTone.Notice -> MunAssignColors.NoticeContainer
        DelegateStatusTone.Neutral -> MaterialTheme.colorScheme.surfaceVariant
    }

@Composable
internal fun DelegateStatusTone.contentColor(): Color =
    when (this) {
        DelegateStatusTone.Green -> MunAssignColors.SuccessContent
        DelegateStatusTone.Red -> MaterialTheme.colorScheme.onErrorContainer
        DelegateStatusTone.Blue -> MaterialTheme.colorScheme.onPrimaryContainer
        DelegateStatusTone.Yellow -> MunAssignColors.CautionContent
        DelegateStatusTone.Notice -> MunAssignColors.NoticeContent
        DelegateStatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    }
