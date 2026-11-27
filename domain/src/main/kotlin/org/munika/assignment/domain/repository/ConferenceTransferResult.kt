package org.munika.assignment.domain.repository

import org.munika.assignment.domain.model.ConferenceId

/** Identifies a committed import or replacement. Catalog updates may still need to be retried. */
data class ConferenceTransferResult(
    val id: ConferenceId,
    val catalogWarning: String? = null,
)
