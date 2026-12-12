package com.vex.multispace.ui.screens

/**
 * Where the clone and the store install are filed: one clone at a time per space, one install per
 * package. The keys carry the space, so two spaces can never read each other's outcome.
 */
internal object SpaceOperationKeys {
  fun clone(spaceId: String): String = "clone:$spaceId"

  fun installPrefix(spaceId: String): String = "install:$spaceId:"

  fun install(
    spaceId: String,
    packageName: String,
  ): String = installPrefix(spaceId) + packageName
}
