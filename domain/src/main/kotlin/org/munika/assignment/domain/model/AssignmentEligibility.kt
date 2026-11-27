package org.munika.assignment.domain.model

/** Eligibility for an organizer-created assignment, with the first applicable failure. */
enum class AssignmentEligibility {
    Eligible,
    Inactive,
    Unpaid,
    UnusableApplicationStatus;

    companion object {
        fun assess(active: Boolean, paid: Boolean, applicationStatus: String?): AssignmentEligibility =
            when {
                !active -> Inactive
                !paid -> Unpaid
                !isUsableApplicationStatus(applicationStatus) -> UnusableApplicationStatus
                else -> Eligible
            }
    }
}
