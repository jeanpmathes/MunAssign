package org.munika.assignment.ui.viewmodel

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.munika.assignment.LastSelectedConferenceStore
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.MymunUpdateFilenameSignature
import org.munika.assignment.domain.repository.ConferenceCatalogRepository
import org.munika.assignment.export.MarkdownSafetyExportRunner
import org.munika.assignment.export.MarkdownSafetyExportTrigger

/** Owns conference selection and publishes workspace snapshots in operation submission order. */
internal class ConferenceSession(
    private val repository: ConferenceCatalogRepository,
    private val workspace: ConferenceWorkspaceRunner?,
    private val selectionStore: LastSelectedConferenceStore,
    private val markdownExport: MarkdownSafetyExportRunner,
    private val scope: CoroutineScope,
) {
    private val lock = Any()
    private val mutableState = MutableStateFlow(WorkspaceUiState())
    val state: StateFlow<WorkspaceUiState> = mutableState.asStateFlow()

    private var selectionGeneration = 0L
    private var noticeId = 0L
    private val operations = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val worker = scope.launch {
        for (operation in operations) operation()
    }
    private val shutdownMutex = Mutex()
    private var shutdownWarning: String? = null

    init {
        submit {
            try {
                refreshCatalog()
                val entries = state.value.conferenceEntries
                val saved = selectionStore.load()?.takeIf { id -> entries.any { it.id == id } }
                val initial = synchronized(lock) {
                    if (!matchesCurrentGeneration()) return@synchronized null
                    val id = saved ?: entries.firstOrNull()?.id
                    transition(id, null)
                    Selection(id, selectionGeneration)
                }
                if (initial != null) loadSelection(initial)
                exportMarkdown(MarkdownSafetyExportTrigger.Open)?.let(::postTransferNotice)
            } finally {
                change { it.copy(startupLoading = false) }
            }
        }
    }

    fun selectConference(id: String) {
        synchronized(lock) {
            if (state.value.closing) return
            transition(id, null)
            val selection = Selection(id, selectionGeneration)
            submit { loadSelection(selection) }
        }
    }

    private fun transition(id: String?, conference: Conference?) {
        selectionGeneration++
        mutableState.value = mutableState.value.select(id, conference)
    }

    private suspend fun loadSelection(selection: Selection) {
        if (!isCurrent(selection)) return
        try {
            persistSelection(selection)
            val conference = selection.id?.let { repository.getConference(ConferenceId(it)) }
            synchronized(lock) {
                if (isCurrent(selection)) {
                    change {
                        it.copy(
                            selectedConference = conference,
                            selectionLoading = false,
                        )
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            synchronized(lock) {
                if (isCurrent(selection)) reportManagementError(failure.readableMessage())
            }
        } finally {
            synchronized(lock) {
                if (isCurrent(selection)) change { it.copy(selectionLoading = false) }
            }
        }
        if (workspace != null && isCurrent(selection)) {
            try {
                val entries = workspace.listEntries()
                synchronized(lock) {
                    if (isCurrent(selection)) publishCatalog(entries)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                synchronized(lock) {
                    if (isCurrent(selection)) reportManagementError(failure.readableMessage())
                }
            }
        }
    }

    private fun isCurrent(selection: Selection): Boolean = synchronized(lock) {
        selection.generation == selectionGeneration
    }

    private fun persistSelection(selection: Selection) {
        if (!isCurrent(selection)) return
        try {
            selectionStore.save(selection.id)
        } catch (failure: Exception) {
            synchronized(lock) {
                if (isCurrent(selection)) {
                    reportManagementError("Could not remember the selected conference: ${failure.readableMessage()}")
                }
            }
        }
    }

    private fun change(transform: (WorkspaceUiState) -> WorkspaceUiState) {
        synchronized(lock) { mutableState.value = transform(mutableState.value) }
    }

    fun changeManagement(transform: (ConferenceManagementState) -> ConferenceManagementState) =
        change { it.copy(management = transform(it.management)) }

    fun changeUpdates(transform: (MymunUpdateState) -> MymunUpdateState) =
        change { it.copy(updates = transform(it.updates)) }

    fun changeBoard(transform: (AssignmentBoardState) -> AssignmentBoardState) =
        change { it.copy(board = transform(it.board)) }

    fun changeDelegates(transform: (DelegatePanelState) -> DelegatePanelState) =
        change { it.copy(delegates = transform(it.delegates)) }

    fun changeQuestions(transform: (QuestionPanelState) -> QuestionPanelState) =
        change { it.copy(questions = transform(it.questions)) }

    fun changeReservations(transform: (ReservationPanelState) -> ReservationPanelState) =
        change { it.copy(reservations = transform(it.reservations)) }

    fun selectDelegate(id: String?) = change {
        it.copy(
            delegates = it.delegates.copy(selectedDelegateId = id),
            reservations = it.reservations.copy(delegateReservationActionError = null),
        )
    }

    fun publishTrustedFilenames(id: String, signatures: List<MymunUpdateFilenameSignature>) = changeManagement {
        val target = it.trustedFilenames
        if (target?.conference?.id == id) {
            it.copy(trustedFilenames = target.copy(signatures = signatures), conferenceActionError = null)
        } else {
            it
        }
    }

    fun reportTrustedFilenameError(id: String, message: String) = changeManagement {
        if (it.trustedFilenames?.conference?.id == id) it.copy(conferenceActionError = message) else it
    }

    fun reportManagementError(message: String?) = changeManagement { it.copy(conferenceActionError = message) }

    fun reportWorkspaceError(message: String?) = change { it.copy(workspaceActionError = message) }

    private fun publishCatalog(entries: List<ConferenceListItem>) = change {
        it.copy(conferenceEntries = entries.sortedBy { entry -> entry.displayOrder })
    }

    fun postTransferNotice(message: String) = change {
        it.copy(management = it.management.copy(transferNotice = TransferNotice(nextNoticeId(), message)))
    }

    fun nextNoticeId(): Long = synchronized(lock) { ++noticeId }

    fun submitConferenceAddition(action: suspend Operation.() -> Boolean): Boolean = synchronized(lock) {
        if (state.value.closing || state.value.management.conferenceAdditionInProgress) return@synchronized false
        changeManagement { it.copy(conferenceAdditionInProgress = true, conferenceActionError = null, transferNotice = null) }
        submit {
            var completed = false
            try {
                completed = action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                reportManagementError(failure.readableMessage())
            } finally {
                changeManagement {
                    it.copy(
                        conferenceAdditionInProgress = false,
                        conferenceAdditionCompletedId = it.conferenceAdditionCompletedId + if (completed) 1L else 0L,
                    )
                }
            }
        }
        true
    }

    fun submit(action: suspend Operation.() -> Unit) {
        synchronized(lock) {
            if (state.value.closing) return
            val operation = Operation(selectionGeneration, state.value.selectedConferenceId)
            change { it.copy(outstandingOperations = it.outstandingOperations + 1) }
            val result = operations.trySend {
                try {
                    operation.action()
                } catch (cancelled: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    reportManagementError(cancelled.message ?: "Conference operation was cancelled.")
                } catch (failure: Exception) {
                    reportManagementError(failure.readableMessage())
                } finally {
                    change { it.copy(outstandingOperations = it.outstandingOperations - 1) }
                }
            }
            if (result.isFailure) change { it.copy(outstandingOperations = it.outstandingOperations - 1) }
        }
    }

    fun mutateConference(
        validationFallback: String,
        failurePrefix: String,
        conferenceId: String? = state.value.selectedConferenceId,
        feedback: MutationFeedback = MutationFeedback.Workspace,
        clearOnStart: Boolean = true,
        action: suspend (ConferenceId) -> Conference,
    ) {
        val id = conferenceId ?: return
        submit {
            if (clearOnStart) reportMutationError(id, feedback, null)
            try {
                val conference = action(ConferenceId(id))
                publishMutation(id, conference, feedback)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IllegalArgumentException) {
                reportMutationError(id, feedback, failure.message ?: validationFallback)
            } catch (failure: Exception) {
                val message = "$failurePrefix: ${failure.message ?: failure::class.simpleName.orEmpty()}"
                reportMutationError(id, feedback, message)
            }
        }
    }

    inner class Operation internal constructor(
        private val generation: Long,
        private val originalId: String?,
    ) {
        fun matchesCurrentGeneration(): Boolean = synchronized(lock) { generation == selectionGeneration }

        private fun updateSelection(id: String, transform: (WorkspaceUiState) -> WorkspaceUiState) {
            synchronized(lock) {
                if (generation == selectionGeneration && originalId == id) change(transform)
            }
        }

        fun publishMutation(id: String, conference: Conference, feedback: MutationFeedback) {
            updateSelection(id) {
                val updated = feedback.apply(it.copy(selectedConference = conference, selectionLoading = false), null)
                if (feedback == MutationFeedback.DelegationReservation) {
                    updated.copy(reservations = updated.reservations.copy(delegationReservationDraft = null))
                } else {
                    updated
                }
            }
        }

        fun invalidateConference(id: String) =
            updateSelection(id) { it.copy(selectedConference = null, selectionLoading = false) }

        fun publishConference(id: String, conference: Conference) =
            updateSelection(id) { it.copy(selectedConference = conference, selectionLoading = false) }

        fun reportMutationError(id: String, feedback: MutationFeedback, message: String?) =
            updateSelection(id) { feedback.apply(it, message) }

        fun changeUpdates(id: String, transform: (MymunUpdateState) -> MymunUpdateState) =
            updateSelection(id) { it.copy(updates = transform(it.updates)) }

        fun publishUpdate(id: String, conference: Conference?, transform: (MymunUpdateState) -> MymunUpdateState) =
            updateSelection(id) {
                it.copy(selectedConference = conference, selectionLoading = false, updates = transform(it.updates))
            }

        fun publishSwapResult(id: String, conference: Conference?, error: String?) =
            updateSelection(id) {
                it.copy(selectedConference = conference ?: it.selectedConference, workspaceActionError = error)
            }

        suspend fun selectResult(conference: Conference) {
            val selection = synchronized(lock) {
                if (generation != selectionGeneration) return
                val id = conference.id.value
                if (id == mutableState.value.selectedConferenceId) {
                    change { it.copy(selectedConference = conference, selectionLoading = false) }
                    return
                }
                transition(id, conference)
                Selection(id, selectionGeneration)
            }
            persistSelection(selection)
        }

        suspend fun reloadConference(id: String): Conference? = repository.getConference(ConferenceId(id))

        suspend fun refreshCatalog() {
            val entries = workspace?.listEntries() ?: repository.listConferences().map { conference ->
                ConferenceListItem(
                    id = conference.id.value,
                    name = conference.name,
                    displayOrder = conference.displayOrder,
                    storageKind = ConferenceListStorageKind.Local,
                    availability = ConferenceListAvailability.Available,
                )
            }
            publishCatalog(entries)
        }

        suspend fun handleRemoval(removedId: String) {
            refreshCatalog()
            val selection = synchronized(lock) {
                val current = mutableState.value
                if (current.selectedConferenceId != removedId) return
                val fallback = current.conferenceEntries.firstOrNull()?.id
                transition(fallback, null)
                Selection(fallback, selectionGeneration)
            }
            loadSelection(selection)
        }
    }

    private suspend fun exportMarkdown(trigger: MarkdownSafetyExportTrigger): String? {
        return try {
            val unavailable = state.value.conferenceEntries.count {
                it.storageKind == ConferenceListStorageKind.Synchronized &&
                    it.availability != ConferenceListAvailability.Available
            }
            val conferences = repository.listConferences().mapNotNull { repository.getConference(it.id) }
            val result = markdownExport.exportAll(conferences, trigger)
            if (result.hasFailures || unavailable > 0) {
                buildList {
                    val failures = result.failures.size
                    if (failures == 1) add("Textual safety export failed for 1 conference.")
                    if (failures > 1) add("Textual safety export failed for $failures conferences.")
                    if (unavailable == 1) add("Skipped 1 unavailable synchronized conference.")
                    if (unavailable > 1) add("Skipped $unavailable unavailable synchronized conferences.")
                }.joinToString(" ")
            } else {
                null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            "Textual safety export failed: ${failure.readableMessage()}"
        }
    }

    /**
     * Stops accepting work, drains admitted operations, then gives the final export its own timeout.
     * Both phases run on the session dispatcher while the desktop window stays responsive.
     */
    suspend fun shutdown(
        drainTimeout: Duration = ShutdownDrainTimeout,
        exportTimeout: Duration = ShutdownExportTimeout,
    ): String? = shutdownMutex.withLock {
        synchronized(lock) {
            if (state.value.closing) return@withLock shutdownWarning
            change { it.copy(closing = true) }
            operations.close()
        }
        try {
            val drained = withTimeoutOrNull(drainTimeout) {
                worker.join()
                !worker.isCancelled
            } == true
            shutdownWarning = if (!drained) {
                "Conference operations did not finish during shutdown. The textual safety export was skipped."
            } else {
                val export = scope.async { ShutdownExportResult(exportMarkdown(MarkdownSafetyExportTrigger.Close)) }
                try {
                    val result = withTimeoutOrNull(exportTimeout) { export.await() }
                    if (result == null) {
                        "Textual safety export on close timed out after $exportTimeout."
                    } else {
                        result.warning
                    }
                } catch (cancelled: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    "Textual safety export on close was cancelled."
                }
            }
            shutdownWarning
        } finally {
            scope.cancel()
        }
    }

    private data class ShutdownExportResult(val warning: String?)

    private data class Selection(val id: String?, val generation: Long)

    private companion object {
        val ShutdownDrainTimeout = 30.seconds
        val ShutdownExportTimeout = 5.seconds
    }
}

internal enum class MutationFeedback {
    Workspace,
    QuestionConfiguration,
    ReservationManager,
    DelegateReservation,
    DelegationReservation;

    fun apply(state: WorkspaceUiState, error: String?): WorkspaceUiState = when (this) {
        Workspace -> state.copy(workspaceActionError = error)
        QuestionConfiguration -> state.copy(questions = state.questions.copy(questionConfigurationError = error))
        ReservationManager -> state.copy(reservations = state.reservations.copy(reservationActionError = error))
        DelegateReservation -> state.copy(reservations = state.reservations.copy(delegateReservationActionError = error))
        DelegationReservation -> state.copy(reservations = state.reservations.copy(delegationReservationActionError = error))
    }
}

internal fun Exception.readableMessage(): String =
    message?.takeIf { it.isNotBlank() } ?: "Please check the file and try again."
