package org.munika.assignment.domain.model

/** School level used to group positions, delegates, and reservations for capacity calculations. */
enum class SchoolCapacityBucket {
    HighSchool,
    University;

    companion object {
        /** A mapped position without an effective mode belongs to neither capacity bucket. */
        fun fromEffectiveMode(mode: CommitteeMode?): SchoolCapacityBucket? =
            when (mode) {
                CommitteeMode.HighSchool -> HighSchool
                CommitteeMode.University -> University
                CommitteeMode.Mapped, null -> null
            }
    }
}
