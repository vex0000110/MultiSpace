package com.example.multispace.domain.gateway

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
import kotlinx.coroutines.flow.Flow

interface Clock {
  fun nowMillis(): Long
}

sealed interface BridgeResult<out T> {
  data class Success<T>(val value: T) : BridgeResult<T>

  data object Unreachable : BridgeResult<Nothing>

  data class Error(val error: DomainError) : BridgeResult<Nothing>
}

interface ProfileBridge {
  suspend fun ping(): BridgeResult<Boolean>

  suspend fun ensurePostProvisioningSetup(profileName: String): BridgeResult<Unit>

  suspend fun enableSystemApp(packageName: String): BridgeResult<Unit>

  suspend fun openPlayStoreInWorkProfile(packageName: String): BridgeResult<Unit>

  suspend fun installExistingIfAffiliated(packageName: String): BridgeResult<Boolean>

  suspend fun installApkFallback(packageName: String): BridgeResult<CloneMethod>

  suspend fun setPackagesSuspended(
    packages: List<String>,
    suspended: Boolean,
  ): BridgeResult<FreezeBatchResult>

  suspend fun renameProfile(newName: String): BridgeResult<Unit>

  suspend fun wipeProfile(): BridgeResult<Unit>

  suspend fun requestUninstallInWorkProfile(packageName: String): BridgeResult<Unit>
}

interface ProfileGateway {
  suspend fun inspectEnvironment(bridge: ProfileBridge): ProvisioningEvent.PreCheckResult

  suspend fun requestQuietMode(paused: Boolean): Result<Boolean>

  fun isWorkProfilePaused(): Boolean

  fun isWorkProfilePresent(): Boolean

  fun getDefaultProfileName(): String

  fun getSavedProfileName(): String

  fun saveProfileName(name: String)
}

interface PackageGateway {
  suspend fun getPrimaryLaunchableApps(excludePackage: String): Result<List<AppEntry>>

  suspend fun getWorkApps(): Result<List<CloneApp>>

  suspend fun isPackageInWorkProfile(packageName: String): Boolean

  suspend fun isSystemApp(packageName: String): Boolean

  suspend fun launchInWorkProfile(packageName: String): Result<Unit>

  suspend fun launchInPrimaryProfile(packageName: String): Result<Unit>

  suspend fun awaitPackageAddedInWorkProfile(packageName: String, timeoutMs: Long): Boolean

  suspend fun awaitPackageRemovedInWorkProfile(packageName: String, timeoutMs: Long): Boolean

  fun observeWorkProfileChanges(): Flow<Unit>
}

interface AdminAuthGateway {
  fun isAdminConfigured(): Boolean

  fun setupAdminPin(pin: String): Result<Unit>

  fun verifyAdminPin(pin: String): AdminVerifyResult

  fun changeAdminPin(currentPin: String, newPin: String): Result<Unit>
}

interface TokenGateway {
  fun issueToken(packageName: String, duration: TokenDuration, nowMs: Long): Result<AdminToken>

  fun getToken(packageName: String): AdminToken?

  fun getAllTokens(): Map<String, AdminToken>

  fun revokeToken(packageName: String)

  fun verifyTokenSignature(token: AdminToken): Boolean

  fun isTokenGatingEnabled(packageName: String): Boolean

  fun setTokenGatingEnabled(packageName: String, enabled: Boolean)
}

interface DiagnosticsGateway {
  fun recordEvent(eventCode: String)

  fun getSnapshot(profileStateSummary: String, securityStatus: SecurityStatus): DiagnosticsSnapshot

  fun getSecurityStatus(): SecurityStatus
}
