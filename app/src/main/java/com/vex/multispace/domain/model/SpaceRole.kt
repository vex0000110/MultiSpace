package com.vex.multispace.domain.model

/**
 * Which copy of this app is running.
 *
 * The same APK is installed twice on a phone that has a space: once on the personal side, which
 * creates and manages spaces, and once inside each space it created, where it is the profile
 * owner of that space. The two copies must not show the same screen: the personal side can never
 * look inside a space, and the copy inside a space can do things for its own user that the
 * personal side cannot do for it.
 */
enum class SpaceRole {
  /** The copy on the personal side. */
  PERSONAL,

  /** The copy that runs inside a space and is the profile owner of it. */
  SPACE,
}

object SpaceRolePolicy {
  /**
   * A profile owner that is not the device owner is a copy inside a space. A device owner is
   * always the personal side: Android only ever has one, and it lives on the system user.
   */
  fun of(
    isDeviceOwner: Boolean,
    isProfileOwner: Boolean,
  ): SpaceRole = if (isProfileOwner && !isDeviceOwner) SpaceRole.SPACE else SpaceRole.PERSONAL
}
