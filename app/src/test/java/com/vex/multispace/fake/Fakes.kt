package com.vex.multispace.fake

import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.gateway.PermissionGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.gateway.SetupGateway
import com.vex.multispace.domain.gateway.SpaceConsoleGateway
import com.vex.multispace.domain.gateway.SpaceGateway
import com.vex.multispace.domain.model.DeviceSetup
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.PermissionKind
import com.vex.multispace.domain.model.PermissionProbe
import com.vex.multispace.domain.model.PermissionSpec
import com.vex.multispace.domain.model.PhoneApp
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceAppEntry
import com.vex.multispace.domain.model.SpaceEnvironment
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType

class FakeProfileBridge : ProfileBridge {
  var answers = true
  var renameResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var wipeResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var openStoreResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var cloneResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var clonedPackages = mutableListOf<String>()
  var enableGoogleResult: BridgeResult<Boolean> = BridgeResult.Success(true)
  var addAccountResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var addAccountCalls = 0
  var enabledSystemApps = mutableListOf<String>()
  var renamedTo: String? = null
  var wipeCalls = 0

  var isolationState: Set<String> = emptySet()

  override suspend fun readIsolation(): BridgeResult<Set<String>> = gate(isolationState)

  private fun <T> gate(value: T): BridgeResult<T> =
    if (answers) BridgeResult.Success(value) else BridgeResult.Unreachable

  override suspend fun ping(): BridgeResult<Boolean> = gate(true)

  override suspend fun setupProfile(name: String): BridgeResult<Unit> = gate(Unit)

  override suspend fun enableSystemApp(packageName: String): BridgeResult<Unit> {
    enabledSystemApps.add(packageName)
    return gate(Unit)
  }

  override suspend fun openPlayStore(packageName: String): BridgeResult<Unit> =
    if (answers) openStoreResult else BridgeResult.Unreachable

  override suspend fun renameProfile(name: String): BridgeResult<Unit> {
    renamedTo = name
    return if (answers) renameResult else BridgeResult.Unreachable
  }

  override suspend fun wipeProfile(): BridgeResult<Unit> {
    wipeCalls += 1
    return if (answers) wipeResult else BridgeResult.Unreachable
  }

  override suspend fun uninstallApp(packageName: String): BridgeResult<Unit> = gate(Unit)

  override suspend fun cloneExistingPackage(packageName: String): BridgeResult<Unit> {
    clonedPackages.add(packageName)
    return if (answers) cloneResult else BridgeResult.Unreachable
  }

  var isolationCalls = mutableListOf<Pair<String, Boolean>>()
  var timeZoneResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var spaceHomeResult: BridgeResult<Unit> = BridgeResult.Success(Unit)

  override suspend fun applyIsolation(
    control: String,
    enabled: Boolean,
  ): BridgeResult<Unit> {
    isolationCalls.add(control to enabled)
    return if (answers) BridgeResult.Success(Unit) else BridgeResult.Unreachable
  }

  override suspend fun setSpaceTimeZone(zoneId: String): BridgeResult<Unit> =
    if (answers) timeZoneResult else BridgeResult.Unreachable

  override suspend fun setSpaceHome(): BridgeResult<Unit> = if (answers) spaceHomeResult else BridgeResult.Unreachable

  override suspend fun enableGooglePlay(): BridgeResult<Boolean> =
    if (answers) enableGoogleResult else BridgeResult.Unreachable

  override suspend fun openAddAccount(): BridgeResult<Unit> {
    addAccountCalls += 1
    return if (answers) addAccountResult else BridgeResult.Unreachable
  }

  var openAppResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  val opened = mutableListOf<String>()

  override suspend fun openApp(packageName: String): BridgeResult<Unit> {
    opened.add(packageName)
    return openAppResult
  }

  /** Every shuttle step in the order the sender made it, so a test can prove the sequence. */
  val shuttleSteps = mutableListOf<String>()

  var shuttlePieceFailureAt: Int? = null
  var shuttlePath: String = "/data/received/file"

  override suspend fun shuttleStart(
    name: String,
    sizeBytes: Int,
  ): BridgeResult<Unit> {
    shuttleSteps.add("start:$name:$sizeBytes")
    return if (answers) BridgeResult.Success(Unit) else BridgeResult.Unreachable
  }

  override suspend fun shuttlePiece(
    index: Int,
    bytes: ByteArray,
  ): BridgeResult<Unit> {
    shuttleSteps.add("piece:$index:${bytes.size}")
    if (shuttlePieceFailureAt == index) {
      return BridgeResult.Error(DomainError.Unexpected("PIECE_REFUSED"))
    }
    return if (answers) BridgeResult.Success(Unit) else BridgeResult.Unreachable
  }

  override suspend fun shuttleFinish(): BridgeResult<String> {
    shuttleSteps.add("finish")
    return if (answers) BridgeResult.Success(shuttlePath) else BridgeResult.Unreachable
  }
}

