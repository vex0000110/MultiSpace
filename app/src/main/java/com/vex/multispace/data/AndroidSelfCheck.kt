package com.vex.multispace.data

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import com.vex.multispace.admin.ProfilePostProvisioner
import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.gateway.SelfCheckGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType

/**
 * The self-check's hands: every call here goes to the phone, through the same gateways the rest of
 * the app uses, so a step that passes proves the real path and not a copy of it.
 */
class AndroidSelfCheck(
  private val context: Context,
  private val spaces: AndroidSpaceGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
) : SelfCheckGateway {
  override fun isDeviceOwner(): Boolean = spaces.isDeviceOwner()

  override fun supportsMultipleUsers(): Boolean =
    try {
      UserManager.supportsMultipleUsers()
    } catch (_: RuntimeException) {
      false
    }

  override suspend fun createTestSpace(name: String): Result<SpaceItem> = spaces.createExtraUser(name)

  override suspend fun extraSpaceSerials(): Result<List<Long>> =
    spaces.listSpaces(bridge, packageGateway).map { items ->
      items.filter { it.type == SpaceType.EXTRA_USER }.map { it.userSerial }
    }

  override suspend fun removeSpace(userSerial: Long): Result<Unit> = spaces.removeExtraUser(userSerial)

  /**
   * Whether this app is installed inside that space. The space is found by asking the device policy
   * manager for the secondary users, so no hidden reverse of the serial lookup is needed. Android
   * will not answer for a user this copy may not read, and that refusal is reported as a refusal
   * rather than as "not installed".
   */
  override suspend fun ourAppInSpace(userSerial: Long): Result<Boolean> {
    // Extra users cannot exist below Android 9 either, so there is nothing to look inside.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
      return Result.failure(DomainException(DomainError.UnsupportedOnThisAndroid))
    }
    val policy =
      context.getSystemService(DevicePolicyManager::class.java)
        ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    val users = context.getSystemService(UserManager::class.java)
    val target =
      try {
        policy
          .getSecondaryUsers(ProfilePostProvisioner.adminComponent(context))
          .firstOrNull { users?.getSerialNumberForUser(it) == userSerial }
      } catch (_: RuntimeException) {
        null
      } ?: return Result.failure(DomainException(DomainError.Unexpected("USER_NOT_FOUND")))
    val launcher =
      context.getSystemService(LauncherApps::class.java)
        ?: return Result.failure(DomainException(DomainError.Unexpected("NO_LAUNCHER_APPS")))
    return try {
      launcher.getApplicationInfo(context.packageName, 0, target)
      Result.success(true)
    } catch (_: PackageManager.NameNotFoundException) {
      Result.success(false)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("SPACE_READ")))
    }
  }

  override fun hasManagedProfile(): Boolean = spaces.isManagedProfilePresent()

  override suspend fun pingProfile(): BridgeResult<Boolean> = bridge.ping()
}
