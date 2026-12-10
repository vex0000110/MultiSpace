package com.vex.multispace.data

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.edit
import com.vex.multispace.R
import com.vex.multispace.admin.AdminExtras
import com.vex.multispace.admin.ProfilePostProvisioner
import com.vex.multispace.bridge.BridgeContract
import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.gateway.SpaceGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceEnvironment
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import kotlinx.coroutines.delay

class AndroidSpaceGateway(
  private val context: Context,
) : SpaceGateway {
  private val prefs = context.getSharedPreferences("multispace_spaces", Context.MODE_PRIVATE)
  private val dpm: DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)
  private val userManager: UserManager? = context.getSystemService(UserManager::class.java)

  /**
   * The other profile of this device, or null when there is none or when this copy already
   * runs inside it. Whether that profile is really ours is proven separately by the bridge:
   * only the profile-owner copy can answer a command.
   */
  fun findManagedProfileUser(): UserHandle? {
    val manager = userManager ?: return null
    if (isProfileOwnerCopy()) return null
    val self = Process.myUserHandle()
    return try {
      manager.userProfiles.firstOrNull { it != self }
    } catch (_: RuntimeException) {
      null
    }
  }

  private fun isProfileOwnerCopy(): Boolean =
    try {
      dpm?.isProfileOwnerApp(context.packageName) ?: false
    } catch (_: RuntimeException) {
      false
    }

  override suspend fun inspectEnvironment(bridge: ProfileBridge): SpaceEnvironment {
    val featureManagedUsers =
      try {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_MANAGED_USERS)
      } catch (_: RuntimeException) {
        false
      }

    val workUser = findManagedProfileUser()
    val hasManagedProfile = workUser != null
    val isPaused = if (workUser != null) isQuietMode(workUser) else false

    val bridgeAnswered =
      if (hasManagedProfile && !isPaused) {
        when (val ping = bridge.ping()) {
          is BridgeResult.Success -> ping.value
          is BridgeResult.Unreachable -> false
          is BridgeResult.Error -> false
        }
      } else {
        false
      }

    val disallowAddManaged =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        try {
          @Suppress("DEPRECATION")
          userManager?.hasUserRestriction(UserManager.DISALLOW_ADD_MANAGED_PROFILE) ?: false
        } catch (_: RuntimeException) {
          false
        }
      } else {
        false
      }

    val provisioningAllowed =
      try {
        dpm?.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE) ?: false
      } catch (_: RuntimeException) {
        false
      }

    val supportsMultipleUsers =
      try {
        UserManager.supportsMultipleUsers()
      } catch (_: RuntimeException) {
        false
      }

    // DevicePolicyManager.getSecondaryUsers, the only way to list, switch and remove the
    // spaces we create, is Android 9+. Below that a space could be created and never managed.
    val supportsSecondaryUserManagement = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    val disallowAddUser =
      try {
        @Suppress("DEPRECATION")
        userManager?.hasUserRestriction(UserManager.DISALLOW_ADD_USER) ?: false
      } catch (_: RuntimeException) {
        false
      }

    return SpaceEnvironment(
      featureManagedUsers = featureManagedUsers,
      hasManagedProfile = hasManagedProfile,
      bridgeAnswered = bridgeAnswered,
      isManagedPaused = isPaused,
      provisioningAllowed = provisioningAllowed,
      disallowAddManaged = disallowAddManaged,
      isDeviceOwner = isDeviceOwner(),
      supportsMultipleUsers = supportsMultipleUsers,
      supportsSecondaryUserManagement = supportsSecondaryUserManagement,
      disallowAddUser = disallowAddUser,
    )
  }

  override suspend fun listSpaces(
    bridge: ProfileBridge,
    packageGateway: PackageGateway,
  ): Result<List<SpaceItem>> {
    val manager = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_USER_MANAGER")))
    val items = mutableListOf<SpaceItem>()

    val workUser = findManagedProfileUser()
    if (workUser != null) {
      val paused = isQuietMode(workUser)
      val answered =
        if (paused) {
          false
        } else {
          when (val ping = bridge.ping()) {
            is BridgeResult.Success -> ping.value
            else -> false
          }
        }
      // Only claim the profile as ours when our agent answers it. A profile that is paused
      // cannot answer, so it is shown with a "paused" state rather than silently dropped.
      if (answered || paused) {
        val appCount = if (paused) null else packageGateway.listManagedApps().getOrNull()?.size
        items.add(
          SpaceItem(
            id = "managed_profile",
            userSerial = serialOf(manager, workUser),
            type = SpaceType.MANAGED_PROFILE,
            name = getManagedProfileName(),
            isActive = !paused,
            isPaused = paused,
            appCount = appCount,
          ),
        )
      }
    }

    if (isDeviceOwner()) {
      forEachSecondaryUser { index, user ->
        val serial = serialOf(manager, user)
        if (serial >= 0L) {
          val running =
            try {
              manager.isUserRunning(user)
            } catch (_: RuntimeException) {
              false
            }
          items.add(
            SpaceItem(
              id = "user_$serial",
              userSerial = serial,
              type = SpaceType.EXTRA_USER,
              name = extraUserName(serial, index + 1),
              isActive = running,
              isPaused = false,
              appCount = null,
            ),
          )
        }
      }
    }

    return Result.success(items)
  }

  /**
   * The apps the phone shows in its launcher, package and label. This is the list a new space is
   * offered, and it has to be read here: once the space exists, the personal side can no longer
   * hand anything to it.
   */
  private fun phoneApps(): List<Pair<String, String>> =
    try {
      val launcher = context.getSystemService(LauncherApps::class.java)
      if (launcher == null) {
        emptyList()
      } else {
        val apps = mutableListOf<Pair<String, String>>()
        for (activity in launcher.getActivityList(null, Process.myUserHandle())) {
          val info = activity.applicationInfo
          val packageName = info.packageName
          val seen = apps.any { it.first == packageName }
          if (packageName == context.packageName || seen) continue
          val raw = info.loadLabel(context.packageManager).toString()
          apps.add(packageName to raw.ifBlank { packageName })
        }
        apps.sortedBy { it.second.lowercase() }
      }
    } catch (_: RuntimeException) {
      emptyList()
    }

  override suspend fun createExtraUser(name: String): Result<SpaceItem> {
    val policy = dpm ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    val manager = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_USER_MANAGER")))
    if (!isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    val admin = ProfilePostProvisioner.adminComponent(context)
    return try {
      val user =
        policy.createAndManageUser(
          admin,
          name,
          admin,
          // The only moment the personal side can tell the new space anything: the affiliation id
          // (without which Android refuses to install existing packages into it) and its name.
          AdminExtras.build(
            affiliationId = ensureAffiliationId(policy, admin),
            spaceName = name,
            phoneApps = phoneApps(),
          ),
          // LEAVE_ALL_SYSTEM_APPS_ENABLED matters more than it looks: without it Android gives
          // the new user only the minimum it needs to run (dialer, contacts, messages, a file
          // browser), so a space created without it starts with almost nothing in it and no
          // store. SKIP_SETUP_WIZARD still skips the first-run wizard, which would ask for an
          // account and a screen lock before the user ever sees the space.
          DevicePolicyManager.SKIP_SETUP_WIZARD or
            DevicePolicyManager.LEAVE_ALL_SYSTEM_APPS_ENABLED,
        ) ?: return Result.failure(DomainException(DomainError.Unexpected("NULL_USER")))

      val serial = serialOf(manager, user)
      if (serial < 0L) {
        // The space exists but the phone would not give its stable id, so it could never be
        // named, switched to or removed from the list again. Remove it instead of leaving a
        // space on the phone that this app cannot show.
        try {
          policy.removeUser(admin, user)
        } catch (_: RuntimeException) {
        }
        return Result.failure(DomainException(DomainError.Unexpected("USER_SERIAL")))
      }
      renameExtraUserLabel(serial, name)
      Result.success(
        SpaceItem(
          id = "user_$serial",
          userSerial = serial,
          type = SpaceType.EXTRA_USER,
          name = name,
          isActive =
            try {
              manager.isUserRunning(user)
            } catch (_: RuntimeException) {
              false
            },
          isPaused = false,
          appCount = null,
        ),
      )
    } catch (e: SecurityException) {
      Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    } catch (e: RuntimeException) {
      Result.failure(DomainException(mapUserOperation(e)))
    }
  }

  /**
   * The affiliation id shared with the spaces this app creates. A space that is not affiliated
   * may not receive a package that already exists on the phone, so the id is created once on the
   * personal side and handed to every space at creation.
   */
  private fun ensureAffiliationId(
    policy: DevicePolicyManager,
    admin: android.content.ComponentName,
  ): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return ""
    return try {
      val existing = policy.getAffiliationIds(admin).firstOrNull()
      if (!existing.isNullOrBlank()) {
        existing
      } else {
        // Any opaque string works as long as both sides of the device agree on it, so a
        // timestamp keeps this free of a chain of calls that reads worse than it is.
        val created = "multispace-" + System.currentTimeMillis()
        policy.setAffiliationIds(admin, setOf(created))
        created
      }
    } catch (_: SecurityException) {
      ""
    } catch (_: RuntimeException) {
      ""
    }
  }

  /**
   * Maps the user-operation failure to plain language. UserOperationException only exists
   * from Android 9, so the cast is guarded and older versions fall back to a generic code.
   */
  private fun mapUserOperation(error: RuntimeException): DomainError {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      if (error is UserManager.UserOperationException) {
        return mapUserOperationResult(error.userOperationResult)
      }
    }
    return DomainError.Unexpected("CREATE_USER")
  }

  override suspend fun switchToExtraUser(userSerial: Long): Result<Unit> {
    val policy = dpm ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    if (!isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    val target =
      findSecondaryUser(userSerial)
        ?: return Result.failure(DomainException(DomainError.Unexpected("USER_NOT_FOUND")))
    return try {
      val switched = policy.switchUser(ProfilePostProvisioner.adminComponent(context), target)
      if (switched) Result.success(Unit) else Result.failure(DomainException(DomainError.Unexpected("SWITCH_REFUSED")))
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("SWITCH_USER")))
    }
  }

  override suspend fun removeExtraUser(userSerial: Long): Result<Unit> {
    val policy = dpm ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    if (!isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    val target =
      findSecondaryUser(userSerial)
        ?: return Result.failure(DomainException(DomainError.Unexpected("USER_NOT_FOUND")))
    return try {
      val removed = policy.removeUser(ProfilePostProvisioner.adminComponent(context), target)
      if (removed) {
        prefs.edit { remove(extraNameKey(userSerial)) }
        Result.success(Unit)
      } else {
        Result.failure(DomainException(DomainError.Unexpected("REMOVE_REFUSED")))
      }
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("REMOVE_USER")))
    }
  }

  override suspend fun setManagedProfilePaused(paused: Boolean): Result<Boolean> {
    val manager = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_USER_MANAGER")))
    val workUser =
      findManagedProfileUser()
        ?: return Result.failure(DomainException(DomainError.Unexpected("NO_PROFILE")))

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
      // Quiet mode arrived in Android 9.0; older devices must pause from the launcher.
      return Result.failure(DomainException(DomainError.UnsupportedOnThisAndroid))
    }
    return try {
      manager.requestQuietModeEnabled(paused, workUser)
      // The system applies quiet mode asynchronously: wait for the real state before reporting.
      var actual = isQuietMode(workUser)
      var waited = 0L
      while (actual != paused && waited < QUIET_MODE_WAIT_MS) {
        delay(QUIET_MODE_POLL_MS)
        waited += QUIET_MODE_POLL_MS
        actual = isQuietMode(workUser)
      }
      Result.success(actual)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("QUIET_MODE")))
    }
  }

  override fun isManagedProfilePaused(): Boolean {
    val workUser = findManagedProfileUser() ?: return false
    return isQuietMode(workUser)
  }

  override fun isManagedProfilePresent(): Boolean = findManagedProfileUser() != null

  override suspend fun setPersonalAppsSuspended(
    packageNames: List<String>,
    suspended: Boolean,
  ): Result<Int> {
    val policy = dpm ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    if (!isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    // Never suspend the home screen or the keyboard: without them the phone is unusable and
    // the user has no way back into this app to undo it.
    val keepRunning = protectedPackages()
    val targets =
      packageNames
        .filter { it != context.packageName && it !in keepRunning }
        .filter { BridgeContract.isValidPackageName(it) }
        .distinct()
        .toTypedArray()
    if (targets.isEmpty()) return Result.success(0)
    return try {
      val failed =
        policy.setPackagesSuspended(
          ProfilePostProvisioner.adminComponent(context),
          targets,
          suspended,
        )
      Result.success(targets.size - failed.orEmpty().size)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("SUSPEND_APPS")))
    }
  }

  /** Home screens and input methods stay live, so suspending the personal side cannot lock us out. */
  private fun protectedPackages(): Set<String> {
    val manager = context.packageManager
    val result = HashSet<String>()
    try {
      val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
      for (info in manager.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)) {
        result.add(info.activityInfo.packageName)
      }
    } catch (_: RuntimeException) {
    }
    try {
      val imm = context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
      imm?.enabledInputMethodList?.forEach { result.add(it.packageName) }
    } catch (_: RuntimeException) {
    }
    return result
  }

  override fun isDeviceOwner(): Boolean =
    try {
      dpm?.isDeviceOwnerApp(context.packageName) ?: false
    } catch (_: RuntimeException) {
      false
    }

  override fun getManagedProfileName(): String =
    prefs.getString(KEY_MANAGED_NAME, null) ?: context.getString(R.string.default_profile_name)

  override fun saveManagedProfileName(name: String) {
    prefs.edit { putString(KEY_MANAGED_NAME, name) }
  }

  override fun renameExtraUserLabel(
    userSerial: Long,
    name: String,
  ) {
    if (userSerial < 0L) return
    prefs.edit { putString(extraNameKey(userSerial), name) }
  }

  private fun isQuietMode(handle: UserHandle): Boolean =
    try {
      userManager?.isQuietModeEnabled(handle) ?: false
    } catch (_: RuntimeException) {
      false
    }

  private fun serialOf(
    manager: UserManager,
    handle: UserHandle,
  ): Long =
    try {
      manager.getSerialNumberForUser(handle)
    } catch (_: RuntimeException) {
      -1L
    }

  private fun extraUserName(
    serial: Long,
    position: Int,
  ): String =
    prefs.getString(extraNameKey(serial), null)
      ?: context.getString(R.string.default_extra_space_name, position)

  private fun extraNameKey(serial: Long): String = "extra_name_$serial"

  private fun secondaryUsers(): List<UserHandle> {
    if (!isDeviceOwner()) return emptyList()
    // DevicePolicyManager.getSecondaryUsers() is available from Android 9.0.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return emptyList()
    val policy = dpm ?: return emptyList()
    return try {
      policy.getSecondaryUsers(ProfilePostProvisioner.adminComponent(context)).orEmpty()
    } catch (_: SecurityException) {
      emptyList()
    } catch (_: RuntimeException) {
      emptyList()
    }
  }

  private fun forEachSecondaryUser(block: (Int, UserHandle) -> Unit) {
    secondaryUsers().forEachIndexed { index, user -> block(index, user) }
  }

  private fun findSecondaryUser(serial: Long): UserHandle? {
    val manager = userManager ?: return null
    return secondaryUsers().firstOrNull { serialOf(manager, it) == serial }
  }

  private companion object {
    const val KEY_MANAGED_NAME = "managed_profile_name"
    const val QUIET_MODE_WAIT_MS = 2_000L
    const val QUIET_MODE_POLL_MS = 100L
  }
}

/**
 * The result code a user operation failed with, turned into the reason it actually gives.
 * The phone says only "unknown" for most refusals, so multi-user being switched off is claimed
 * only when the phone itself reports that; everywhere else the real code is passed through.
 */
private fun mapUserOperationResult(result: Int): DomainError =
  when (result) {
    UserManager.USER_OPERATION_ERROR_MAX_USERS -> DomainError.MaxUsersReached
    UserManager.USER_OPERATION_ERROR_UNKNOWN ->
      if (UserManager.supportsMultipleUsers()) {
        DomainError.Unexpected("USER_OPERATION_UNKNOWN")
      } else {
        DomainError.MultiUserDisabled
      }
    else -> DomainError.Unexpected("USER_OPERATION_$result")
  }
