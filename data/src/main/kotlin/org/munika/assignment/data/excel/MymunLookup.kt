package org.munika.assignment.data.excel

private val LookupWhitespace = Regex("\\s+")

/** Uses the same name matching for staging a workbook and applying its rows to a conference. */
internal fun normalizeMymunLookup(value: String): String =
    value.trim().replace(LookupWhitespace, " ").lowercase()
