@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package org.munika.assignment.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.pendingAssignmentSwaps
import org.munika.assignment.ui.screen.component.AssignmentBoard
import org.munika.assignment.ui.screen.component.DelegateListPanel
import org.munika.assignment.ui.screen.component.DelegateSidePanel
import org.munika.assignment.ui.screen.component.DelegationOverviewPanel
import org.munika.assignment.ui.screen.component.PendingAssignmentSwapDialog
import org.munika.assignment.ui.screen.dialog.IssueManagerPanel
import org.munika.assignment.ui.viewmodel.AssignmentBoardController
import org.munika.assignment.ui.viewmodel.DelegateController
import org.munika.assignment.ui.viewmodel.DelegatePanelState
import org.munika.assignment.ui.viewmodel.MymunUpdateController
import org.munika.assignment.ui.viewmodel.QuestionController
import org.munika.assignment.ui.viewmodel.QuestionPanelState
import org.munika.assignment.ui.viewmodel.ReservationController
import org.munika.assignment.ui.viewmodel.ReservationPanelState
import org.munika.assignment.ui.viewmodel.WorkspaceUiState
import org.munika.assignment.ui.viewmodel.toAssignmentBoardUiState
import org.munika.assignment.ui.viewmodel.toDelegateDetailUiState
import org.munika.assignment.ui.viewmodel.toDelegateListUiState
import org.munika.assignment.ui.viewmodel.toDelegationOverviewUiState
import org.munika.assignment.ui.viewmodel.toIssueManagerUiState
import org.munika.assignment.ui.viewmodel.toReservationManagerUiState

@Composable
internal fun ConferenceWorkspace(
    conference: Conference,
    state: WorkspaceUiState,
    board: AssignmentBoardController,
    delegates: DelegateController,
    reservations: ReservationController,
    questions: QuestionController,
    updates: MymunUpdateController,
) {
    val swaps = remember(conference) { conference.pendingAssignmentSwaps() }
    var swapDelegateId by remember(conference) { mutableStateOf<String?>(null) }
    val swapDetail = remember(conference, swapDelegateId) {
        conference.toDelegateDetailUiState(swapDelegateId, swaps = swaps)
    }
    if (swapDetail != null && swapDetail.swapOpportunities.isNotEmpty()) {
        PendingAssignmentSwapDialog(
            opportunities = swapDetail.swapOpportunities,
            loading = state.loading,
            onDismiss = { swapDelegateId = null },
            onConfirm = {
                swapDelegateId = null
                board.swapPendingAssignments(it)
            },
        )
    }
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AssignmentBoard(
                board = remember(conference) { conference.toAssignmentBoardUiState(swaps = swaps) },
                loading = state.loading,
                actionError = state.workspaceActionError,
                scrollRequest = state.board.boardScrollRequest,
                onSetCommitteeSlotsPerPosition = board::setCommitteeSlotsPerPosition,
                onSetCommitteeMode = board::setCommitteeMode,
                onSetCommitteePaymentTier = board::setCommitteePaymentTier,
                onSetPositionMappedCommittee = board::setPositionMappedCommittee,
                onAssignDelegateToSlot = board::assignDelegateToSlot,
                onSetPositionPendingAssignments = board::setPositionPendingAssignments,
                onClearPendingSlot = board::clearPendingSlot,
                onOpenDelegateDetail = delegates::openDelegateDetail,
                onOpenSwap = { swapDelegateId = it },
                onOpenReservationManager = { reservations.openReservationManager() },
                onClearActionError = board::clearBoardActionError,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            DelegateListRoute(conference, state.delegates, delegates, board::navigateToBoardPosition)
            DelegationOverviewRoute(conference, state.reservations, state.loading, reservations, delegates::openDelegateDetail)
            IssueManagerRoute(conference, state.questions, questions, delegates)
            conference.toDelegateDetailUiState(state.delegates.selectedDelegateId, swaps = swaps)?.let { detail ->
                val reservationOptions = remember(conference) { conference.toReservationManagerUiState().reservations }
                DelegateSidePanel(
                    detail = detail,
                    loading = state.loading,
                    onOpenSwap = { swapDelegateId = detail.id },
                    onClose = delegates::closeDelegateDetail,
                    onNavigateToPosition = board::navigateToBoardPosition,
                    onDeactivate = delegates::deactivateDelegate,
                    onReactivate = delegates::reactivateDelegate,
                    onAddComment = delegates::addDelegateComment,
                    onUpdateComment = delegates::updateDelegateComment,
                    onDeleteComment = delegates::deleteDelegateComment,
                    reservationOptions = reservationOptions,
                    reservationActionError = state.reservations.delegateReservationActionError,
                    onAssignDelegateReservation = { delegateId, reservationId ->
                        reservations.assignDelegateReservation(conference.id.value, delegateId, reservationId)
                    },
                    onRemoveDelegateReservation = { delegateId ->
                        reservations.removeDelegateReservation(conference.id.value, delegateId)
                    },
                    onOpenNotices = questions::openDelegateNoticeManager,
                    onResolveIssue = questions::resolveAnswerIssue,
                    onUnresolveIssue = questions::unresolveAnswerIssue,
                    onSetPaymentTier = delegates::setDelegatePaymentTier,
                    onAssignDelegateToSlot = { slotId, delegateId ->
                        board.assignDelegateToSlot(slotId, delegateId, false)
                    },
                    conferenceName = conference.name,
                    onResetPreferenceCorrections = { updates.resetPreferenceCorrections(conference.id.value) },
                )
            }
        }
    }
}

