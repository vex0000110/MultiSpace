package com.example.multispace.fakes

import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.SpaceGateway
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceApp
import com.example.multispace.domain.model.SpaceEnvironment
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class FakeProfileBridge : ProfileBridge {
  var pingResult: BridgeResult<Boolean> = BridgeResult.Success(true)
  var postSetupResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var enableSystemAppResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var playStoreResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var renameResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var wipeResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var uninstallResult: BridgeResult<Unit> = BridgeResult.Success(Unit)

  var postSetupCalls: Int = 0
  var lastRenamedTo: String? = null
  var lastUninstalledPackage: String? = null
  var onEnableSystemApp: ((String) -> Unit)? = null
  var onWipeProfile: (() -> Unit)? = null

  override suspend fun ping(): BridgeResult<Boolean> = pingResult

  override suspend fun ensurePostProvisioningSetup(profileName: String): BridgeResult<Unit> {
    postSetupCalls++
    return postSetupResult
  }

  override suspend fun enableSystemApp(packageName: String): BridgeResult<Unit> {
    if (enableSystemAppResult is BridgeResult.Success) {
      onEnableSystemApp?.invoke(packageName)
    }
    return enableSystemAppResult
  }

  override suspend fun openPlayStoreInWorkProfile(packageName: String): BridgeResult<Unit> =
    playStoreResult

  override suspend fun renameProfile(newName: String): BridgeResult<Unit> {
    if (renameResult is BridgeResult.Success) {
      lastRenamedTo = newName
    }
    return renameResult
  }

  override suspend fun wipeProfile(): BridgeResult<Unit> {
    if (wipeResult is BridgeResult.Success) {
      onWipeProfile?.invoke()
    }
    return wipeResult
  }

  override suspend fun requestUninstallInWorkProfile(packageName: String): BridgeResult<Unit> {
    lastUninstalledPackage = packageName
    return uninstallResult
  }
}

class FakeSpaceGateway : SpaceGateway {
  var environment: SpaceEnvironment =
    SpaceEnvironment(
      featureManagedUsers = true,
      hasManagedProfile = false,
      bridgeAnswered = false,
      isManagedPaused = false,
      provisioningAllowed = true,
      disallowAddManaged = false,
      isDeviceOwner = true,
      maxUsersReached = false,
    )

  var spacesResult: Result<List<SpaceItem>> = Result.success(emptyList())
  var managedPaused: Boolean = false
  var managedPresent: Boolean = false
  var deviceOwner: Boolean = true
  var managedName: String = "MultiSpace"
  var quietModeResultOverride: Result<Boolean>? = null
  var switchResultOverride: Result<Boolean>? = null
  var createExtraUserError: DomainError? = null
  var removeExtraUserError: DomainError? = null

  val extraUserLabels: MutableMap<Long, String> = mutableMapOf()
  var nextExtraSerial: Long = 10L
  val createdExtraUsers: MutableList<SpaceItem> = mutableListOf()
  val removedSerials: MutableList<Long> = mutableListOf()

  override suspend fun inspectEnvironment(bridge: ProfileBridge): SpaceEnvironment = environment

  override suspend fun listSpaces(
    bridge: ProfileBridge,
    packageGateway: PackageGateway,
  ): Result<List<SpaceItem>> = spacesResult

  override suspend fun createExtraUser(name: String): Result<SpaceItem> {
    createExtraUserError?.let { return Result.failure(DomainException(it)) }
    val serial = nextExtraSerial++
    val item =
      SpaceItem(
        id = "user_$serial",
        userSerial = serial,
        type = SpaceType.EXTRA_USER,
        name = name,
        isActive = false,
        isPaused = false,
        appCount = null,
      )
    extraUserLabels[serial] = name
    createdExtraUsers.add(item)
    return Result.success(item)
  }

  override suspend fun switchToExtraUser(userSerial: Long): Result<Boolean> {
    switchResultOverride?.let { return it }
    return Result.success(true)
  }

  override suspend fun removeExtraUser(userSerial: Long): Result<Unit> {
    removeExtraUserError?.let { return Result.failure(DomainException(it)) }
    removedSerials.add(userSerial)
    extraUserLabels.remove(userSerial)
    return Result.success(Unit)
  }

  override suspend fun requestManagedQuietMode(paused: Boolean): Result<Boolean> {
    quietModeResultOverride?.let { return it }
    managedPaused = paused
    return Result.success(paused)
  }

  override fun isManagedProfilePaused(): Boolean = managedPaused

  override fun isManagedProfilePresent(): Boolean = managedPresent

  override fun isDeviceOwner(): Boolean = deviceOwner

  override fun getManagedProfileName(): String = managedName

  override fun saveManagedProfileName(name: String) {
    managedName = name
  }

  override fun renameExtraUserLabel(userSerial: Long, name: String) {
    extraUserLabels[userSerial] = name
  }
}

class FakePackageGateway : PackageGateway {
  var primaryAppsResult: Result<List<AppEntry>> = Result.success(emptyList())
  var managedAppsResult: Result<List<SpaceApp>> = Result.success(emptyList())
  val installedManagedPackages: MutableSet<String> = mutableSetOf()
  val systemPackages: MutableSet<String> = mutableSetOf()
  var launchResult: Result<Unit> = Result.success(Unit)
  var awaitAddedResult: Boolean = false
  var awaitRemovedResult: Boolean = true

  private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

  fun emitChange() {
    changes.tryEmit(Unit)
  }

  override suspend fun getPrimaryLaunchableApps(excludePackage: String): Result<List<AppEntry>> =
    primaryAppsResult

  override suspend fun getManagedProfileApps(): Result<List<SpaceApp>> = managedAppsResult

  override suspend fun isPackageInManagedProfile(packageName: String): Boolean =
    packageName in installedManagedPackages

  override suspend fun isSystemApp(packageName: String): Boolean = packageName in systemPackages

  override suspend fun launchInManagedProfile(packageName: String): Result<Unit> = launchResult

  override suspend fun awaitPackageAddedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean = (packageName in installedManagedPackages) || awaitAddedResult

  override suspend fun awaitPackageRemovedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean {
    if (awaitRemovedResult) {
      installedManagedPackages.remove(packageName)
    }
    return awaitRemovedResult
  }

  override fun observeManagedProfileChanges(): Flow<Unit> = changes.asSharedFlow()
}
