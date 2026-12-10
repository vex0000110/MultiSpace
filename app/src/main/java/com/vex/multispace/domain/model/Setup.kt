package com.vex.multispace.domain.model

/** Who really controls this phone right now, from the app's point of view. */
enum class SetupOwner {
  DEVICE_OWNER,
  PROFILE_OWNER,
  NONE,
}

/**
 * What this phone actually reports about itself. Every field comes from a real Android call; none
 * of it is assumed. Anything Android does not expose stays absent rather than being guessed.
 */
data class DeviceSetup(
  val sdkInt: Int,
  val androidRelease: String,
  val manufacturer: String,
  val model: String,
  val appPackage: String,
  /** Fully qualified admin receiver, in the package/class form adb and the QR payload use. */
  val adminComponent: String,
  val isDeviceOwner: Boolean,
  val isProfileOwner: Boolean,
  val supportsManagedUsers: Boolean,
  val hasManagedProfile: Boolean,
  val managedProfilePaused: Boolean,
  val supportsMultipleUsers: Boolean,
  /** Users on this phone including the owner, or null when Android will not say. */
  val userCount: Int?,
  val disallowAddUser: Boolean,
  val disallowAddManagedProfile: Boolean,
  val provisioningAllowedManagedProfile: Boolean,
  val provisioningAllowedDeviceOwner: Boolean,
  val playStorePresent: Boolean,
  val playServicesPresent: Boolean,
  /** Base64 (URL-safe, unpadded) SHA-256 of the signing certificate, needed by the QR route. */
  val signatureChecksum: String?,
) {
  val owner: SetupOwner
    get() =
      when {
        isDeviceOwner -> SetupOwner.DEVICE_OWNER
        isProfileOwner -> SetupOwner.PROFILE_OWNER
        else -> SetupOwner.NONE
      }

  /**
   * Android has no public API for the maximum number of users. The cap is enforced when a space
   * is created (USER_OPERATION_ERROR_MAX_USERS), so this is stated as unknown rather than invented.
   */
  val maxUsersKnown: Boolean
    get() = false
}

/** One capability this app was built for. */
enum class Feature {
  MANAGED_PROFILE,
  EXTRA_SPACES,
  CLONE_APP,
  PLAY_IN_SPACE,
  QUIET_MODE,
  ISOLATION,
}

/** What this particular phone says about one capability. */
enum class FeatureStatus {
  READY,
  NEEDS_DEVICE_OWNER,
  NEEDS_ANDROID_VERSION,
  NEEDS_MANAGED_PROFILE,
  BLOCKED_BY_DEVICE_POLICY,
  NOT_SUPPORTED_BY_DEVICE,
}

data class FeatureVerdict(
  val feature: Feature,
  val status: FeatureStatus,
  /** Only meaningful for NEEDS_ANDROID_VERSION. */
  val requiredSdk: Int = 0,
)

/**
 * The same verdict list as counts, so the setup screen can lead with the whole picture instead of
 * making a person read six rows before knowing whether anything works on this phone.
 */
data class DiagnosticsSummary(
  val ready: Int,
  val needsDeviceOwner: Int,
  val needsAndroidVersion: Int,
  val needsManagedProfile: Int,
  val blockedByThisPhone: Int,
  val total: Int,
)

/**
 * Turns device facts into a verdict per feature. Pure, so the whole matrix is unit tested; the UI
 * only renders what this decides.
 */
object DiagnosticsPolicy {
  fun verdicts(setup: DeviceSetup): List<FeatureVerdict> = Feature.entries.map { verdict(it, setup) }

