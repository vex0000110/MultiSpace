package com.vex.multispace.domain.model

/** How far Google Play setup inside one space has got. */
sealed interface GoogleSetup {
  /** Not checked yet. */
  data object Unknown : GoogleSetup

  data object Working : GoogleSetup

  /** The store is present in the space; the user still adds their own Google account there. */
  data object StoreReady : GoogleSetup

  /** This phone does not carry Play for that user, so the space cannot have a store. */
  data object StoreMissing : GoogleSetup

  data class Failed(
    val error: DomainError,
  ) : GoogleSetup
}
