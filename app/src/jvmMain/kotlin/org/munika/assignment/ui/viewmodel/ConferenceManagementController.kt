package org.munika.assignment.ui.viewmodel

import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.repository.ConferenceCatalogRepository
import org.munika.assignment.domain.repository.ConferenceTransferResult

internal class ConferenceManagementController(
    private val session: ConferenceSession,
    private val repository: ConferenceCatalogRepository,
    private val transfer: ConferenceTransferRunner,
    private val workspace: ConferenceWorkspaceRunner?,
) {
    fun clearConferenceActionError() = session.reportManagementError(null)

    fun createConference(name: String): Boolean {
        if (session.state.value.management.conferenceAdditionInProgress || !validateName(name)) return false
        return addConference { repository.createConference(name.trim()) }
    }

    fun renameConference(conferenceId: String, newName: String): Boolean {
        if (!validateName(newName, conferenceId)) return false
        session.submit {
            val renamed = repository.renameConference(ConferenceId(conferenceId), newName.trim())
            refreshCatalog()
            publishConference(conferenceId, renamed)
            clearConferenceActionError()
        }
        return true
    }

    fun deleteConference(conferenceId: String) {
        if (session.state.value.loading) return
        removeConference(conferenceId) { repository.deleteConference(ConferenceId(conferenceId)) }
    }

    fun reorderConferences(conferenceIdsInOrder: List<String>): Boolean {
        val knownIds = session.state.value.conferenceEntries.map { it.id }
        if (conferenceIdsInOrder.toSet() != knownIds.toSet() || conferenceIdsInOrder.size != knownIds.size) {
            session.reportManagementError("Conference order is out of date. Reopen management and try again.")
            return false
        }
        session.submit {
            repository.reorderConferences(conferenceIdsInOrder.map(::ConferenceId))
            refreshCatalog()
            clearConferenceActionError()
        }
        return true
    }

    fun createSynchronizedConference(name: String, destinationPath: Path): Boolean {
        if (session.state.value.management.conferenceAdditionInProgress || !validateName(name)) return false
        return addConference { requireWorkspace().createSynchronizedConference(name.trim(), destinationPath) }
    }

    fun moveConferenceToSynchronized(conferenceId: String, destinationPath: Path) =
        openConference { requireWorkspace().moveConferenceToSynchronized(conferenceId, destinationPath) }

    fun connectSynchronizedConference(path: Path) =
        addConference { requireWorkspace().connectSynchronizedConference(path) }

    fun locateSynchronizedConference(conferenceId: String, path: Path) =
        openConference { requireWorkspace().locateSynchronizedConference(conferenceId, path) }

    fun reloadSelectedSynchronizedConference() {
        session.state.value.selectedConferenceId?.let(::reloadSynchronizedConference)
    }

    fun reloadSynchronizedConference(conferenceId: String) {
        val state = session.state.value
        val entry = state.conferenceEntries.firstOrNull { it.id == conferenceId } ?: return
        if (entry.storageKind != ConferenceListStorageKind.Synchronized || state.loading) return
        session.submit {
            val conference = requireWorkspace().reloadConference(conferenceId)
            if (conference != null) {
                selectResult(conference)
            } else {
                invalidateConference(conferenceId)
                session.reportManagementError("The synchronized conference is unavailable.")
            }
            refreshCatalog()
        }
    }

    fun unlinkSynchronizedConference(conferenceId: String) =
        removeConference(conferenceId) { requireWorkspace().unlinkSynchronizedConference(conferenceId) }

    fun deleteSynchronizedConferenceFile(conferenceId: String) =
        removeConference(conferenceId) { requireWorkspace().deleteSynchronizedConferenceFile(conferenceId) }

    fun exportConference(conferenceId: String, destinationPath: Path) =
        runTransfer("Conference exported.", "Export failed") {
            transfer.exportConference(conferenceId, destinationPath)
            null
        }

    fun importConferenceAsNew(sourcePath: Path) {
        session.submitConferenceAddition {
            if (workspace?.inspectFile(sourcePath)?.kind == ConferenceFileKind.SynchronizedConference) {
                change { it.copy(pendingSynchronizedImportPath = sourcePath) }
                false
            } else {
                importNow(sourcePath, synchronizedSource = false)
            }
        }
    }

    fun confirmSynchronizedImportAsNew() {
        val path = takeSynchronizedImportPath() ?: return
        session.submitConferenceAddition { importNow(path, synchronizedSource = true) }
    }

    fun connectPendingSynchronizedImport() {
        val path = takeSynchronizedImportPath() ?: return
        connectSynchronizedConference(path)
    }

    fun cancelSynchronizedImport() {
        takeSynchronizedImportPath()
    }

    private fun takeSynchronizedImportPath(): Path? {
        val path = session.state.value.management.pendingSynchronizedImportPath
        change { it.copy(pendingSynchronizedImportPath = null) }
        return path
    }

    fun prepareReplaceConference(conferenceId: String, sourcePath: Path) {
        session.submit {
            val target = session.state.value.conferenceEntries.firstOrNull { it.id == conferenceId } ?: return@submit
            val inspection = workspace?.inspectFile(sourcePath)
            change {
                it.copy(
                    pendingConferenceReplace = PendingConferenceReplace(
                        conferenceId = target.id,
                        conferenceName = target.name,
                        sourcePath = sourcePath,
                        synchronizedTarget = target.storageKind == ConferenceListStorageKind.Synchronized,
                        synchronizedSource = inspection?.kind == ConferenceFileKind.SynchronizedConference,
                    ),
                )
            }
        }
    }

    fun cancelPendingConferenceReplace() = change { it.copy(pendingConferenceReplace = null) }

    fun confirmPendingConferenceReplace() {
        val pending = session.state.value.management.pendingConferenceReplace ?: return
        cancelPendingConferenceReplace()
        runTransfer("Conference replaced.", "Replace failed") {
            val target = session.state.value.conferenceEntries.firstOrNull { it.id == pending.conferenceId }
            require(target != null && (target.storageKind == ConferenceListStorageKind.Synchronized) == pending.synchronizedTarget) {
                "Conference storage changed. Review the replacement again."
            }
            val result = transfer.replaceConference(pending.conferenceId, pending.sourcePath, pending.synchronizedSource)
            refreshCommittedTransfer(result)
        }
    }

    private suspend fun ConferenceSession.Operation.importNow(sourcePath: Path, synchronizedSource: Boolean): Boolean {
        val result = try {
            transfer.importConferenceAsNew(sourcePath, synchronizedSource)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            session.postTransferNotice("Import failed: ${failure.readableMessage()}")
            throw failure
        }
        val warning = refreshCommittedTransfer(result)
        session.postTransferNotice(listOfNotNull("Conference imported.", warning).joinToString(" "))
        // A retry must not duplicate a committed import. A failed refresh is reported separately.
        return true
    }

    private fun runTransfer(
        success: String,
        failurePrefix: String,
        action: suspend ConferenceSession.Operation.() -> String?,
    ) = session.submit { finishTransfer(success, failurePrefix) { action() } }

    private suspend fun ConferenceSession.Operation.refreshCommittedTransfer(result: ConferenceTransferResult): String? {
        val refreshError = try {
            refreshCatalog()
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failure.readableMessage()
        }
        val loadError = try {
            val conference = checkNotNull(reloadConference(result.id.value)) { "The conference is unavailable." }
            selectResult(conference)
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            invalidateConference(result.id.value)
            failure.readableMessage()
        }
        val refreshWarning = listOfNotNull(refreshError, loadError).distinct().takeIf { it.isNotEmpty() }
            ?.joinToString(" ", prefix = "Could not refresh the workspace. ")
        val catalogWarning = result.catalogWarning?.let { "The local catalog could not be saved on the first attempt. $it" }
        return listOfNotNull(refreshWarning, catalogWarning).joinToString(" ").ifEmpty { null }
    }

    private suspend fun finishTransfer(success: String, failurePrefix: String, action: suspend () -> String?) {
        change { it.copy(transferNotice = null, conferenceActionError = null) }
        try {
            val warning = action()
            session.postTransferNotice(listOfNotNull(success, warning).joinToString(" "))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            session.postTransferNotice("$failurePrefix: ${failure.readableMessage()}")
        }
    }

    private fun addConference(action: suspend () -> Conference): Boolean = session.submitConferenceAddition {
        openConferenceNow(action)
        true
    }

    private fun openConference(action: suspend () -> Conference) = session.submit { openConferenceNow(action) }

    private suspend fun ConferenceSession.Operation.openConferenceNow(action: suspend () -> Conference) {
        change { it.copy(conferenceActionError = null, transferNotice = null) }
        val conference = try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            try {
                refreshCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (refreshFailure: Exception) {
                if (refreshFailure !== failure) failure.addSuppressed(refreshFailure)
            }
            throw failure
        }
        refreshCatalog()
        selectResult(conference)
    }

    private fun removeConference(conferenceId: String, action: suspend () -> Unit) = session.submit {
        clearConferenceActionError()
        action()
        handleRemoval(conferenceId)
    }

    private fun validateName(name: String, currentId: String? = null): Boolean {
        val entries = session.state.value.conferenceEntries
        val trimmed = name.trim()
        val current = entries.firstOrNull { it.id == currentId }
        val error = when {
            trimmed.isBlank() -> "Conference name must not be blank."
            trimmed == current?.name?.trim() -> "Enter a different conference name."
            entries.any { it.id != currentId && it.name.trim().equals(trimmed, ignoreCase = true) } ->
                "A conference with this name already exists."
            else -> null
        }
        session.reportManagementError(error)
        return error == null
    }

    private fun requireWorkspace(): ConferenceWorkspaceRunner =
        requireNotNull(workspace) { "Synchronized conferences are unavailable." }

    fun openTrustedFilenames(conference: ConferenceListItem) {
        change { it.copy(trustedFilenames = TrustedFilenamesState(conference), conferenceActionError = null) }
        session.submit {
            try {
                val signatures = repository.listMymunUpdateFilenameSignatures(ConferenceId(conference.id))
                session.publishTrustedFilenames(conference.id, signatures)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                session.reportTrustedFilenameError(conference.id, failure.readableMessage())
            }
        }
    }

    fun closeTrustedFilenames() = change { it.copy(trustedFilenames = null, conferenceActionError = null) }

    private fun change(transform: (ConferenceManagementState) -> ConferenceManagementState) =
        session.changeManagement(transform)
}

internal interface ConferenceTransferRunner {
    suspend fun exportConference(conferenceId: String, destinationPath: Path)

    suspend fun importConferenceAsNew(sourcePath: Path, allowSynchronizedSource: Boolean): ConferenceTransferResult

    suspend fun replaceConference(
        targetConferenceId: String,
        sourcePath: Path,
        allowSynchronizedSource: Boolean,
    ): ConferenceTransferResult
}

internal interface ConferenceWorkspaceRunner {
    suspend fun listEntries(): List<ConferenceListItem>

    suspend fun createSynchronizedConference(name: String, destinationPath: Path): Conference

    suspend fun moveConferenceToSynchronized(conferenceId: String, destinationPath: Path): Conference

    suspend fun connectSynchronizedConference(path: Path): Conference

    suspend fun locateSynchronizedConference(conferenceId: String, path: Path): Conference

    suspend fun unlinkSynchronizedConference(conferenceId: String)

    suspend fun deleteSynchronizedConferenceFile(conferenceId: String)

    suspend fun reloadConference(conferenceId: String): Conference?

    fun inspectFile(path: Path): ConferenceFileInspection

}
