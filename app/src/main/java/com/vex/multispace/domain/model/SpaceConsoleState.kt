package com.vex.multispace.domain.model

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
)
