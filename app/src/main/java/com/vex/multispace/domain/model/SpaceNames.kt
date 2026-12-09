package com.vex.multispace.domain.model

/**
 * One rule for space and profile names, shared by the repositories, the screens and the bridge,
 * so the same name cannot be accepted in one place and rejected in another.
 */
object SpaceNames {
  const val MAX_LENGTH = 40

  /** Returns the cleaned name, or null when it cannot be used at all. */
  fun normalize(raw: String?): String? {
    if (raw == null) return null
    val cleaned = raw.replace(CONTROL_CHARACTERS, " ").trim()
    if (cleaned.isEmpty() || cleaned.length > MAX_LENGTH) return null
    return cleaned
  }

  private val CONTROL_CHARACTERS = Regex("[\\r\\n\\t]")
}
