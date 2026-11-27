package org.munika.assignment

import androidx.compose.runtime.Composable
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.ui.screen.MainScreen
import org.munika.assignment.ui.screen.WorkbookDropFeedback
import org.munika.assignment.ui.theme.MunAssignTheme
import org.munika.assignment.ui.viewmodel.MainViewModel

internal data class DesktopActions(
    val createSynchronizedConference: (String) -> Unit,
    val moveConferenceToSynchronized: (String, String) -> Unit,
    val connectSynchronizedConference: () -> Unit,
    val locateSynchronizedConference: (String) -> Unit,
    val openWorkbook: () -> Unit,
    val exportConference: (String, String) -> Unit,
    val importConferenceAsNew: () -> Unit,
    val replaceConference: (String, String) -> Unit,
    val openMarkdownExportFolder: () -> Unit,
    val copyStatusImage: (Conference) -> Result<Unit>,
)

@Composable
internal fun App(
    viewModel: MainViewModel,
    desktop: DesktopActions,
    workbookDropFeedback: WorkbookDropFeedback? = null,
) {
    MunAssignTheme {
        MainScreen(viewModel, desktop, workbookDropFeedback)
    }
}
