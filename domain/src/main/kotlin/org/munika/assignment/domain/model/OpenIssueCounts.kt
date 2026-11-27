package org.munika.assignment.domain.model

/** Counts of currently unacknowledged delegate issues by severity. */
data class OpenIssueCounts(
    val warningCount: Int,
    val noticeCount: Int,
) {
    val total: Int
        get() = warningCount + noticeCount
}
