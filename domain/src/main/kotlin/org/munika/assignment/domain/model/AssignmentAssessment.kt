package org.munika.assignment.domain.model

/** Eligibility and non-blocking fit for a proposed or current assignment. */
class AssignmentAssessment internal constructor(
    val eligibility: AssignmentEligibility,
    val schoolLevelFit: SchoolLevelFit,
    val paymentTier: PaymentTierAssessment,
) {
    val fullyFits: Boolean
        get() = eligibility == AssignmentEligibility.Eligible &&
            schoolLevelFit == SchoolLevelFit.Match && paymentTier.fit == PaymentTierFit.Match
}
