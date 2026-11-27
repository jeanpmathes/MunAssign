package org.munika.assignment.domain.repository

import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.DelegateId
import org.munika.assignment.domain.model.MymunUpdateFilenameSignatureId

/** Persists organizer-managed filename signatures and preference corrections for MyMUN updates. */
interface MymunUpdateRepository {
    /** Deletes one organizer-trusted MyMUN update filename signature from a conference. */
    suspend fun deleteMymunUpdateFilenameSignature(
        conferenceId: ConferenceId,
        signatureId: MymunUpdateFilenameSignatureId,
    ): Conference

    /** Saves organizer choices for empty MyMUN preference ranks in one transaction. */
    suspend fun savePreferenceCompletions(
        conferenceId: ConferenceId,
        selections: List<PreferenceCompletionSelection>,
    ): Conference

    /** Clears one organizer-completed preference so a later empty update offers it again. */
    suspend fun clearPreferenceCompletion(
        conferenceId: ConferenceId,
        delegateId: DelegateId,
        rank: Int,
    ): Conference

    /** Atomically saves complete corrected preference sequences for the supplied delegates. */
    suspend fun savePreferenceCorrections(
        conferenceId: ConferenceId,
        selections: List<PreferenceCorrectionSelection>,
    ): Conference

    /** Removes every organizer preference completion, empty acknowledgement, and rank correction. */
    suspend fun resetPreferenceCorrections(conferenceId: ConferenceId): Conference
}