class FakePackageGateway : PackageGateway {
  var lastThreadName: String? = null
  var managedApps: List<SpaceApp> = emptyList()
  var primaryApps: List<SpaceApp> = emptyList()
  var primaryAppsFailure: DomainError? = null
  var addedInProfile = true
  var launched = mutableListOf<String>()

  override suspend fun listManagedApps(): Result<List<SpaceApp>> {
    lastThreadName = Thread.currentThread().name
    return Result.success(managedApps)
  }

  override suspend fun listPrimaryApps(excludePackage: String): Result<List<SpaceApp>> {
    primaryAppsFailure?.let { return Result.failure(DomainException(it)) }
    return Result.success(primaryApps.filter { it.packageName != excludePackage })
  }

  override suspend fun isInManagedProfile(packageName: String): Boolean =
    managedApps.any { it.packageName == packageName }

  override suspend fun isSystemApp(packageName: String): Boolean =
    primaryApps.firstOrNull { it.packageName == packageName }?.isSystemApp ?: false

  override suspend fun launchInManagedProfile(packageName: String): Result<Unit> {
    launched.add(packageName)
    return if (isInManagedProfile(packageName)) {
      Result.success(Unit)
    } else {
      Result.failure(DomainException(DomainError.LaunchFailed(packageName)))
    }
  }

  override suspend fun awaitAddedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean = addedInProfile

  override suspend fun awaitRemovedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean = true
}

class FakeSpaceGateway : SpaceGateway {
  var lastThreadName: String? = null

  var environment =
    SpaceEnvironment(
      featureManagedUsers = true,
      hasManagedProfile = false,
      bridgeAnswered = false,
      isManagedPaused = false,
      provisioningAllowed = true,
      disallowAddManaged = false,
      isDeviceOwner = false,
      supportsMultipleUsers = true,
      supportsSecondaryUserManagement = true,
      disallowAddUser = false,
    )
  var spaces: List<SpaceItem> = emptyList()
  var listFailure: DomainError? = null
  var deviceOwner = false
  var createResult: Result<SpaceItem>? = null
  var pausedResult: Result<Boolean> = Result.success(false)
  var removedSerials = mutableListOf<Long>()
  var switchedSerials = mutableListOf<Long>()
  var savedName: String? = null
  var extraNames = mutableMapOf<Long, String>()

  override suspend fun inspectEnvironment(bridge: ProfileBridge): SpaceEnvironment = environment

  override suspend fun listSpaces(
    bridge: ProfileBridge,
    packageGateway: PackageGateway,
  ): Result<List<SpaceItem>> {
    lastThreadName = Thread.currentThread().name
    val failure = listFailure
    return if (failure == null) Result.success(spaces) else Result.failure(DomainException(failure))
  }

  override suspend fun createExtraUser(name: String): Result<SpaceItem> =
    createResult ?: Result.success(
      SpaceItem(
        id = "user_11",
        userSerial = 11L,
        type = SpaceType.EXTRA_USER,
        name = name,
        isActive = true,
        isPaused = false,
        appCount = null,
      ),
    )

  override suspend fun switchToExtraUser(userSerial: Long): Result<Unit> {
    switchedSerials.add(userSerial)
    return Result.success(Unit)
  }

  override suspend fun removeExtraUser(userSerial: Long): Result<Unit> {
    removedSerials.add(userSerial)
    return Result.success(Unit)
  }

  override suspend fun setManagedProfilePaused(paused: Boolean): Result<Boolean> = pausedResult

  override fun isManagedProfilePaused(): Boolean = environment.isManagedPaused

  override fun isManagedProfilePresent(): Boolean = environment.hasManagedProfile

  override fun isDeviceOwner(): Boolean = deviceOwner

  override fun getManagedProfileName(): String = savedName ?: "Work"

  override fun saveManagedProfileName(name: String) {
    savedName = name
  }

  override fun renameExtraUserLabel(
    userSerial: Long,
    name: String,
  ) {
    extraNames[userSerial] = name
  }

  var suspendResult: Result<Int> = Result.success(1)
  var suspendedPackages = mutableListOf<String>()
  var lastSuspendFlag: Boolean? = null

  override suspend fun setPersonalAppsSuspended(
    packageNames: List<String>,
    suspended: Boolean,
  ): Result<Int> {
    suspendedPackages.clear()
    suspendedPackages.addAll(packageNames)
    lastSuspendFlag = suspended
    return suspendResult
  }
}

