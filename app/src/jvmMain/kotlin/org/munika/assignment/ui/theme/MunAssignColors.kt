package org.munika.assignment.ui.theme

import androidx.compose.ui.graphics.Color

// The status image renderer shares these RGB values with Compose.
internal const val HighSchoolRgb = 0x8E24AA
internal const val WarningTextRgb = 0x8A4A00

internal object MunAssignColors {
    val HighSchool: Color = Color(0xFF000000 or HighSchoolRgb.toLong())
    val UnrankedAssignment: Color = Color(0xFFC2185B)
    val PreferenceCorrection: Color = Color(0xFFE56A00)
    val ExperienceStar: Color = Color(0xFFFFB300)
    val NeedsReview: Color = Color(0xFFF9A825)

    val CautionAccent: Color = Color(0xFFB26A00)
    val WarningText: Color = Color(0xFF000000 or WarningTextRgb.toLong())
    val PendingSlotContainer: Color = Color(0xFFFFF4D6)
    val CautionContainer: Color = Color(0xFFFFE2A8)
    val CautionContent: Color = Color(0xFF4A2B00)
    val SuccessContainer: Color = Color(0xFFDFF5DF)
    val SuccessContent: Color = Color(0xFF163F1A)
    val NoticeContainer: Color = Color(0xFFD8F0F5)
    val NoticeContent: Color = Color(0xFF0B4F66)
    val PaymentTierWarning: Color = Color(0xFFB3261E)
    val InterestContainer: Color = Color(0xFFE0F2F1)
    val InterestContent: Color = Color(0xFF00695C)
    val CapacityAvailable: Color = Color(0xFF2E7D32)
    val CapacityExceeded: Color = Color(0xFFC62828)

    val ExperienceRoleContainer: Color = Color(0xFFE7D7FF)
    val ExperienceRoleContent: Color = Color(0xFF3F146F)
    val HighSchoolRoleContainer: Color = Color(0xFFF0C8F5)
    val HighSchoolRoleContent: Color = Color(0xFF7B1FA2)
    val LanguageRoleContainer: Color = Color(0xFFD6EEDC)
    val LanguageRoleContent: Color = Color(0xFF173F29)
}
