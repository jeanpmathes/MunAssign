package org.munika.assignment.domain.model

/** Identifies and labels a catalog entry without loading its assignment graph. */
data class ConferenceSummary(
    val id: ConferenceId,
    val name: String,
    val displayOrder: Int,
)
