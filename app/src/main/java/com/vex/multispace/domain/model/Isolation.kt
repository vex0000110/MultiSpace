package com.vex.multispace.domain.model

/** One isolation control the app can offer, or explain away. */
enum class IsolationControl {
  SCREEN_CAPTURE,
  CONTACT_SEARCH,
  CALLER_ID,
  BLUETOOTH_CONTACTS,
  CLIPBOARD,
  PROFILE_LOCK,
  SPACE_HOME,
  UNKNOWN_SOURCES_INSTALLS,
  SPACE_TIMEZONE,
  FULL_DISABLE,
  SUSPEND_PERSONAL_APPS,
  SPACE_LOCALE,
}

/** What Android lets us actually do, per control, on this device. */
enum class IsolationSupport {
  AVAILABLE,
  NEEDS_ANDROID_9,
  NEEDS_ANDROID_10,
  NEEDS_ANDROID_12,
  PROFILE_ONLY,
  OUT_OF_REACH,
}

/**
 * Pure decision table: no Android types, so the whole matrix is unit tested. Every rule here was
 * checked against the API 36 SDK metadata; anything Android has no public API for is OUT_OF_REACH
 * rather than quietly skipped.
 */
object IsolationPolicy {
  fun support(
    control: IsolationControl,
    spaceType: SpaceType,
    sdkInt: Int,
    isDeviceOwner: Boolean,
  ): IsolationSupport {
    val isProfile = spaceType == SpaceType.MANAGED_PROFILE
    return when (control) {
      // Device policy calls act on the caller's own user, so a profile owner can only harden
      // the profile it owns, never a secondary user.
      IsolationControl.SCREEN_CAPTURE ->
        if (isProfile) {
          IsolationSupport.AVAILABLE
        } else {
          IsolationSupport.PROFILE_ONLY
        }

      IsolationControl.CONTACT_SEARCH ->
        if (isProfile) {
          IsolationSupport.AVAILABLE
        } else {
          IsolationSupport.PROFILE_ONLY
        }

      IsolationControl.CALLER_ID ->
        if (isProfile) {
          IsolationSupport.AVAILABLE
        } else {
          IsolationSupport.PROFILE_ONLY
        }

      IsolationControl.BLUETOOTH_CONTACTS ->
        if (isProfile) {
          IsolationSupport.AVAILABLE
        } else {
          IsolationSupport.PROFILE_ONLY
        }

      // Android has no public API for cross-profile clipboard control.
      IsolationControl.CLIPBOARD -> IsolationSupport.OUT_OF_REACH

      // A profile can carry its own lock on every version we support; 12 only adds complexity
      // rules on top of it.
      IsolationControl.PROFILE_LOCK ->
        if (isProfile) {
          IsolationSupport.AVAILABLE
        } else {
          IsolationSupport.PROFILE_ONLY
        }

      IsolationControl.SPACE_HOME ->
        if (isProfile) {
          IsolationSupport.AVAILABLE
        } else {
          IsolationSupport.PROFILE_ONLY
        }

      IsolationControl.UNKNOWN_SOURCES_INSTALLS ->
        if (isProfile) {
          IsolationSupport.AVAILABLE
        } else {
          IsolationSupport.PROFILE_ONLY
        }

      IsolationControl.SPACE_TIMEZONE ->
        when {
          !isProfile -> IsolationSupport.PROFILE_ONLY
          sdkInt >= 28 -> IsolationSupport.AVAILABLE
          else -> IsolationSupport.NEEDS_ANDROID_9
        }

      // Public Android can enable a profile but not disable one: quiet mode is the strongest
      // switch there is, and it is already on the spaces screen.
      IsolationControl.FULL_DISABLE -> IsolationSupport.OUT_OF_REACH

      // Suspending the personal side happens in the parent user, so it needs the device owner
      // and has nothing to do with which space is open.
      IsolationControl.SUSPEND_PERSONAL_APPS ->
        when {
          !isDeviceOwner -> IsolationSupport.OUT_OF_REACH
          sdkInt >= 24 -> IsolationSupport.AVAILABLE
          else -> IsolationSupport.OUT_OF_REACH
        }

      // Per-user locale has no public API; LocaleManager only covers our own app.
      IsolationControl.SPACE_LOCALE -> IsolationSupport.OUT_OF_REACH
    }
  }

  fun availableFor(
    spaceType: SpaceType,
    sdkInt: Int,
    isDeviceOwner: Boolean,
  ): List<IsolationControl> =
    IsolationControl.entries.filter {
      support(it, spaceType, sdkInt, isDeviceOwner) == IsolationSupport.AVAILABLE
    }
}

/**
 * How one cross-profile switch has to be spelled on this Android version.
 *
 * Android 14 replaced the boolean switch with a package policy, so "nobody may read this space's
 * contacts" is no longer a flag: it is an allowlist with no packages in it, which also keeps the
 * phone's own dialer and contacts app out. Below 14 the deprecated boolean is the only thing the
 * platform understands.
 */
enum class CrossProfileAccess {
  LEGACY_FLAG,
  PACKAGE_ALLOWLIST,
  PACKAGE_BLOCKLIST,
}

/** Turns the control names the space reports back into the controls the screen knows. */
object IsolationReadback {
  fun controlsFrom(names: Set<String>): Set<IsolationControl> =
    IsolationControl.entries.filter { it.name in names }.toSet()
}

object CrossProfileAccessPolicy {
  /** Android 14, where the boolean switches gave way to a package policy. */
  const val PACKAGE_POLICY_SDK = 34

  /**
   * Isolation on denies every package on the personal side; isolation off allows every one, which
   * the platform spells as a blocklist that blocks nobody.
   */
  fun mode(
    enabled: Boolean,
    sdkInt: Int,
  ): CrossProfileAccess =
    when {
      sdkInt < PACKAGE_POLICY_SDK -> CrossProfileAccess.LEGACY_FLAG
      enabled -> CrossProfileAccess.PACKAGE_ALLOWLIST
      else -> CrossProfileAccess.PACKAGE_BLOCKLIST
    }
}