@Composable
private fun DelegateListRoute(
    conference: Conference,
    state: DelegatePanelState,
    delegates: DelegateController,
    onNavigateToPosition: (String, String) -> Unit,
) {
    if (!state.delegateListOpen) return
    val controls = state.delegateListControls
    DelegateListPanel(
        list = remember(conference, controls) { conference.toDelegateListUiState(controls) },
        controls = controls,
        onControlsChange = delegates::updateDelegateListControls,
        onApplyPreset = delegates::applyDelegateListPreset,
        onOpenDelegateDetail = delegates::openDelegateDetail,
        onNavigateToPosition = onNavigateToPosition,
        onClose = delegates::closeDelegateList,
    )
}

@Composable
private fun DelegationOverviewRoute(
    conference: Conference,
    state: ReservationPanelState,
    loading: Boolean,
    reservations: ReservationController,
    onOpenDelegateDetail: (String) -> Unit,
) {
    if (!state.delegationOverviewOpen) return
    DelegationOverviewPanel(
        overview = conference.toDelegationOverviewUiState(),
        targetDelegationId = state.delegationOverviewTargetId,
        loading = loading,
        onOpenReservationManager = reservations::openReservationManager,
        onCreateReservation = reservations::openDelegationReservationEditor,
        onSetHighSchoolStatus = reservations::setDelegationHighSchoolStatus,
        onOpenDelegateDetail = onOpenDelegateDetail,
        onClose = reservations::closeDelegationOverview,
    )
}

@Composable
private fun IssueManagerRoute(
    conference: Conference,
    state: QuestionPanelState,
    questions: QuestionController,
    delegates: DelegateController,
) {
    if (!state.noticeManagerOpen) return
    IssueManagerPanel(
        manager = conference.toIssueManagerUiState(delegateId = state.noticeManagerDelegateId),
        onClose = questions::closeNoticeManager,
        onResolve = questions::resolveAnswerIssue,
        onSetDelegatePaymentTier = delegates::setDelegatePaymentTier,
        onUpdateJustification = questions::updateAnswerIssueResolutionJustification,
        onUnresolve = questions::unresolveAnswerIssue,
        onOpenDelegate = delegates::openDelegateDetail,
        onClearFilter = questions::openNoticeManager,
    )
}
