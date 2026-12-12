package com.vex.multispace.domain.gateway

import com.vex.multispace.domain.model.DeviceSetup
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.PermissionProbe
import com.vex.multispace.domain.model.PermissionSpec
import com.vex.multispace.domain.model.PhoneApp
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceAppEntry
import com.vex.multispace.domain.model.SpaceEnvironment
import com.vex.multispace.domain.model.SpaceItem

/** Result of a call that has to travel to the copy of this app inside the managed profile. */
sealed interface BridgeResult<out T> {
  data class Success<T>(
    val value: T,
  ) : BridgeResult<T>

  data object Unreachable : BridgeResult<Nothing>

  data class Error(
    val error: DomainError,
  ) : BridgeResult<Nothing>
}

/**
 * Commands only the profile owner (the copy inside the managed profile) may run.
 * The controller never calls DevicePolicyManager for these.
 */
interface ProfileBridge {
  suspend fun ping(): BridgeResult<Boolean>

  suspend fun setupProfile(name: String): BridgeResult<Unit>

  suspend fun enableSystemApp(packageName: String): BridgeResult<Unit>

  suspend fun openPlayStore(packageName: String): BridgeResult<Unit>

  suspend fun renameProfile(name: String): BridgeResult<Unit>

  suspend fun wipeProfile(): BridgeResult<Unit>

  suspend fun uninstallApp(packageName: String): BridgeResult<Unit>

  /**
   * Asks the profile owner to install a copy of an app that already exists on this phone into
   * the profile. Accepting the request is not the same as the app arriving: the caller verifies.
   */
  suspend fun cloneExistingPackage(packageName: String): BridgeResult<Unit>

  /** Turns on Play Store, Play services and the Google services framework for the profile. */
  suspend fun enableGooglePlay(): BridgeResult<Boolean>

  /** Opens the system screen where a Google account is added to this profile. */
  suspend fun openAddAccount(): BridgeResult<Unit>

  /** Switches one isolation control on or off inside the profile. */
  suspend fun applyIsolation(
    control: String,
    enabled: Boolean,
  ): BridgeResult<Unit>

  /** Sets the profile's time zone. */
  suspend fun setSpaceTimeZone(zoneId: String): BridgeResult<Unit>

  /** Makes the space home screen the profile's home. */
  suspend fun setSpaceHome(): BridgeResult<Unit>

  /** Reads back which isolation controls the space really has on. */
  suspend fun readIsolation(): BridgeResult<Set<String>>

  /**
   * Opens one app inside the space. Only a copy running in there can start an activity there, so
   * the personal side asks rather than launching it itself.
   */
  suspend fun openApp(packageName: String): BridgeResult<Unit>

  /** Announces a file the space is about to receive: its name and its exact size. */
  suspend fun shuttleStart(
    name: String,
    sizeBytes: Int,
  ): BridgeResult<Unit>

  /** One piece of that file, by position. */
  suspend fun shuttlePiece(
    index: Int,
    bytes: ByteArray,
  ): BridgeResult<Unit>

  /** Asks the space to write the file it now holds, and answers where it went. */
  suspend fun shuttleFinish(): BridgeResult<String>
}

/**
 * What only a copy running inside a space can do, and only for the space it is in. The personal
 * side has no way to call any of this for another user: device policy calls act on the caller's
 * own user, which is exactly why this exists on the inside.
 */
interface SpaceConsoleGateway {
  /** The name the personal side gave this space when it created it. */
  fun spaceName(): String

  /** Whether a store exists in this space right now. */
  fun isStoreInstalled(): Boolean

  /** Switches on the system store and the Google services it needs, for this space only. */
  suspend fun enableStore(): Result<Boolean>

  /** Whether MultiSpace is this space's home screen. */
  fun isSpaceHome(): Boolean

  /** Makes MultiSpace this space's home screen. */
  suspend fun useSpaceHome(): Result<Unit>

  /** Apps in this space, not counting this one. Null when the launcher could not be read. */
  suspend fun appCount(): Int?

