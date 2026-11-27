package org.munika.assignment.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Assignable participant from the MyMUN Delegates sheet.
 *
 * Profile and [paymentStatus] are MyMUN-managed during updates. [paymentTier], comments, active
 * state, pending assignments, and [hasPreferenceCorrections] are organizer-managed state preserved
 * when possible. The correction marker also covers acknowledged empty ranks that have no [Preference].
 */
class Delegate(
    override val id: DelegateId,
    val conference: Conference,
    val name: PersonName,
    val email: String?,
    val profile: DelegateProfile,
    val paymentStatus: PaymentStatus,
    val paymentTier: PaymentTier? = null,
    var active: Boolean = true,
    val isHeadDelegate: Boolean,
    delegation: Delegation? = null,
    val preferences: MutableList<Preference> = mutableListOf(),
    val comments: MutableList<DelegateComment> = mutableListOf(),
    val answers: MutableList<QuestionAnswer> = mutableListOf(),
    val issueResolutions: MutableList<AnswerIssueResolution> = mutableListOf(),
    val createdAtFromMymun: Instant? = null,
    val submittedAt: Instant? = null,
    val hasPreferenceCorrections: Boolean = false,
) : DomainObject<DelegateId> {
    var delegation: Delegation? = null
        internal set

    var reservationLink: ReservationDelegateLink? = null
        internal set

    init {
        delegation?.addDelegate(this)
    }

    val displayName: String
        get() = name.displayName

    val currentSlot: Slot?
        get() = conference.slots.firstOrNull { it.delegate === this }

    val assignmentStatus: AssignmentStatus
        get() = currentSlot?.status ?: AssignmentStatus.Empty

    val currentPosition: Position?
        get() = currentSlot?.position

    /** Whether and why the organizer may make a new assignment for this delegate. */
    val assignmentEligibility: AssignmentEligibility
        get() = AssignmentEligibility.assess(active, paymentStatus == PaymentStatus.Paid, profile.applicationStatus)

    /** Whether the delegate may appear in assignment workflows. */
    val isAssignmentEligible: Boolean
        get() = assignmentEligibility == AssignmentEligibility.Eligible

    fun age(today: LocalDate = LocalDate.now()): Int? =
        profile.dateOfBirth?.let { Period.between(it, today).years }

    fun applicationSubmittedText(now: Instant = Instant.now(), zoneId: ZoneId = ZoneId.systemDefault()): String? {
        val submittedDate = submittedAt?.atZone(zoneId)?.toLocalDate() ?: return null
        val days = ChronoUnit.DAYS.between(submittedDate, now.atZone(zoneId).toLocalDate()).coerceAtLeast(0)
        return if (days == 1L) "Application submitted 1 day ago" else "Application submitted $days days ago"
    }

    fun resolutionFor(questionId: QuestionId?, issue: AnswerIssue): AnswerIssueResolution? =
        issueResolutions.firstOrNull { resolution ->
            resolution.questionId == questionId && resolution.issueKey == issue.key
        }

    val experienceLevel: MunExperienceLevel?
        get() = answers.firstNotNullOfOrNull { answer ->
            answer.question.mapMunExperience(answer.rawAnswer)
        }

    val highSchoolerStatus: HighSchoolerStatus?
        get() = answers.firstNotNullOfOrNull { answer ->
            answer.question.mapHighSchoolerStatus(answer.rawAnswer)
        }

    val isHighSchooler: Boolean
        get() = highSchoolerStatus == HighSchoolerStatus.Yes

    /** Capacity bucket based on the delegate's own school level. */
    val personalSchoolCapacityBucket: SchoolCapacityBucket
        get() = if (isHighSchooler) SchoolCapacityBucket.HighSchool else SchoolCapacityBucket.University

    /** Assigned delegates consume their position's bucket, including unmapped positions with no bucket. */
    val capacityBucket: SchoolCapacityBucket?
        get() {
            val position = currentPosition ?: return personalSchoolCapacityBucket
            return SchoolCapacityBucket.fromEffectiveMode(position.effectiveCommitteeMode)
        }

    val languageLevel: LanguageLevel?
        get() = answers.firstNotNullOfOrNull { answer ->
            answer.question.mapLanguageLevel(answer.rawAnswer)
        }

    fun profileIssues(today: LocalDate = LocalDate.now()): List<AnswerIssue> {
        val issues = mutableListOf<AnswerIssue>()
        if (languageLevel == LanguageLevel.BeginnerA1A2) {
            issues += AnswerIssue(
                message = "Delegate language level is A1/A2.",
                severity = AnswerIssueSeverity.Warning,
                key = ProfileLowLanguageLevelIssueKey,
            )
        }

        val age = age(today) ?: return issues
        when {
            isHighSchooler && age >= 19 -> issues +=
                AnswerIssue(
                    message = "Delegate is marked as a high schooler but is $age years old.",
                    severity = AnswerIssueSeverity.Warning,
                    key = ProfileHighSchoolerOverAgeIssueKey,
                )
            !isHighSchooler && age <= 17 -> issues +=
                AnswerIssue(
                    message = "Delegate is $age years old but is not marked as a high schooler.",
                    severity = AnswerIssueSeverity.Warning,
                    key = ProfileMinorNotHighSchoolerIssueKey,
                )
        }
        return issues
    }

    fun openProfileIssues(today: LocalDate = LocalDate.now()): List<AnswerIssue> =
        profileIssues(today).filterNot { issue -> resolutionFor(questionId = null, issue) != null }

    fun resolvedProfileIssues(today: LocalDate = LocalDate.now()): List<ResolvedAnswerIssue> =
        profileIssues(today).mapNotNull { issue ->
            resolutionFor(questionId = null, issue)?.let { resolution -> ResolvedAnswerIssue(issue, resolution) }
        }

    /** Returns the warning derived when delegate and effective position school levels differ. */
    fun schoolAssignmentIssues(): List<AnswerIssue> {
        val position = currentPosition ?: return emptyList()
        if (schoolLevelFitFor(position) != SchoolLevelFit.Mismatch) return emptyList()
        val message = if (isHighSchooler) {
            "High-school delegate is assigned to university position " +
                "${position.committee.displayName} (${position.displayName})."
        } else {
            "Non-high-school delegate is assigned to high-school position " +
                "${position.committee.displayName} (${position.displayName})."
        }
        return listOf(
            AnswerIssue(
                message = message,
                severity = AnswerIssueSeverity.Warning,
                key = SchoolAssignmentMismatchIssueKey,
            ),
        )
    }

    /** Returns the current unacknowledged school-assignment warning. */
    fun openSchoolAssignmentIssues(): List<AnswerIssue> =
        schoolAssignmentIssues().filter { issue -> resolutionFor(questionId = null, issue) == null }

    /** Returns the acknowledged school-assignment warning while the mismatch is still present. */
    fun resolvedSchoolAssignmentIssues(): List<ResolvedAnswerIssue> =
        schoolAssignmentIssues().mapNotNull { issue ->
            resolutionFor(questionId = null, issue)?.let { resolution -> ResolvedAnswerIssue(issue, resolution) }
        }

    /** Warns for any unpaid slot occupant, including inactive and MyMUN-confirmed delegates. */
    fun unpaidAssignmentIssues(): List<AnswerIssue> =
        if (paymentStatus == PaymentStatus.Unpaid && currentSlot != null) {
            listOf(
                AnswerIssue(
                    message = "Unpaid delegate has an assignment.",
                    severity = AnswerIssueSeverity.Warning,
                    key = UnpaidAssignmentIssueKey,
                ),
            )
        } else {
            emptyList()
        }

    /** Returns the unpaid-assignment warning unless it has been acknowledged. */
    fun openUnpaidAssignmentIssues(): List<AnswerIssue> =
        unpaidAssignmentIssues().filter { issue -> resolutionFor(questionId = null, issue) == null }

    /** Returns the acknowledgement only while the unpaid assignment is still present. */
    fun resolvedUnpaidAssignmentIssues(): List<ResolvedAnswerIssue> =
        unpaidAssignmentIssues().mapNotNull { issue ->
            resolutionFor(questionId = null, issue)?.let { resolution -> ResolvedAnswerIssue(issue, resolution) }
        }

    /** Returns current payment-tier classification and assignment compatibility issues. */
    fun paymentTierIssues(): List<AnswerIssue> {
        if (!isAssignmentEligible) return emptyList()
        if (paymentTier == null) return listOf(
            AnswerIssue(
                message = "Paid delegate has no payment tier.",
                severity = AnswerIssueSeverity.Warning,
                key = PaymentTierMissingIssueKey,
            ),
        )
        val committee = currentPosition?.committee ?: return emptyList()
        return listOfNotNull(paymentTierIssueFor(committee))
    }

    /** Returns the issue that assigning this delegate to [committee] would create, if any. */
    fun paymentTierIssueFor(committee: Committee): AnswerIssue? =
        paymentTierIssueFor(committee, paymentTierFitFor(committee))

    /** Assesses current or proposed tier fit using the same rules as payment-tier issues. */
    fun assessPaymentTierIn(committee: Committee): PaymentTierAssessment {
        val fit = paymentTierFitFor(committee)
        val issue = if (fit.hasMismatch) paymentTierIssueFor(committee, fit) else null
        return PaymentTierAssessment(
            fit = fit,
            mismatchAcknowledged = issue != null && resolutionFor(questionId = null, issue) != null,
        )
    }

    /** Assesses a position without changing the delegate or either assignment. */
    fun assessAssignmentTo(position: Position): AssignmentAssessment =
        AssignmentAssessment(
            eligibility = assignmentEligibility,
            schoolLevelFit = schoolLevelFitFor(position),
            paymentTier = assessPaymentTierIn(position.committee),
        )

    private fun schoolLevelFitFor(position: Position): SchoolLevelFit {
        val bucket = SchoolCapacityBucket.fromEffectiveMode(position.effectiveCommitteeMode)
        return when (bucket) {
            null -> SchoolLevelFit.Unknown
            personalSchoolCapacityBucket -> SchoolLevelFit.Match
            else -> SchoolLevelFit.Mismatch
        }
    }

    private fun paymentTierFitFor(committee: Committee): PaymentTierFit {
        require(committee.conference === conference) { "Committee must belong to the delegate's conference." }
        return when {
            !isAssignmentEligible -> PaymentTierFit.NotApplicable
            paymentTier == null -> PaymentTierFit.MissingTier
            paymentTier == committee.paymentTier -> PaymentTierFit.Match
            paymentTier == PaymentTier.Full -> PaymentTierFit.FullIntoReduced
            else -> PaymentTierFit.ReducedIntoFull
        }
    }

    private fun paymentTierIssueFor(committee: Committee, fit: PaymentTierFit): AnswerIssue? =
        when (fit) {
            PaymentTierFit.NotApplicable, PaymentTierFit.Match -> null
            PaymentTierFit.MissingTier -> AnswerIssue(
                message = "Paid delegate has no payment tier.",
                severity = AnswerIssueSeverity.Warning,
                key = PaymentTierMissingIssueKey,
            )
            PaymentTierFit.ReducedIntoFull ->
                AnswerIssue(
                    message = "Reduced-tier delegate is assigned to Full-tier committee ${committee.displayName}.",
                    severity = AnswerIssueSeverity.Warning,
                key = PaymentTierMismatchIssueKey.reducedIntoFull(committee.id),
                )
            PaymentTierFit.FullIntoReduced ->
                AnswerIssue(
                    message = "Full-tier delegate is assigned to Reduced-tier committee ${committee.displayName}.",
                    severity = AnswerIssueSeverity.Notice,
                key = PaymentTierMismatchIssueKey.fullIntoReduced(committee.id),
                )
        }

    /** Returns unresolved payment issues, always retaining the non-dismissible missing-tier warning. */
    fun openPaymentTierIssues(): List<AnswerIssue> =
        paymentTierIssues().filter { issue ->
            issue.key == PaymentTierMissingIssueKey || resolutionFor(questionId = null, issue) == null
        }

    /** Counts open issues across answers, the delegate's profile, and assignment or payment rules. */
    fun openIssueCounts(today: LocalDate = LocalDate.now()): OpenIssueCounts =
        issueInventory(today).countOpenIssues()

    /** Returns acknowledged assignment mismatches that are still present. */
    fun resolvedPaymentTierIssues(): List<ResolvedAnswerIssue> =
        paymentTierIssues()
            .filterNot { issue -> issue.key == PaymentTierMissingIssueKey }
            .mapNotNull { issue ->
                resolutionFor(questionId = null, issue)?.let { resolution -> ResolvedAnswerIssue(issue, resolution) }
            }

    companion object {
        /** Stable delegate-level key retained across assignment and payment changes. */
        const val UnpaidAssignmentIssueKey = "Warning:unpaid_delegate_assigned"

        /** Stable key for the missing-tier warning used by persistence and inline classification. */
        const val PaymentTierMissingIssueKey = "Warning:payment_tier_missing"

        /** Stable key that lets one acknowledgement follow a delegate across school-level mismatches. */
        const val SchoolAssignmentMismatchIssueKey = "Warning:non_high_school_delegate_in_high_school_position"

        private const val ProfileLowLanguageLevelIssueKey = "Warning:profile_low_language_level"
        private const val ProfileHighSchoolerOverAgeIssueKey = "Warning:profile_high_schooler_over_age"
        private const val ProfileMinorNotHighSchoolerIssueKey = "Warning:profile_minor_not_high_schooler"
    }
}
