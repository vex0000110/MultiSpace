package com.vex.multispace.domain.model

/**
 * One app the phone had when this space was created, as the personal side knew it.
 *
 * The label travels with it because a package that is not installed here has no label this space
 * can read; without the one the phone sent, the console could only show a package name.
 */
data class PhoneApp(
  val packageName: String,
  val label: String,
)

/** One app inside a space, and whether this space has frozen it. */
data class SpaceAppEntry(
  val packageName: String,
  val label: String,
  /** Frozen means the phone hides it from this user: it cannot run or notify until unfrozen. */
  val frozen: Boolean,
)

/**
 * What a copy running inside a space can report about the space it lives in. Everything here is
 * read from that space's own user, so it is true for that space and nothing else.
 */
data class SpaceConsoleState(
  /** The name the personal side gave this space. */
  val name: String,
  /** The space has a store it can open. */
  val storeInstalled: Boolean,
  /** MultiSpace is this space's home screen, so the space reads as its own phone. */
  val isSpaceHome: Boolean,
  /** Apps in this space, not counting this one. Null when the launcher could not be read. */
  val appCount: Int?,
  /** Apps the phone had that this space does not have yet. */
  val phoneApps: List<PhoneApp> = emptyList(),
  /** Apps in this space, frozen ones first. Empty when the launcher could not be read. */
  val apps: List<SpaceAppEntry> = emptyList(),
  /** Files that have arrived in this space, newest first. */
  val received: List<String> = emptyList(),
)
