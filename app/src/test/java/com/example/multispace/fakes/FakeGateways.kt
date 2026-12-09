package com.example.multispace.fakes

import com.example.multispace.domain.gateway.AdminAuthGateway
import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.Clock
import com.example.multispace.domain.gateway.DiagnosticsGateway
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.ProfileGateway
import com.example.multispace.domain.gateway.TokenGateway
import com.example.multispace.domain.model.AdminToken
import com.example.multispace.domain.model.AdminVerifyResult
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.CloneApp
import com.example.multispace.domain.model.CloneMethod
import com.example.multispace.domain.model.DiagnosticsSnapshot
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.FreezeBatchResult
import com.example.multispace.domain.model.SecurityStatus
import com.example.multispace.domain.model.TokenDuration
import com.example.multispace.domain.provisioning.ProvisioningEvent
import com.example.multispace.domain.repository.DomainException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

class FakeClock(var currentMs: Long = 1_000_000L) : Clock {
  override fun nowMillis(): Long = currentMs
}

class FakeProfileBridge : ProfileBridge {
  var pingResult: BridgeResult<Boolean> = BridgeResult.Success(true)
  var setupCalls: Int = 0
  var enableSystemResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var playStoreResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var affiliatedResult: BridgeResult<Boolean> = BridgeResult.Success(false)
  var apkFallbackResult: BridgeResult<CloneMethod> = BridgeResult.Success(CloneMethod.APK_INSTALLER)
  var suspendFailedPackages: List<String> = emptyList()
  var suspendBridgeOverride: BridgeResult<FreezeBatchResult>? = null
  var renameResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var wipeResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  var uninstallResult: BridgeResult<Unit> = BridgeResult.Success(Unit)
  val suspendedCalls = mutableListOf<Pair<List<String>, Boolean>>()
  var onEnableSystemApp: ((String) -> Unit)? = null
  var onRequestUninstall: ((String) -> Unit)? = null

  override suspend fun ping(): BridgeResult<Boolean> = pingResult

  override suspend fun ensurePostProvisioningSetup(profileName: String): BridgeResult<Unit> {
    setupCalls += 1
    return BridgeResult.Success(Unit)
  }

  override suspend fun enableSystemApp(packageName: String): BridgeResult<Unit> {
    if (enableSystemResult is BridgeResult.Success) {
      onEnableSystemApp?.invoke(packageName)
    }
    return enableSystemResult
  }

  override suspend fun openPlayStoreInWorkProfile(packageName: String): BridgeResult<Unit> = playStoreResult

  override suspend fun installExistingIfAffiliated(packageName: String): BridgeResult<Boolean> =
    affiliatedResult

  override suspend fun installApkFallback(packageName: String): BridgeResult<CloneMethod> =
    apkFallbackResult

  override suspend fun setPackagesSuspended(
    packages: List<String>,
    suspended: Boolean,
  ): BridgeResult<FreezeBatchResult> {
    suspendedCalls.add(packages to suspended)
    suspendBridgeOverride?.let { return it }
    val failed = packages.filter { it in suspendFailedPackages }
    return BridgeResult.Success(
      FreezeBatchResult(
        attemptedCount = packages.size,
        succeededCount = packages.size - failed.size,
        failedPackages = failed,
      ),
    )
  }

  override suspend fun renameProfile(newName: String): BridgeResult<Unit> = renameResult

  override suspend fun wipeProfile(): BridgeResult<Unit> = wipeResult

  override suspend fun requestUninstallInWorkProfile(packageName: String): BridgeResult<Unit> {
    if (uninstallResult is BridgeResult.Success) {
      onRequestUninstall?.invoke(packageName)
    }
    return uninstallResult
  }
}

class FakeProfileGateway : ProfileGateway {
  var featureSupported: Boolean = true
  var hasManagedProfile: Boolean = false
  var isPaused: Boolean = false
  var provisioningAllowed: Boolean = true
  var disallowAddManagedProfile: Boolean = false
  var resumeThrowsSecurity: Boolean = false
  var savedName: String = "MultiSpace Work"

  override suspend fun inspectEnvironment(bridge: ProfileBridge): ProvisioningEvent.PreCheckResult {
    val answered =
      if (hasManagedProfile && !isPaused) {
        (bridge.ping() as? BridgeResult.Success)?.value == true
      } else {
        false
      }
    return ProvisioningEvent.PreCheckResult(
      featureSupported = featureSupported,
      hasManagedProfile = hasManagedProfile,
      bridgeAnswered = answered,
      isProfilePaused = isPaused,
      provisioningAllowed = provisioningAllowed,
      disallowAddManagedProfile = disallowAddManagedProfile,
    )
  }

  override suspend fun requestQuietMode(paused: Boolean): Result<Boolean> {
    if (resumeThrowsSecurity) {
      return Result.failure(DomainException(DomainError.SecurityDenied))
    }
    isPaused = paused
    return Result.success(isPaused)
  }

  override fun isWorkProfilePaused(): Boolean = isPaused

  override fun isWorkProfilePresent(): Boolean = hasManagedProfile

  override fun getDefaultProfileName(): String = "MultiSpace Work"

  override fun getSavedProfileName(): String = savedName

  override fun saveProfileName(name: String) {
    savedName = name
  }
}