  /** Counts the verdicts, so the top of the screen can say what works before listing the rest. */
  fun summary(verdicts: List<FeatureVerdict>): DiagnosticsSummary =
    DiagnosticsSummary(
      ready = verdicts.count { it.status == FeatureStatus.READY },
      needsDeviceOwner = verdicts.count { it.status == FeatureStatus.NEEDS_DEVICE_OWNER },
      needsAndroidVersion = verdicts.count { it.status == FeatureStatus.NEEDS_ANDROID_VERSION },
      needsManagedProfile = verdicts.count { it.status == FeatureStatus.NEEDS_MANAGED_PROFILE },
      blockedByThisPhone =
        verdicts.count {
          it.status == FeatureStatus.BLOCKED_BY_DEVICE_POLICY ||
            it.status == FeatureStatus.NOT_SUPPORTED_BY_DEVICE
        },
      total = verdicts.size,
    )

  fun verdict(
    feature: Feature,
    setup: DeviceSetup,
  ): FeatureVerdict =
    when (feature) {
      // A managed profile is the one space a profile owner can create by itself.
      Feature.MANAGED_PROFILE ->
        when {
          !setup.supportsManagedUsers -> blocked(feature, FeatureStatus.NOT_SUPPORTED_BY_DEVICE)
          setup.hasManagedProfile -> blocked(feature, FeatureStatus.READY)
          !setup.provisioningAllowedManagedProfile ->
            blocked(feature, FeatureStatus.BLOCKED_BY_DEVICE_POLICY)
          else -> blocked(feature, FeatureStatus.READY)
        }

      // Extra spaces are Android users: creating and managing them needs the device owner.
      Feature.EXTRA_SPACES ->
        when {
          !setup.supportsMultipleUsers -> blocked(feature, FeatureStatus.NOT_SUPPORTED_BY_DEVICE)
          setup.sdkInt < SECONDARY_USER_SDK ->
            FeatureVerdict(feature, FeatureStatus.NEEDS_ANDROID_VERSION, SECONDARY_USER_SDK)
          setup.disallowAddUser -> blocked(feature, FeatureStatus.BLOCKED_BY_DEVICE_POLICY)
          !setup.isDeviceOwner -> blocked(feature, FeatureStatus.NEEDS_DEVICE_OWNER)
          else -> blocked(feature, FeatureStatus.READY)
        }

      // Cloning runs in the profile owner, but the call itself is Android 9+.
      Feature.CLONE_APP ->
        when {
          setup.sdkInt < CLONE_SDK ->
            FeatureVerdict(feature, FeatureStatus.NEEDS_ANDROID_VERSION, CLONE_SDK)
          !setup.hasManagedProfile -> blocked(feature, FeatureStatus.NEEDS_MANAGED_PROFILE)
          else -> blocked(feature, FeatureStatus.READY)
        }

      Feature.PLAY_IN_SPACE ->
        when {
          !setup.playStorePresent -> blocked(feature, FeatureStatus.NOT_SUPPORTED_BY_DEVICE)
          !setup.hasManagedProfile -> blocked(feature, FeatureStatus.NEEDS_MANAGED_PROFILE)
          else -> blocked(feature, FeatureStatus.READY)
        }

      Feature.QUIET_MODE ->
        when {
          !setup.hasManagedProfile -> blocked(feature, FeatureStatus.NEEDS_MANAGED_PROFILE)
          setup.sdkInt < QUIET_MODE_SDK ->
            FeatureVerdict(feature, FeatureStatus.NEEDS_ANDROID_VERSION, QUIET_MODE_SDK)
          else -> blocked(feature, FeatureStatus.READY)
        }

      Feature.ISOLATION ->
        when {
          !setup.hasManagedProfile -> blocked(feature, FeatureStatus.NEEDS_MANAGED_PROFILE)
          else -> blocked(feature, FeatureStatus.READY)
        }
    }

  private fun blocked(
    feature: Feature,
    status: FeatureStatus,
  ) = FeatureVerdict(feature, status)

  /** DevicePolicyManager.getSecondaryUsers, the only public way to manage extra users. */
  const val SECONDARY_USER_SDK = 28

  /** DevicePolicyManager.installExistingPackage. */
  const val CLONE_SDK = 28

  /** UserManager.requestQuietModeEnabled. */
  const val QUIET_MODE_SDK = 28
}
