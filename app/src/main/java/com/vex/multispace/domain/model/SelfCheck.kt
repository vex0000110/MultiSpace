package com.vex.multispace.domain.model

/**
 * One thing this app can actually try on this phone. The list is short on purpose: every entry is
 * an operation that either works or does not, not a reading of a setting.
 */
enum class SelfCheckId {
  DEVICE_OWNER,
  MULTI_USER,
  CREATE_SPACE,
  SPACE_LISTED,
  REMOVE_SPACE,
  SPACE_GONE,
  PROFILE_ANSWER,
  NO_LEFTOVERS,
}

enum class SelfCheckStatus { WAITING, PASSED, FAILED, SKIPPED }

data class SelfCheckLine(
  val id: SelfCheckId,
  val status: SelfCheckStatus,
  /** The app's own error for this step, kept as it came, not rewritten into a friendlier claim. */
  val detail: String? = null,
)

data class SelfCheckReport(
  val lines: List<SelfCheckLine>,
) {
  val failed: Boolean get() = lines.any { it.status == SelfCheckStatus.FAILED }
  val skipped: Boolean get() = lines.any { it.status == SelfCheckStatus.SKIPPED }
}
