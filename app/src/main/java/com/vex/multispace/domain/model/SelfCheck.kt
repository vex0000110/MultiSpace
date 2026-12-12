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

  /** Whether this app is installed inside the space that was just created: what stage 2 hangs on. */
  SPACE_COPY,

  /** Bringing an app into that space. Reported as skipped with the reason when it cannot be done. */
  BRING_APP,
  REMOVE_SPACE,
  SPACE_GONE,
  PROFILE_ANSWER,
  NO_LEFTOVERS,
}

enum class SelfCheckStatus { WAITING, PASSED, FAILED, SKIPPED }

/**
 * Every step the check takes, waiting, in the order it takes them. The screen shows this before the
 * first run so the person knows what is about to happen to their phone, and the runner starts from
 * the same list so the two cannot drift.
 */
fun waitingSelfCheckLines(): List<SelfCheckLine> =
  SelfCheckId.entries.map {
    SelfCheckLine(it, SelfCheckStatus.WAITING)
  }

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
