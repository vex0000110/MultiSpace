package com.example.multispace.domain.gateway

import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.SpaceApp
import com.example.multispace.domain.model.SpaceEnvironment
import com.example.multispace.domain.model.SpaceItem
import kotlinx.coroutines.flow.Flow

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

  suspend fun renameProfile(newName: String): BridgeResult<Unit>

  suspend fun wipeProfile(): BridgeResult<Unit>

  suspend fun requestUninstallInWorkProfile(packageName: String): BridgeResult<Unit>
}

interface SpaceGateway {
  suspend fun inspectEnvironment(bridge: ProfileBridge): SpaceEnvironment

  suspend fun listSpaces(bridge: ProfileBridge, packageGateway: PackageGateway): Result<List<SpaceItem>>

  suspend fun createExtraUser(name: String): Result<SpaceItem>

  suspend fun switchToExtraUser(userSerial: Long): Result<Boolean>

  suspend fun removeExtraUser(userSerial: Long): Result<Unit>

  suspend fun requestManagedQuietMode(paused: Boolean): Result<Boolean>

  fun isManagedProfilePaused(): Boolean

  fun isManagedProfilePresent(): Boolean

  fun isDeviceOwner(): Boolean

  fun getManagedProfileName(): String

  fun saveManagedProfileName(name: String)

  fun renameExtraUserLabel(userSerial: Long, name: String)
}

interface PackageGateway {
  suspend fun getPrimaryLaunchableApps(excludePackage: String): Result<List<AppEntry>>

  suspend fun getManagedProfileApps(): Result<List<SpaceApp>>

  suspend fun isPackageInManagedProfile(packageName: String): Boolean

  suspend fun isSystemApp(packageName: String): Boolean

  suspend fun launchInManagedProfile(packageName: String): Result<Unit>

  suspend fun awaitPackageAddedInManagedProfile(packageName: String, timeoutMs: Long): Boolean

  suspend fun awaitPackageRemovedInManagedProfile(packageName: String, timeoutMs: Long): Boolean

  fun observeManagedProfileChanges(): Flow<Unit>
}
