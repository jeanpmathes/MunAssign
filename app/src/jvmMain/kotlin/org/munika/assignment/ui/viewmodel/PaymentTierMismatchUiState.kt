package org.munika.assignment.ui.viewmodel

import org.munika.assignment.domain.model.PaymentTierAssessment
import org.munika.assignment.domain.model.PaymentTierFit

data class PaymentTierMismatchUiState(
    val direction: PaymentTierMismatchDirection,
    val acknowledged: Boolean,
)

enum class PaymentTierMismatchDirection {
    ReducedIntoFull,
    FullIntoReduced,
}

internal fun PaymentTierAssessment.toMismatchUiState(): PaymentTierMismatchUiState? {
    val direction = when (fit) {
        PaymentTierFit.ReducedIntoFull -> PaymentTierMismatchDirection.ReducedIntoFull
        PaymentTierFit.FullIntoReduced -> PaymentTierMismatchDirection.FullIntoReduced
        PaymentTierFit.NotApplicable, PaymentTierFit.MissingTier, PaymentTierFit.Match -> return null
    }
    return PaymentTierMismatchUiState(direction, mismatchAcknowledged)
}
