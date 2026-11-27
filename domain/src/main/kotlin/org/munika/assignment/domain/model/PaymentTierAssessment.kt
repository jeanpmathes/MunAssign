package org.munika.assignment.domain.model

/** Non-blocking payment-tier fit and the acknowledgement for the assessed committee. */
class PaymentTierAssessment internal constructor(
    val fit: PaymentTierFit,
    val mismatchAcknowledged: Boolean,
)

/** Payment-tier compatibility for a delegate in a specific committee. */
enum class PaymentTierFit {
    NotApplicable,
    MissingTier,
    Match,
    FullIntoReduced,
    ReducedIntoFull;

    val hasMismatch: Boolean
        get() = this == FullIntoReduced || this == ReducedIntoFull

    val tierKnown: Boolean
        get() = this == Match || hasMismatch
}