class FakePackageGateway : PackageGateway {
  var primaryAppsResult: Result<List<AppEntry>> = Result.success(emptyList())
  var workApps: MutableList<CloneApp> = mutableListOf()
  var workAppsError: DomainError? = null
  var systemPackages: MutableSet<String> = mutableSetOf()
  var launchWorkResult: Result<Unit> = Result.success(Unit)
  var launchPrimaryResult: Result<Unit> = Result.success(Unit)
  var awaitAddResult: Boolean = false
  var awaitRemoveResult: Boolean = true
  val workChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

  override suspend fun getPrimaryLaunchableApps(excludePackage: String): Result<List<AppEntry>> {
    return primaryAppsResult.map { list -> list.filterNot { it.packageName == excludePackage } }
  }

  override suspend fun getWorkApps(): Result<List<CloneApp>> {
    workAppsError?.let { return Result.failure(DomainException(it)) }
    return Result.success(workApps.toList())
  }

  override suspend fun isPackageInWorkProfile(packageName: String): Boolean {
    return workApps.any { it.packageName == packageName }
  }

  override suspend fun isSystemApp(packageName: String): Boolean = packageName in systemPackages

  override suspend fun launchInWorkProfile(packageName: String): Result<Unit> = launchWorkResult

  override suspend fun launchInPrimaryProfile(packageName: String): Result<Unit> = launchPrimaryResult

  override suspend fun awaitPackageAddedInWorkProfile(packageName: String, timeoutMs: Long): Boolean {
    return awaitAddResult || isPackageInWorkProfile(packageName)
  }

  override suspend fun awaitPackageRemovedInWorkProfile(packageName: String, timeoutMs: Long): Boolean {
    return awaitRemoveResult && !isPackageInWorkProfile(packageName)
  }

  override fun observeWorkProfileChanges(): Flow<Unit> = workChanges
}

class FakeAdminAuthGateway(var configured: Boolean = false) : AdminAuthGateway {
  var storedPin: String? = null
  var failedAttempts = 0
  var lockedSeconds = 0L

  override fun isAdminConfigured(): Boolean = configured

  override fun setupAdminPin(pin: String): Result<Unit> {
    if (pin.length < 6) return Result.failure(DomainException(DomainError.InvalidInput("pin")))
    storedPin = pin
    configured = true
    return Result.success(Unit)
  }

  override fun verifyAdminPin(pin: String): AdminVerifyResult {
    if (lockedSeconds > 0L) return AdminVerifyResult.LockedOut(lockedSeconds)
    return if (pin == storedPin) {
      failedAttempts = 0
      AdminVerifyResult.Success
    } else {
      failedAttempts += 1
      if (failedAttempts >= 5) {
        lockedSeconds = 30L
        AdminVerifyResult.LockedOut(30L)
      } else {
        AdminVerifyResult.WrongPin
      }
    }
  }

  override fun changeAdminPin(currentPin: String, newPin: String): Result<Unit> {
    if (verifyAdminPin(currentPin) != AdminVerifyResult.Success) {
      return Result.failure(DomainException(DomainError.SecurityDenied))
    }
    return setupAdminPin(newPin)
  }
}

class FakeTokenGateway : TokenGateway {
  private val tokens = mutableMapOf<String, AdminToken>()
  private val gated = mutableSetOf<String>()
  var signatureValidOverride: Boolean = true

  override fun issueToken(packageName: String, duration: TokenDuration, nowMs: Long): Result<AdminToken> {
    val exp = duration.millis?.let { nowMs + it }
    val token =
      AdminToken(
        tokenId = "tok_$packageName",
        packageName = packageName,
        issuedAtMs = nowMs,
        expiresAtMs = exp,
        signedPayload = "MS1.tok_$packageName.$nowMs.${exp ?: 0}.sig",
      )
    tokens[packageName] = token
    return Result.success(token)
  }

  override fun getToken(packageName: String): AdminToken? = tokens[packageName]

  override fun getAllTokens(): Map<String, AdminToken> = tokens.toMap()

  override fun revokeToken(packageName: String) {
    tokens.remove(packageName)
  }

  override fun verifyTokenSignature(token: AdminToken): Boolean = signatureValidOverride

  override fun isTokenGatingEnabled(packageName: String): Boolean = packageName in gated

  override fun setTokenGatingEnabled(packageName: String, enabled: Boolean) {
    if (enabled) gated.add(packageName) else gated.remove(packageName)
  }
}

class FakeDiagnosticsGateway : DiagnosticsGateway {
  val recordedEvents = mutableListOf<String>()
  var currentSecurityStatus = SecurityStatus(isIntegrityValid = true, isDebuggerAttached = false)

  override fun recordEvent(eventCode: String) {
    recordedEvents.add(eventCode)
  }

  override fun getSnapshot(profileStateSummary: String, securityStatus: SecurityStatus): DiagnosticsSnapshot {
    return DiagnosticsSnapshot(
      androidRelease = "15",
      sdkInt = 35,
      manufacturer = "Google",
      model = "Pixel",
      profileStateSummary = profileStateSummary,
      securitySummary = if (securityStatus.isIntegrityValid) "OK" else "WARN",
      recentEvents = recordedEvents.takeLast(20),
    )
  }

  override fun getSecurityStatus(): SecurityStatus = currentSecurityStatus
}
