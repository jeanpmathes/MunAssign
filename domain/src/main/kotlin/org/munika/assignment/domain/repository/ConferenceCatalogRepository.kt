package org.munika.assignment.domain.repository

import org.munika.assignment.domain.model.Conference
import org.munika.assignment.domain.model.ConferenceId
import org.munika.assignment.domain.model.ConferenceSummary
import org.munika.assignment.domain.model.MymunUpdateFilenameSignature

/** Manages conference identities and ordering, and loads the current conference graph. */
interface ConferenceCatalogRepository {
    /** Lists available conferences in organizer-managed display order. */
    suspend fun listConferences(): List<ConferenceSummary>

    /** Reads the organizer-trusted signatures for one conference without loading its graph. */
    suspend fun listMymunUpdateFilenameSignatures(conferenceId: ConferenceId): List<MymunUpdateFilenameSignature>

    /** Loads the current graph or returns null when the conference is unavailable. */
    suspend fun getConference(conferenceId: ConferenceId): Conference?

    /** Creates an empty conference in the store managed by this repository. */
    suspend fun createConference(name: String): Conference

    /** Changes the visible conference name while retaining its identity. */
    suspend fun renameConference(conferenceId: ConferenceId, newName: String): Conference

    /** Deletes a conference and its owned data. */
    suspend fun deleteConference(conferenceId: ConferenceId)

    /** Persists the supplied complete conference order. */
    suspend fun reorderConferences(conferenceIdsInOrder: List<ConferenceId>)
}
