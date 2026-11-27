package org.munika.assignment.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DelegateTest {
    @Test
    fun `typed language answer is exposed on delegate`() {
        val conference = Conference(ConferenceId("conference"), "KAMUN", createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH)
        val delegate = Delegate(
            id = DelegateId("delegate"),
            conference = conference,
            name = PersonName("Ada", "Lovelace"),
            email = "ada@example.test",
            profile = DelegateProfile(null, null, null, null, null, null, null, null, null, null),
            paymentStatus = PaymentStatus.Paid,
            isHeadDelegate = false,
        )
        val question = Question(
            id = QuestionId("question-language"),
            questionText = "Question: What is your level of English?",
            role = StandardQuestionRoles.LanguageLevel,
            handling = StandardQuestionHandlingTypes.ExpectedTypedAnswer,
        )

        delegate.answers += QuestionAnswer(
            id = QuestionAnswerId("answer-language"),
            delegate = delegate,
            question = question,
            rawAnswer = " A1/A2 (Beginner) ",
        )

        assertEquals(LanguageLevel.BeginnerA1A2, delegate.languageLevel)
    }

    @Test
    fun `profile issues warn when high school status does not match age`() {
        assertTrue(delegateWithAgeAndHighSchoolStatus(17, HighSchoolerStatus.Yes).profileIssues(Today).isEmpty())
        assertTrue(delegateWithAgeAndHighSchoolStatus(18, HighSchoolerStatus.Yes).profileIssues(Today).isEmpty())
        assertEquals(
            listOf(
                AnswerIssue(
                    message = "Delegate is marked as a high schooler but is 19 years old.",
                    severity = AnswerIssueSeverity.Warning,
                    key = "Warning:profile_high_schooler_over_age",
                ),
            ),
            delegateWithAgeAndHighSchoolStatus(19, HighSchoolerStatus.Yes).profileIssues(Today),
        )
        assertEquals(
            listOf(
                AnswerIssue(
                    message = "Delegate is 17 years old but is not marked as a high schooler.",
                    severity = AnswerIssueSeverity.Warning,
                    key = "Warning:profile_minor_not_high_schooler",
                ),
            ),
            delegateWithAgeAndHighSchoolStatus(17, HighSchoolerStatus.No).profileIssues(Today),
        )
        assertEquals(
            listOf(
                AnswerIssue(
                    message = "Delegate is 17 years old but is not marked as a high schooler.",
                    severity = AnswerIssueSeverity.Warning,
                    key = "Warning:profile_minor_not_high_schooler",
                ),
            ),
            delegateWithAgeAndHighSchoolStatus(17, null).profileIssues(Today),
        )
        assertTrue(delegateWithAgeAndHighSchoolStatus(null, HighSchoolerStatus.Yes).profileIssues(Today).isEmpty())
    }

    @Test
    fun `profile issues warn when language level is beginner`() {
        val delegate = delegateWithLanguageLevel(LanguageLevel.BeginnerA1A2)

        assertEquals(
            listOf(
                AnswerIssue(
                    message = "Delegate language level is A1/A2.",
                    severity = AnswerIssueSeverity.Warning,
                    key = "Warning:profile_low_language_level",
                ),
            ),
            delegate.profileIssues(Today),
        )
    }

    @Test
    fun `profile issues do not warn for non beginner missing or unmapped language levels`() {
        assertTrue(delegateWithLanguageLevel(LanguageLevel.IndependentUserB1B2).profileIssues(Today).isEmpty())
        assertTrue(delegateWithLanguageLevel(LanguageLevel.ProficientUserC1C2).profileIssues(Today).isEmpty())
        assertTrue(delegateWithLanguageLevel(null).profileIssues(Today).isEmpty())
        assertTrue(delegateWithUnmappedLanguageAnswer().profileIssues(Today).isEmpty())
    }

    @Test
    fun `resolved beginner language profile issue is not open`() {
        val delegate = delegateWithLanguageLevel(LanguageLevel.BeginnerA1A2)
        val issue = delegate.profileIssues(Today).single()
        delegate.issueResolutions += AnswerIssueResolution(
            id = AnswerIssueResolutionId("language-resolution"),
            delegate = delegate,
            questionId = null,
            issueKey = issue.key,
            issueMessage = issue.message,
            severity = issue.severity,
            justification = "Language checked manually.",
            resolvedAt = Instant.EPOCH,
        )

        assertTrue(delegate.openProfileIssues(Today).isEmpty())
        assertEquals("Language checked manually.", delegate.resolvedProfileIssues(Today).single().resolution.justification)
    }

    @Test
    fun `application submitted text uses singular day and clamps clock skew to zero`() {
        val conference = Conference(ConferenceId("conference"), "KAMUN", createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH)
        val zoneId = ZoneId.of("UTC")
        val now = Instant.parse("2026-05-15T00:00:00Z")

        fun delegateSubmittedAt(instant: Instant) = Delegate(
            id = DelegateId("delegate"),
            conference = conference,
            name = PersonName("Ada", "Lovelace"),
            email = "ada@example.test",
            profile = DelegateProfile(null, null, null, null, null, null, null, null, null, null),
            paymentStatus = PaymentStatus.Paid,
            isHeadDelegate = false,
            submittedAt = instant,
        )

        assertEquals(
            "Application submitted 1 day ago",
            delegateSubmittedAt(now.minus(1, java.time.temporal.ChronoUnit.DAYS)).applicationSubmittedText(now, zoneId),
        )
        assertEquals(
            "Application submitted 3 days ago",
            delegateSubmittedAt(now.minus(3, java.time.temporal.ChronoUnit.DAYS)).applicationSubmittedText(now, zoneId),
        )
        assertEquals(
            "Application submitted 0 days ago",
            delegateSubmittedAt(now.plus(1, java.time.temporal.ChronoUnit.DAYS)).applicationSubmittedText(now, zoneId),
        )
    }

    @Test
    fun `resolved profile issues stay resolved when age-specific message changes`() {
        val delegate = delegateWithAgeAndHighSchoolStatus(19, HighSchoolerStatus.Yes)
        val issue = delegate.profileIssues(Today).single()
        delegate.issueResolutions += AnswerIssueResolution(
            id = AnswerIssueResolutionId("resolution"),
            delegate = delegate,
            questionId = null,
            issueKey = issue.key,
            issueMessage = issue.message,
            severity = issue.severity,
            justification = "Confirmed manually.",
            resolvedAt = Instant.EPOCH,
        )

        val nextYear = Today.plusYears(1)

        assertTrue(delegate.openProfileIssues(nextYear).isEmpty())
        assertEquals("Delegate is marked as a high schooler but is 20 years old.", delegate.resolvedProfileIssues(nextYear).single().issue.message)
        assertEquals("Confirmed manually.", delegate.resolvedProfileIssues(nextYear).single().resolution.justification)
    }

    @Test
    fun `payment tier issues require a tier only for assignment eligible paid delegates`() {
        val eligiblePaid = paymentTierDelegate("eligible-paid", PaymentStatus.Paid, active = true, applicationStatus = "Accepted")
        val unpaid = paymentTierDelegate("unpaid", PaymentStatus.Unpaid, active = true, applicationStatus = "Accepted")
        val inactive = paymentTierDelegate("inactive", PaymentStatus.Paid, active = false, applicationStatus = "Accepted")
        val submitted = paymentTierDelegate("submitted", PaymentStatus.Paid, active = true, applicationStatus = "Submitted")

        assertEquals(
            listOf(
                AnswerIssue(
                    message = "Paid delegate has no payment tier.",
                    severity = AnswerIssueSeverity.Warning,
                    key = "Warning:payment_tier_missing",
                ),
            ),
            eligiblePaid.paymentTierIssues(),
        )
        assertTrue(unpaid.paymentTierIssues().isEmpty())
        assertTrue(inactive.paymentTierIssues().isEmpty())
        assertTrue(submitted.paymentTierIssues().isEmpty())
        assertEquals(AssignmentEligibility.Eligible, eligiblePaid.assignmentEligibility)
        assertEquals(AssignmentEligibility.Unpaid, unpaid.assignmentEligibility)
        assertEquals(AssignmentEligibility.Inactive, inactive.assignmentEligibility)
        assertEquals(AssignmentEligibility.UnusableApplicationStatus, submitted.assignmentEligibility)
    }

    @Test
    fun `payment tier issues compare every current assignment with its committee tier`() {
        val reducedInFull = assignedPaymentTierDelegate(
            delegateTier = PaymentTier.Reduced,
            committeeTier = PaymentTier.Full,
            assignmentSource = AssignmentSource.Application,
        )
        val fullInReduced = assignedPaymentTierDelegate(
            delegateTier = PaymentTier.Full,
            committeeTier = PaymentTier.Reduced,
            assignmentSource = AssignmentSource.Mymun,
        )

        assertEquals(AnswerIssueSeverity.Warning, reducedInFull.paymentTierIssues().single().severity)
        assertEquals(PaymentTierFit.ReducedIntoFull, reducedInFull.assessAssignmentTo(requireNotNull(reducedInFull.currentPosition)).paymentTier.fit)
        assertEquals(
            "Warning:payment_tier_reduced_in_full:committee-Full",
            reducedInFull.paymentTierIssues().single().key,
        )
        assertEquals(AnswerIssueSeverity.Notice, fullInReduced.paymentTierIssues().single().severity)
        assertEquals(PaymentTierFit.FullIntoReduced, fullInReduced.assessAssignmentTo(requireNotNull(fullInReduced.currentPosition)).paymentTier.fit)
        assertEquals(
            "Notice:payment_tier_full_in_reduced:committee-Reduced",
            fullInReduced.paymentTierIssues().single().key,
        )
    }

    @Test
    fun `school assignment issues warn for non high school delegates in direct and mapped high school positions`() {
        val direct = assignedSchoolLevelDelegate(
            status = HighSchoolerStatus.No,
            mode = CommitteeMode.HighSchool,
            source = AssignmentSource.Application,
        )
        val missingStatus = assignedSchoolLevelDelegate(
            status = null,
            mode = CommitteeMode.HighSchool,
            source = AssignmentSource.Mymun,
        )
        val mapped = assignedSchoolLevelDelegate(
            status = HighSchoolerStatus.No,
            mode = CommitteeMode.Mapped,
            source = AssignmentSource.Application,
            mappedTargetMode = CommitteeMode.HighSchool,
        )

        assertEquals(Delegate.SchoolAssignmentMismatchIssueKey, direct.schoolAssignmentIssues().single().key)
        assertEquals(AnswerIssueSeverity.Warning, direct.schoolAssignmentIssues().single().severity)
        assertEquals(1, missingStatus.schoolAssignmentIssues().size)
        assertEquals(1, mapped.schoolAssignmentIssues().size)
    }

    @Test
    fun `school assignment issues warn whenever delegate and effective position school levels differ`() {
        val highSchoolDelegate = assignedSchoolLevelDelegate(
            status = HighSchoolerStatus.Yes,
            mode = CommitteeMode.University,
            source = AssignmentSource.Application,
        )
        val universityPosition = assignedSchoolLevelDelegate(
            status = HighSchoolerStatus.No,
            mode = CommitteeMode.University,
            source = AssignmentSource.Application,
        )
        val mappedUniversityPosition = assignedSchoolLevelDelegate(
            status = HighSchoolerStatus.Yes,
            mode = CommitteeMode.Mapped,
            source = AssignmentSource.Mymun,
            mappedTargetMode = CommitteeMode.University,
        )
        val incompleteMappedPosition = assignedSchoolLevelDelegate(
            status = HighSchoolerStatus.No,
            mode = CommitteeMode.Mapped,
            source = AssignmentSource.Application,
        )
        val unassigned = delegateWithAgeAndHighSchoolStatus(age = null, status = HighSchoolerStatus.No)

        assertEquals(1, highSchoolDelegate.schoolAssignmentIssues().size)
        assertTrue(universityPosition.schoolAssignmentIssues().isEmpty())
        assertEquals(1, mappedUniversityPosition.schoolAssignmentIssues().size)
        assertTrue(incompleteMappedPosition.schoolAssignmentIssues().isEmpty())
        assertTrue(unassigned.schoolAssignmentIssues().isEmpty())
    }

    @Test
    fun `unpaid assignment warning covers either source regardless of active state`() {
        for (source in AssignmentSource.entries) {
            for (active in listOf(true, false)) {
                for (paymentStatus in PaymentStatus.entries) {
                    val delegate = assignmentDelegate(paymentStatus, source, active)
                    val expected = if (paymentStatus == PaymentStatus.Unpaid) {
                        listOf(
                            AnswerIssue(
                                "Unpaid delegate has an assignment.",
                                AnswerIssueSeverity.Warning,
                                "Warning:unpaid_delegate_assigned",
                            ),
                        )
                    } else {
                        emptyList()
                    }

                    assertEquals(expected, delegate.unpaidAssignmentIssues(), "$paymentStatus $source $active")
                    assertEquals(expected, delegate.openUnpaidAssignmentIssues())
                    requireNotNull(delegate.currentSlot).clearAssignment(Instant.EPOCH)
                    assertTrue(delegate.unpaidAssignmentIssues().isEmpty())
                }
            }
        }
    }

    @Test
    fun `unpaid assignment acknowledgement survives correction and reassignment`() {
        val delegate = assignmentDelegate(PaymentStatus.Unpaid, AssignmentSource.Application, active = false)
        val resolution = AnswerIssueResolution(
            id = AnswerIssueResolutionId("unpaid-resolution"),
            delegate = delegate,
            questionId = null,
            issueKey = "Warning:unpaid_delegate_assigned",
            issueMessage = "Unpaid delegate has an assignment.",
            severity = AnswerIssueSeverity.Warning,
            justification = "Payment arranged.",
            resolvedAt = Instant.EPOCH,
        )
        delegate.issueResolutions += resolution
        val slot = requireNotNull(delegate.currentSlot)
        slot.clearAssignment(Instant.EPOCH)

        assertTrue(delegate.resolvedUnpaidAssignmentIssues().isEmpty())
        assertEquals(listOf(resolution), delegate.issueResolutions)

        val otherPosition = Position(PositionId("other-position"), slot.position.committee, "Germany")
        slot.position.committee.positions += otherPosition
        val otherSlot = Slot(SlotId("other-slot"), otherPosition, 1, Instant.EPOCH)
        otherPosition.slots += otherSlot
        otherSlot.assign(delegate, AssignmentSource.Mymun, Instant.EPOCH)

        assertTrue(delegate.openUnpaidAssignmentIssues().isEmpty())
        assertEquals(resolution, delegate.resolvedUnpaidAssignmentIssues().single().resolution)
    }

    private fun assignmentDelegate(paymentStatus: PaymentStatus, source: AssignmentSource, active: Boolean): Delegate {
        val delegate = paymentTierDelegate("unpaid-assignment", paymentStatus, active, applicationStatus = "Assigned")
        val committee = Committee(CommitteeId("committee"), delegate.conference, "GA", slotsPerPosition = 1)
        delegate.conference.committees += committee
        val position = Position(PositionId("position"), committee, "France")
        committee.positions += position
        val slot = Slot(SlotId("slot"), position, 1, Instant.EPOCH)
        position.slots += slot
        slot.assign(delegate, source, Instant.EPOCH)
        return delegate
    }

    private fun assignedPaymentTierDelegate(
        delegateTier: PaymentTier,
        committeeTier: PaymentTier,
        assignmentSource: AssignmentSource,
    ): Delegate {
        val delegate = paymentTierDelegate(
            suffix = delegateTier.name,
            paymentStatus = PaymentStatus.Paid,
            active = true,
            applicationStatus = "Accepted",
            paymentTier = delegateTier,
        )
        val committee = Committee(
            id = CommitteeId("committee-${committeeTier.name}"),
            conference = delegate.conference,
            mymunName = "Committee ${committeeTier.name}",
            slotsPerPosition = 1,
            paymentTier = committeeTier,
        )
        delegate.conference.committees += committee
        val position = Position(PositionId("position-${committeeTier.name}"), committee, "Position")
        committee.positions += position
        val slot = Slot(SlotId("slot-${committeeTier.name}"), position, 1, Instant.EPOCH)
        position.slots += slot
        slot.assign(delegate, assignmentSource, Instant.EPOCH)
        return delegate
    }

    private fun assignedSchoolLevelDelegate(
        status: HighSchoolerStatus?,
        mode: CommitteeMode,
        source: AssignmentSource,
        mappedTargetMode: CommitteeMode? = null,
    ): Delegate {
        val delegate = delegateWithAgeAndHighSchoolStatus(age = null, status = status)
        val committee = Committee(
            id = CommitteeId("committee-school-$status-$mode-$source-$mappedTargetMode"),
            conference = delegate.conference,
            mymunName = "School committee",
            slotsPerPosition = 1,
            mode = mode,
        )
        delegate.conference.committees += committee
        val position = Position(PositionId("position-school-$status-$mode-$source-$mappedTargetMode"), committee, "Position")
        committee.positions += position
        if (mappedTargetMode != null) {
            val target = Committee(
                id = CommitteeId("mapped-target-$status-$mode-$source-$mappedTargetMode"),
                conference = delegate.conference,
                mymunName = "Mapped target",
                slotsPerPosition = 1,
                mode = mappedTargetMode,
            )
            delegate.conference.committees += target
            position.setMappedCommittee(target)
        }
        val slot = Slot(SlotId("slot-school-$status-$mode-$source-$mappedTargetMode"), position, 1, Instant.EPOCH)
        position.slots += slot
        slot.assign(delegate, source, Instant.EPOCH)
        return delegate
    }

    private fun paymentTierDelegate(
        suffix: String,
        paymentStatus: PaymentStatus,
        active: Boolean,
        applicationStatus: String?,
        paymentTier: PaymentTier? = null,
    ): Delegate {
        val conference = Conference(
            ConferenceId("conference-$suffix"),
            "KAMUN",
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        )
        return Delegate(
            id = DelegateId("delegate-$suffix"),
            conference = conference,
            name = PersonName("Ada", "Lovelace"),
            email = "ada@example.test",
            profile = DelegateProfile(null, null, null, null, null, null, null, null, null, applicationStatus),
            paymentStatus = paymentStatus,
            paymentTier = paymentTier,
            active = active,
            isHeadDelegate = false,
        ).also { conference.delegates += it }
    }

    private fun delegateWithAgeAndHighSchoolStatus(age: Int?, status: HighSchoolerStatus?): Delegate {
        val conference = Conference(ConferenceId("conference-$age-$status"), "KAMUN", createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH)
        val delegate = Delegate(
            id = DelegateId("delegate-$age-$status"),
            conference = conference,
            name = PersonName("Ada", "Lovelace"),
            email = "ada@example.test",
            profile = DelegateProfile(
                country = null,
                city = null,
                streetAddress = null,
                zipCode = null,
                diet = null,
                phone = null,
                nationality = null,
                dateOfBirth = age?.let { Today.minusYears(it.toLong()) },
                delegationNameFromMymun = null,
                applicationStatus = null,
            ),
            paymentStatus = PaymentStatus.Paid,
            isHeadDelegate = false,
        )
        val mappedStatus = status ?: return delegate
        val question = Question(
            id = QuestionId("question-hs-$age-$status"),
            questionText = "High schooler",
            role = StandardQuestionRoles.HighSchoolerStatus,
            handling = StandardQuestionHandlingTypes.ExpectedTypedAnswer,
            mappings = TypedAnswerMappings(highSchooler = listOf(HighSchoolerAnswerMapping("Answer", mappedStatus))),
        )
        delegate.answers += QuestionAnswer(
            id = QuestionAnswerId("answer-hs-$age-$status"),
            delegate = delegate,
            question = question,
            rawAnswer = "Answer",
        )
        return delegate
    }

    private fun delegateWithLanguageLevel(level: LanguageLevel?): Delegate {
        val conference = Conference(ConferenceId("conference-language-$level"), "KAMUN", createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH)
        val delegate = Delegate(
            id = DelegateId("delegate-language-$level"),
            conference = conference,
            name = PersonName("Ada", "Lovelace"),
            email = "ada@example.test",
            profile = DelegateProfile(null, null, null, null, null, null, null, null, null, null),
            paymentStatus = PaymentStatus.Paid,
            isHeadDelegate = false,
        )
        val mappedLevel = level ?: return delegate
        val question = Question(
            id = QuestionId("question-language-$level"),
            questionText = "Language",
            role = StandardQuestionRoles.LanguageLevel,
            handling = StandardQuestionHandlingTypes.ExpectedTypedAnswer,
            mappings = TypedAnswerMappings(languageLevel = listOf(LanguageLevelAnswerMapping("Answer", mappedLevel))),
        )
        delegate.answers += QuestionAnswer(
            id = QuestionAnswerId("answer-language-$level"),
            delegate = delegate,
            question = question,
            rawAnswer = "Answer",
        )
        return delegate
    }

    private fun delegateWithUnmappedLanguageAnswer(): Delegate {
        val delegate = delegateWithLanguageLevel(LanguageLevel.BeginnerA1A2)
        delegate.answers.clear()
        val question = Question(
            id = QuestionId("question-language-unmapped"),
            questionText = "Language",
            role = StandardQuestionRoles.LanguageLevel,
            handling = StandardQuestionHandlingTypes.ExpectedTypedAnswer,
            mappings = TypedAnswerMappings(languageLevel = listOf(LanguageLevelAnswerMapping("Mapped", LanguageLevel.BeginnerA1A2))),
        )
        delegate.answers += QuestionAnswer(
            id = QuestionAnswerId("answer-language-unmapped"),
            delegate = delegate,
            question = question,
            rawAnswer = "Different",
        )
        return delegate
    }

    private companion object {
        val Today: LocalDate = LocalDate.of(2026, 5, 15)
    }
}
