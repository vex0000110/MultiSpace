package com.example.multispace.data.android

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.example.R
import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.gateway.ProfileGateway
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.provisioning.ProvisioningEvent
import com.example.multispace.domain.repository.DomainException

class AndroidProfileGateway(private val context: Context) : ProfileGateway {

  private val prefs = context.getSharedPreferences("multispace_profile_prefs", Context.MODE_PRIVATE)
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

  override suspend fun inspectEnvironment(bridge: ProfileBridge): ProvisioningEvent.PreCheckResult {
    val featureSupported =
      try {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_MANAGED_USERS)
      } catch (_: RuntimeException) {
        false
      }

    val workUser = findManagedUserHandle()
    val hasManagedProfile = workUser != null
    val isProfilePaused =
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
      if (hasManagedProfile && !isProfilePaused) {
        when (val ping = bridge.ping()) {
          is BridgeResult.Success -> ping.value
          is BridgeResult.Unreachable,
          is BridgeResult.Error -> false
        }
      } else {
        false
      }

    val disallowAdd =
      try {
        @Suppress("DEPRECATION")
        userManager?.hasUserRestriction(UserManager.DISALLOW_ADD_MANAGED_PROFILE) ?: false
      } catch (_: SecurityException) {
        false
      } catch (_: RuntimeException) {
        false
      }

    val provisioningAllowed =
      try {
        dpm?.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE) ?: false
      } catch (_: SecurityException) {
        false
      } catch (_: RuntimeException) {
        false
      }

    return ProvisioningEvent.PreCheckResult(
      featureSupported = featureSupported,
      hasManagedProfile = hasManagedProfile,
      bridgeAnswered = bridgeAnswered,
      isProfilePaused = isProfilePaused,
      provisioningAllowed = provisioningAllowed,
      disallowAddManagedProfile = disallowAdd,
    )
  }

  override suspend fun requestQuietMode(paused: Boolean): Result<Boolean> {
    val um = userManager ?: return Result.failure(DomainException(DomainError.Unexpected("NO_UM")))
    val workUser =
      findManagedUserHandle() ?: return Result.failure(DomainException(DomainError.BridgeUnreachable))

    return try {
      um.requestQuietModeEnabled(paused, workUser)
      val actualPaused = um.isQuietModeEnabled(workUser)
      Result.success(actualPaused)
    } catch (_: SecurityException) {
      val actualPaused =
        try {
          um.isQuietModeEnabled(workUser)
        } catch (_: RuntimeException) {
          paused
        }
      if (actualPaused == paused) {
        Result.success(actualPaused)
      } else {
        Result.failure(DomainException(DomainError.SecurityDenied))
      }
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("QUIET_MODE")))
    }
  }

  override fun isWorkProfilePaused(): Boolean {
    val workUser = findManagedUserHandle() ?: return false
    return try {
      userManager?.isQuietModeEnabled(workUser) ?: false
    } catch (_: RuntimeException) {
      false
    }
  }

  override fun isWorkProfilePresent(): Boolean = findManagedUserHandle() != null

  override fun getDefaultProfileName(): String = context.getString(R.string.default_profile_name)

  override fun getSavedProfileName(): String {
    return prefs.getString(KEY_PROFILE_NAME, null) ?: getDefaultProfileName()
  }

  override fun saveProfileName(name: String) {
    prefs.edit().putString(KEY_PROFILE_NAME, name).apply()
  }

  private companion object {
    const val KEY_PROFILE_NAME = "profile_name"
  }
}
