package com.example.multispace.data.android

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.example.R
import com.example.multispace.data.admin.ProfilePostProvisioner
import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.SpaceGateway
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceEnvironment
import com.example.multispace.domain.model.SpaceItem
import com.example.multispace.domain.model.SpaceType

class AndroidSpaceGateway(private val context: Context) : SpaceGateway {

  private val prefs = context.getSharedPreferences("multispace_spaces", Context.MODE_PRIVATE)
  private val dpm: DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)
  private val userManager: UserManager? = context.getSystemService(UserManager::class.java)

  fun findManagedUserHandle(): UserHandle? {
    val um = userManager ?: return null
    val self = Process.myUserHandle()
    return try {
      um.userProfiles.firstOrNull { it != self }
    } catch (_: RuntimeException) {
      null
    }
  }

  override suspend fun inspectEnvironment(bridge: ProfileBridge): SpaceEnvironment {
    val featureManagedUsers =
      try {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_MANAGED_USERS)
      } catch (_: RuntimeException) {
        false
      }

    val workUser = findManagedUserHandle()
    val hasManagedProfile = workUser != null
    val isManagedPaused =
      if (workUser != null) {
        try {
          userManager?.isQuietModeEnabled(workUser) ?: false
        } catch (_: RuntimeException) {
          false
        }
      } else {
        false
      }

    val bridgeAnswered =
      if (hasManagedProfile && !isManagedPaused) {
        when (val ping = bridge.ping()) {
          is BridgeResult.Success -> ping.value
          is BridgeResult.Unreachable,
          is BridgeResult.Error -> false
        }
      } else {
        false
      }

    val disallowAddManaged =
      try {
        @Suppress("DEPRECATION")
        userManager?.hasUserRestriction(UserManager.DISALLOW_ADD_MANAGED_PROFILE) ?: false
      } catch (_: RuntimeException) {
        false
      }

    val provisioningAllowed =
      try {
        dpm?.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE) ?: false
      } catch (_: RuntimeException) {
        false
      }

    val deviceOwner = isDeviceOwner()
    val disallowAddUser =
      try {
        userManager?.hasUserRestriction(UserManager.DISALLOW_ADD_USER) ?: false
      } catch (_: RuntimeException) {
        false
      }
    val supportsMultiUser =
      try {
        UserManager.supportsMultipleUsers()
      } catch (_: RuntimeException) {
        false
      }

    return SpaceEnvironment(
      featureManagedUsers = featureManagedUsers,
      hasManagedProfile = hasManagedProfile,
      bridgeAnswered = bridgeAnswered,
      isManagedPaused = isManagedPaused,
      provisioningAllowed = provisioningAllowed,
      disallowAddManaged = disallowAddManaged,
      isDeviceOwner = deviceOwner,
      maxUsersReached = disallowAddUser || !supportsMultiUser,
    )
  }

  override suspend fun listSpaces(
    bridge: ProfileBridge,
    packageGateway: PackageGateway,
  ): Result<List<SpaceItem>> {
    val um = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_UM")))
    val items = mutableListOf<SpaceItem>()

    val workUser = findManagedUserHandle()
    if (workUser != null) {
      val paused = isManagedProfilePaused()
      val isOurs =
        if (!paused) {
          (bridge.ping() as? BridgeResult.Success)?.value == true
        } else {
          true
        }
      if (isOurs || paused) {
        val appCount =
          if (!paused) {
            packageGateway.getManagedProfileApps().getOrNull()?.size
          } else {
            null
          }
        val serial =
          try {
            um.getSerialNumberForUser(workUser)
          } catch (_: RuntimeException) {
            -1L
          }
        items.add(
          SpaceItem(
            id = "managed_profile",
            userSerial = serial,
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
      val admin = ProfilePostProvisioner.adminComponent(context)
      val secondaryUsers =
        try {
          dpm?.getSecondaryUsers(admin).orEmpty()
        } catch (_: SecurityException) {
          emptyList()
        } catch (_: RuntimeException) {
          emptyList()
        }

      secondaryUsers.forEachIndexed { idx, user ->
        val serial =
          try {
            um.getSerialNumberForUser(user)
          } catch (_: RuntimeException) {
            -1L
          }
        if (serial >= 0L) {
          val running =
            try {
              um.isUserRunning(user)
            } catch (_: RuntimeException) {
              false
            }
          val label =
            prefs.getString(extraUserNameKey(serial), null)
              ?: context.getString(R.string.default_extra_space_name, idx + 1)
          items.add(
            SpaceItem(
              id = "user_$serial",
              userSerial = serial,
              type = SpaceType.EXTRA_USER,
              name = label,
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

  override suspend fun createExtraUser(name: String): Result<SpaceItem> {
    val devicePolicy = dpm ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DPM")))
    val um = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_UM")))
    if (!isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    val admin = ProfilePostProvisioner.adminComponent(context)
    return try {
      val user =
        devicePolicy.createAndManageUser(
          admin,
          name,
          admin,
          null,
          DevicePolicyManager.SKIP_SETUP_WIZARD,
        ) ?: return Result.failure(DomainException(DomainError.Unexpected("NULL_USER")))

      val serial = um.getSerialNumberForUser(user)
      renameExtraUserLabel(serial, name)
      Result.success(
        SpaceItem(
          id = "user_$serial",
          userSerial = serial,
          type = SpaceType.EXTRA_USER,
          name = name,
          isActive = um.isUserRunning(user),
          isPaused = false,
          appCount = null,
        ),
      )
    } catch (e: UserManager.UserOperationException) {
      val error =
        when (e.userOperationResult) {
          UserManager.USER_OPERATION_ERROR_MAX_USERS -> DomainError.MaxUsersReached
          else -> DomainError.Unexpected("USER_OP_${e.userOperationResult}")
        }
      Result.failure(DomainException(error))
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("CREATE_USER")))
    }
  }

  override suspend fun switchToExtraUser(userSerial: Long): Result<Boolean> {
    val devicePolicy = dpm ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DPM")))
    val um = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_UM")))
    if (!isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    val admin = ProfilePostProvisioner.adminComponent(context)
    val targetUser =
      findSecondaryUserBySerial(devicePolicy, um, admin, userSerial)
        ?: return Result.failure(DomainException(DomainError.UserSwitchFailed))

    return try {
      val switched = devicePolicy.switchUser(admin, targetUser)
      if (!switched) {
        Result.failure(DomainException(DomainError.UserSwitchFailed))
      } else {
        val verifiedRunning = um.isUserRunning(targetUser)
        Result.success(verifiedRunning)
      }
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.UserSwitchFailed))
    } catch (_: IllegalArgumentException) {
      Result.failure(DomainException(DomainError.UserSwitchFailed))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.UserSwitchFailed))
    }
  }

  override suspend fun removeExtraUser(userSerial: Long): Result<Unit> {
    val devicePolicy = dpm ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DPM")))
    val um = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_UM")))
    if (!isDeviceOwner()) {
      return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
    }
    val admin = ProfilePostProvisioner.adminComponent(context)
    val targetUser =
      findSecondaryUserBySerial(devicePolicy, um, admin, userSerial)
        ?: return Result.failure(DomainException(DomainError.Unexpected("USER_NOT_FOUND")))

    return try {
      val removed = devicePolicy.removeUser(admin, targetUser)
      if (removed) {
        prefs.edit().remove(extraUserNameKey(userSerial)).apply()
        Result.success(Unit)
      } else {
        Result.failure(DomainException(DomainError.Unexpected("REMOVE_USER_FALSE")))
      }
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("REMOVE_USER")))
    }
  }

  override suspend fun requestManagedQuietMode(paused: Boolean): Result<Boolean> {
    val um = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_UM")))
    val workUser =
      findManagedUserHandle() ?: return Result.failure(DomainException(DomainError.BridgeUnreachable))
    return try {
      um.requestQuietModeEnabled(paused, workUser)
      Result.success(um.isQuietModeEnabled(workUser))
    } catch (_: SecurityException) {
      val actual =
        try {
          um.isQuietModeEnabled(workUser)
        } catch (_: RuntimeException) {
          !paused
        }
      if (actual == paused) Result.success(actual)
      else Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("QUIET_MODE")))
    }
  }

  override fun isManagedProfilePaused(): Boolean {
    val workUser = findManagedUserHandle() ?: return false
    return try {
      userManager?.isQuietModeEnabled(workUser) ?: false
    } catch (_: RuntimeException) {
      false
    }
  }

  override fun isManagedProfilePresent(): Boolean = findManagedUserHandle() != null

  override fun isDeviceOwner(): Boolean {
    return try {
      dpm?.isDeviceOwnerApp(context.packageName) ?: false
    } catch (_: RuntimeException) {
      false
    }
  }

  override fun getManagedProfileName(): String {
    return prefs.getString(KEY_MANAGED_NAME, null)
      ?: context.getString(R.string.default_profile_name)
  }

  override fun saveManagedProfileName(name: String) {
    prefs.edit().putString(KEY_MANAGED_NAME, name).apply()
  }

  override fun renameExtraUserLabel(userSerial: Long, name: String) {
    prefs.edit().putString(extraUserNameKey(userSerial), name).apply()
  }

  private fun findSecondaryUserBySerial(
    devicePolicy: DevicePolicyManager,
    um: UserManager,
    admin: android.content.ComponentName,
    serial: Long,
  ): UserHandle? {
    return try {
      devicePolicy.getSecondaryUsers(admin).firstOrNull { user ->
        um.getSerialNumberForUser(user) == serial
      }
    } catch (_: RuntimeException) {
      null
    }
  }

  private fun extraUserNameKey(serial: Long): String = "extra_name_$serial"

  private companion object {
    const val KEY_MANAGED_NAME = "managed_profile_name"
  }
}