/** A device report the tests can shape field by field. */
fun deviceSetup(
  sdkInt: Int = 34,
  androidRelease: String = "14",
  manufacturer: String = "Google",
  model: String = "Pixel",
  appPackage: String = "com.vex.multispace",
  adminComponent: String = "com.vex.multispace/com.vex.multispace.admin.MultiSpaceAdminReceiver",
  isDeviceOwner: Boolean = false,
  isProfileOwner: Boolean = false,
  supportsManagedUsers: Boolean = true,
  hasManagedProfile: Boolean = false,
  managedProfilePaused: Boolean = false,
  supportsMultipleUsers: Boolean = true,
  userCount: Int? = 1,
  disallowAddUser: Boolean = false,
  disallowAddManagedProfile: Boolean = false,
  provisioningAllowedManagedProfile: Boolean = true,
  provisioningAllowedDeviceOwner: Boolean = true,
  playStorePresent: Boolean = true,
  playServicesPresent: Boolean = true,
  signatureChecksum: String? = "AbCdEf123",
): DeviceSetup =
  DeviceSetup(
    sdkInt = sdkInt,
    androidRelease = androidRelease,
    manufacturer = manufacturer,
    model = model,
    appPackage = appPackage,
    adminComponent = adminComponent,
    isDeviceOwner = isDeviceOwner,
    isProfileOwner = isProfileOwner,
    supportsManagedUsers = supportsManagedUsers,
    hasManagedProfile = hasManagedProfile,
    managedProfilePaused = managedProfilePaused,
    supportsMultipleUsers = supportsMultipleUsers,
    userCount = userCount,
    disallowAddUser = disallowAddUser,
    disallowAddManagedProfile = disallowAddManagedProfile,
    provisioningAllowedManagedProfile = provisioningAllowedManagedProfile,
    provisioningAllowedDeviceOwner = provisioningAllowedDeviceOwner,
    playStorePresent = playStorePresent,
    playServicesPresent = playServicesPresent,
    signatureChecksum = signatureChecksum,
  )

class FakeSetupGateway : SetupGateway {
  var setup: DeviceSetup = deviceSetup()
  var fail = false
  var lastThreadName: String? = null

  override fun readSetup(): DeviceSetup {
    lastThreadName = Thread.currentThread().name
    if (fail) throw IllegalStateException("device inspection failed")
    return setup
  }
}

/** Permission state a test can set directly, with the same rules the real gateway applies. */
class FakePermissionGateway : PermissionGateway {
  override val appPackage: String = "com.vex.multispace"
  override var sdkInt: Int = 34
  var lastThreadName: String? = null
  var declared: Set<String> =
    setOf(
      "android.permission.POST_NOTIFICATIONS",
      "android.permission.GET_ACCOUNTS",
    )
  val granted = mutableSetOf<String>()
  val asked = mutableSetOf<String>()
  val canAsk = mutableMapOf<String, Boolean>()
  val specialOn = mutableSetOf<String>()
  val openedSpecs = mutableListOf<String>()
  var openFails = false

  override fun declaredPermissions(): Set<String> = declared

  override fun probe(spec: PermissionSpec): PermissionProbe {
    lastThreadName = Thread.currentThread().name
    return when (spec.kind) {
      PermissionKind.RUNTIME ->
        PermissionProbe(
          granted = spec.permission in granted,
          askedBefore = spec.permission in asked,
          canAskAgain = canAsk[spec.permission] ?: true,
        )
      PermissionKind.SPECIAL ->
        PermissionProbe(
          granted = spec.id in specialOn,
          askedBefore = true,
          canAskAgain = false,
        )
      else ->
        PermissionProbe(
          granted = spec.permission in granted,
          askedBefore = true,
          canAskAgain = false,
        )
    }
  }

  override fun markAsked(permission: String) {
    asked.add(permission)
  }

  override fun openSpecialAccess(spec: PermissionSpec): Result<Unit> {
    openedSpecs.add(spec.id)
    return if (openFails) {
      Result.failure(DomainException(DomainError.Unexpected("NO_SETTINGS_SCREEN")))
    } else {
      Result.success(Unit)
    }
  }
}

/** A space console whose apps and freeze results a test can set directly. */
class FakeSpaceConsoleGateway : SpaceConsoleGateway {
  var name: String = "Work"
  var storeInstalled: Boolean = true
  var spaceHome: Boolean = false
  var appsInSpace: Int? = 1
  var phoneApps: List<PhoneApp> = emptyList()
  var apps: List<SpaceAppEntry> = emptyList()
  var freezeError: DomainError? = null
  val freezeCalls = mutableListOf<Pair<String, Boolean>>()

  override fun spaceName(): String = name

  override fun isStoreInstalled(): Boolean = storeInstalled

  override suspend fun enableStore(): Result<Boolean> = Result.success(storeInstalled)

  override fun isSpaceHome(): Boolean = spaceHome

  override suspend fun useSpaceHome(): Result<Unit> {
    spaceHome = true
    return Result.success(Unit)
  }

  override suspend fun appCount(): Int? = appsInSpace

  override suspend fun phoneAppsToBring(): List<PhoneApp> = phoneApps

  override suspend fun bringIn(packageName: String): Result<Unit> = Result.success(Unit)

  override suspend fun apps(): List<SpaceAppEntry> = apps

  var received: List<String> = emptyList()

  override suspend fun receivedFiles(): List<String> = received

  override suspend fun setFrozen(
    packageName: String,
    frozen: Boolean,
  ): Result<Unit> {
    freezeError?.let { return Result.failure(DomainException(it)) }
    freezeCalls.add(packageName to frozen)
    apps = apps.map { if (it.packageName == packageName) it.copy(frozen = frozen) else it }
    return Result.success(Unit)
  }
}