  /**
   * Apps the phone had when this space was created that are not in this space yet. Read from what
   * the personal side sent at creation, because that list cannot be obtained any other way.
   */
  suspend fun phoneAppsToBring(): List<PhoneApp>

  /** Copies one of those apps into this space, leaving the copy on the phone alone. */
  suspend fun bringIn(packageName: String): Result<Unit>

  /** The apps in this space, each marked with whether this space has frozen it. */
  suspend fun apps(): List<SpaceAppEntry>

  /**
   * Freezes or unfreezes one app in this space. Freezing hides it from this user, so it cannot run
   * or notify; nothing is uninstalled and its data stays. Refused for this app itself.
   */
  suspend fun setFrozen(
    packageName: String,
    frozen: Boolean,
  ): Result<Unit>

  /** The files that have arrived in this space, newest first. */
  suspend fun receivedFiles(): List<String>
}

/** The real operations a self-check needs. Every one of them reaches the phone. */
interface SelfCheckGateway {
  fun isDeviceOwner(): Boolean

  fun supportsMultipleUsers(): Boolean

  suspend fun createTestSpace(name: String): Result<SpaceItem>

  /** The extra spaces the phone lists right now, by serial. */
  suspend fun extraSpaceSerials(): Result<List<Long>>

  suspend fun removeSpace(userSerial: Long): Result<Unit>

  /**
   * Whether this app's package is installed in that space, as the phone reports it. False means the
   * phone answered that it is not there; a failure means the phone would not answer at all.
   */
  suspend fun ourAppInSpace(userSerial: Long): Result<Boolean>

  fun hasManagedProfile(): Boolean

  suspend fun pingProfile(): BridgeResult<Boolean>
}

/** Moves one file from the personal side into a space. */
interface FileShuttleGateway {
  /** Sends the document behind this uri and answers where the space put it. */
  suspend fun send(uri: String): Result<String>
}

/** Reads permission state and opens the Settings screen for a special permission. */
interface PermissionGateway {
  val appPackage: String

  /** The Android version the console is answering for, so a tap is only offered where it works. */
  val sdkInt: Int

  fun declaredPermissions(): Set<String>

  fun probe(spec: PermissionSpec): PermissionProbe

  /** Records that the app has asked once, so "denied" can be told apart from "never asked". */
  fun markAsked(permission: String)

  fun openSpecialAccess(spec: PermissionSpec): Result<Unit>
}

/** Reads what this phone reports about itself. Read only: nothing here changes the device. */
interface SetupGateway {
  fun readSetup(): DeviceSetup
}

interface SpaceGateway {
  suspend fun inspectEnvironment(bridge: ProfileBridge): SpaceEnvironment

  suspend fun listSpaces(
    bridge: ProfileBridge,
    packageGateway: PackageGateway,
  ): Result<List<SpaceItem>>

  suspend fun createExtraUser(name: String): Result<SpaceItem>

  suspend fun switchToExtraUser(userSerial: Long): Result<Unit>

  suspend fun removeExtraUser(userSerial: Long): Result<Unit>

  suspend fun setManagedProfilePaused(paused: Boolean): Result<Boolean>

  fun isManagedProfilePaused(): Boolean

  fun isManagedProfilePresent(): Boolean

  fun isDeviceOwner(): Boolean

  fun getManagedProfileName(): String

  fun saveManagedProfileName(name: String)

  fun renameExtraUserLabel(
    userSerial: Long,
    name: String,
  )

  /** Suspends or resumes personal apps in this (parent) user. Device owner only. */
  suspend fun setPersonalAppsSuspended(
    packageNames: List<String>,
    suspended: Boolean,
  ): Result<Int>
}

interface PackageGateway {
  suspend fun listManagedApps(): Result<List<SpaceApp>>

  suspend fun listPrimaryApps(excludePackage: String): Result<List<SpaceApp>>

  suspend fun isInManagedProfile(packageName: String): Boolean

  suspend fun isSystemApp(packageName: String): Boolean

  suspend fun launchInManagedProfile(packageName: String): Result<Unit>

  suspend fun awaitAddedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean

  suspend fun awaitRemovedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean
}
