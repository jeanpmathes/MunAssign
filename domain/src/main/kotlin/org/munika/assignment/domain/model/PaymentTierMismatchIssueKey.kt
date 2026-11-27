package org.munika.assignment.domain.model

/** Persisted identities for payment-tier mismatch acknowledgements scoped to a committee. */
object PaymentTierMismatchIssueKey {
    fun reducedIntoFull(committeeId: CommitteeId): String = ReducedIntoFullPrefix + committeeId.value

    fun fullIntoReduced(committeeId: CommitteeId): String = FullIntoReducedPrefix + committeeId.value

    /** Remaps a transferred committee reference, keeping unrelated or historical keys intact. */
    fun remapCommittee(key: String, remapId: (String) -> String?): String {
        val prefix = when {
            key.startsWith(ReducedIntoFullPrefix) -> ReducedIntoFullPrefix
            key.startsWith(FullIntoReducedPrefix) -> FullIntoReducedPrefix
            else -> return key
        }
        val oldId = key.removePrefix(prefix)
        val newId = remapId(oldId) ?: return key
        return prefix + newId
    }

    private const val ReducedIntoFullPrefix = "Warning:payment_tier_reduced_in_full:"
    private const val FullIntoReducedPrefix = "Notice:payment_tier_full_in_reduced:"
}
