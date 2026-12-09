package com.vex.multispace.data

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import android.util.Base64
import com.vex.multispace.admin.ProfilePostProvisioner
import com.vex.multispace.domain.gateway.SetupGateway
import com.vex.multispace.domain.gateway.SpaceGateway
import com.vex.multispace.domain.model.DeviceSetup
import java.security.MessageDigest

/**
 * Every value here is read from the device on the spot. When Android refuses to answer, the field
 * stays empty and the screen says so; nothing is filled in with a guess.
 */
class AndroidSetupInspector(
  private val context: Context,
  private val spaceGateway: SpaceGateway,
) : SetupGateway {
  private val dpm: DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)
  private val userManager: UserManager? = context.getSystemService(UserManager::class.java)
  private val packageManager: PackageManager = context.packageManager

  override fun readSetup(): DeviceSetup {
    val packageName = context.packageName
    val admin = ProfilePostProvisioner.adminComponent(context)

    return DeviceSetup(
      sdkInt = Build.VERSION.SDK_INT,
      androidRelease =
        Build.VERSION.RELEASE
          .orEmpty()
          .ifBlank { "unknown" },
      manufacturer = Build.MANUFACTURER.orEmpty(),
      model = Build.MODEL.orEmpty(),
      appPackage = packageName,
      adminComponent = "${admin.packageName}/${admin.className}",
      isDeviceOwner = isDeviceOwner(packageName),
      isProfileOwner = isProfileOwner(packageName),
      supportsManagedUsers = hasFeature(PackageManager.FEATURE_MANAGED_USERS),
      hasManagedProfile = spaceGateway.isManagedProfilePresent(),
      managedProfilePaused = spaceGateway.isManagedProfilePaused(),
      supportsMultipleUsers = supportsMultipleUsers(),
      userCount = userCount(),
      disallowAddUser = hasUserRestriction(UserManager.DISALLOW_ADD_USER),
      disallowAddManagedProfile =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          hasUserRestriction(UserManager.DISALLOW_ADD_MANAGED_PROFILE)
        } else {
          false
        },
      provisioningAllowedManagedProfile =
        isProvisioningAllowed(
          DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE,
        ),
      provisioningAllowedDeviceOwner =
        isProvisioningAllowed(
          @Suppress("DEPRECATION")
          DevicePolicyManager.ACTION_PROVISION_MANAGED_DEVICE,
        ),
      playStorePresent = isInstalled(PLAY_STORE),
      playServicesPresent = isInstalled(PLAY_SERVICES),
      signatureChecksum = signatureChecksum(),
    )
  }

  private fun isDeviceOwner(packageName: String): Boolean =
    try {
      dpm?.isDeviceOwnerApp(packageName) ?: false
    } catch (_: RuntimeException) {
      false
    }

  private fun isProfileOwner(packageName: String): Boolean =
    try {
      dpm?.isProfileOwnerApp(packageName) ?: false
    } catch (_: RuntimeException) {
      false
    }

  private fun hasFeature(feature: String): Boolean =
    try {
      packageManager.hasSystemFeature(feature)
    } catch (_: RuntimeException) {
      false
    }

  private fun supportsMultipleUsers(): Boolean =
    try {
      UserManager.supportsMultipleUsers()
    } catch (_: RuntimeException) {
      false
    }

  /**
   * The owner plus the spaces this app manages. UserManager.getUserCount needs MANAGE_USERS, which
   * a device owner app does not hold, so the public device-policy list is used instead; when this
   * app is not the device owner the count is simply not reported.
   */
  private fun userCount(): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    if (!isDeviceOwner(context.packageName)) return null
    return try {
      val secondary =
        dpm?.getSecondaryUsers(ProfilePostProvisioner.adminComponent(context))
          ?: return null
      secondary.size + 1
    } catch (_: RuntimeException) {
      null
    }
  }

  @Suppress("DEPRECATION")
  private fun hasUserRestriction(restriction: String): Boolean =
    try {
      userManager?.hasUserRestriction(restriction) ?: false
    } catch (_: RuntimeException) {
      false
    }

  private fun isProvisioningAllowed(action: String): Boolean =
    try {
      dpm?.isProvisioningAllowed(action) ?: false
    } catch (_: RuntimeException) {
      false
    }

  private fun isInstalled(packageName: String): Boolean =
    try {
      packageManager.getApplicationInfo(packageName, 0)
      true
    } catch (_: PackageManager.NameNotFoundException) {
      false
    } catch (_: RuntimeException) {
      false
    }

  /**
   * Base64 (URL-safe, unpadded) SHA-256 of the signing certificate. This is the value Android
   * checks before it hands over device owner during the QR route, so it has to be this build's.
   */
  private fun signatureChecksum(): String? =
    try {
      val signature =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          val info =
            packageManager.getPackageInfo(
              context.packageName,
              PackageManager.GET_SIGNING_CERTIFICATES,
            )
          info.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
          @Suppress("DEPRECATION")
          val info = packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
          @Suppress("DEPRECATION")
          info.signatures?.firstOrNull()
        }
      signature?.let {
        val digest = MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
        Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
      }
    } catch (_: RuntimeException) {
      null
    } catch (_: java.security.NoSuchAlgorithmException) {
      null
    }

  private companion object {
    const val PLAY_STORE = "com.android.vending"
    const val PLAY_SERVICES = "com.google.android.gms"
  }
}
