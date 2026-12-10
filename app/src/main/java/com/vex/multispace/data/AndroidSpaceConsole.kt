package com.vex.multispace.data

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.core.content.edit
import com.vex.multispace.R
import com.vex.multispace.SpaceHomeActivity
import com.vex.multispace.admin.ProfilePostProvisioner
import com.vex.multispace.bridge.BridgeContract
import com.vex.multispace.domain.gateway.SpaceConsoleGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.PhoneApp

/**
 * The space side of the app: everything here runs inside a space, as the profile owner of that
 * space, and acts only on that space's own user.
 *
 * This is the half the personal side can never do for a space. A device policy call acts on the
 * caller's user, so switching on a store, naming the space or choosing its home screen can only
 * happen from in here.
 */
class AndroidSpaceConsole(
  private val context: Context,
) : SpaceConsoleGateway {
  private val policy: DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)
  private val prefs = context.getSharedPreferences(ProfilePostProvisioner.PREFS, Context.MODE_PRIVATE)

  override fun spaceName(): String =
    prefs
      .getString(ProfilePostProvisioner.KEY_SPACE_NAME, null)
      ?.takeIf { it.isNotBlank() }
      ?: context.getString(R.string.space_console_title)

  override fun isStoreInstalled(): Boolean = isInstalled(BridgeContract.PLAY_STORE)

  override suspend fun enableStore(): Result<Boolean> {
    val manager =
      policy ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    val admin = ProfilePostProvisioner.adminComponent(context)
    var storeReady = false
    var refused = false
    for (packageName in GOOGLE_PACKAGES) {
      try {
        manager.enableSystemApp(admin, packageName)
        if (packageName == BridgeContract.PLAY_STORE) storeReady = true
      } catch (_: IllegalArgumentException) {
        // This phone does not carry that package. Nothing to switch on.
      } catch (_: SecurityException) {
        refused = true
      } catch (_: RuntimeException) {
        // One missing package must not stop the others from being switched on.
      }
    }
    return if (refused && !storeReady) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } else {
      Result.success(storeReady)
    }
  }

  override fun isSpaceHome(): Boolean =
    prefs.getBoolean(KEY_SPACE_HOME, false) &&
      ProfilePostProvisioner.isComponentEnabled(context, SpaceHomeActivity::class.java)

  override suspend fun useSpaceHome(): Result<Unit> {
    val manager =
      policy ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    val admin = ProfilePostProvisioner.adminComponent(context)
    return try {
      // The home screen ships disabled so the personal copy is never a launcher candidate; this
      // space is the one place it is switched on.
      ProfilePostProvisioner.setComponentEnabled(context, SpaceHomeActivity::class.java, enabled = true)
      val filter =
        IntentFilter(Intent.ACTION_MAIN).apply {
          addCategory(Intent.CATEGORY_HOME)
          addCategory(Intent.CATEGORY_DEFAULT)
        }
      manager.clearPackagePersistentPreferredActivities(admin, context.packageName)
      manager.addPersistentPreferredActivity(
        admin,
        filter,
        ComponentName(context, SpaceHomeActivity::class.java),
      )
      prefs.edit { putBoolean(KEY_SPACE_HOME, true) }
      Result.success(Unit)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("SET_SPACE_HOME")))
    }
  }

  override suspend fun appCount(): Int? =
    try {
      val launcher = context.getSystemService(LauncherApps::class.java) ?: return null
      launcher
        .getActivityList(null, Process.myUserHandle())
        .map { it.applicationInfo.packageName }
        .distinct()
        .count { it != context.packageName }
    } catch (_: RuntimeException) {
      null
    }

  override suspend fun phoneAppsToBring(): List<PhoneApp> =
    try {
      prefs
        .getStringSet(ProfilePostProvisioner.KEY_PHONE_APPS, emptySet())
        .orEmpty()
        .mapNotNull { entry ->
          val cut = entry.indexOf(ProfilePostProvisioner.PHONE_APP_SEPARATOR)
          val packageName = if (cut < 0) entry else entry.substring(0, cut)
          val label = if (cut < 0) packageName else entry.substring(cut + 1)
          if (packageName.isBlank() || packageName == context.packageName || isInstalled(packageName)) {
            null
          } else {
            PhoneApp(packageName = packageName, label = label.ifBlank { packageName })
          }
        }.sortedBy { it.label.lowercase() }
    } catch (_: RuntimeException) {
      emptyList()
    }

  override suspend fun bringIn(packageName: String): Result<Unit> {
    val manager =
      policy ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    val admin = ProfilePostProvisioner.adminComponent(context)

    // A system app is switched on for this user; an ordinary app is installed from the copy that
    // is already on the device. Both act on this space's user only, which is why they run here and
    // not on the personal side.
    val enabledAsSystemApp =
      try {
        manager.enableSystemApp(admin, packageName)
        true
      } catch (_: IllegalArgumentException) {
        false
      } catch (_: SecurityException) {
        return Result.failure(DomainException(DomainError.SecurityDenied))
      } catch (_: RuntimeException) {
        false
      }
    if (enabledAsSystemApp) return Result.success(Unit)

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
      return Result.failure(DomainException(DomainError.UnsupportedOnThisAndroid))
    }
    return try {
      if (manager.installExistingPackage(admin, packageName)) {
        Result.success(Unit)
      } else {
        Result.failure(DomainException(DomainError.CloneUnsupported))
      }
    } catch (_: SecurityException) {
      // The one refusal with a reason the user can act on: a profile owner may copy an app into
      // an affiliated user only.
      Result.failure(
        if (ProfilePostProvisioner.isAffiliatedUser(context)) {
          DomainException(DomainError.SecurityDenied)
        } else {
          DomainException(DomainError.CloneNotAffiliated)
        },
      )
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("BRING_IN_APP")))
    }
  }

  private fun isInstalled(packageName: String): Boolean =
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getApplicationInfo(
          packageName,
          PackageManager.ApplicationInfoFlags.of(0L),
        )
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getApplicationInfo(packageName, 0)
      }
      true
    } catch (_: PackageManager.NameNotFoundException) {
      false
    } catch (_: RuntimeException) {
      false
    }

  private companion object {
    const val KEY_SPACE_HOME = "space_home"

    /** The store, and the services it cannot run without. */
    val GOOGLE_PACKAGES =
      listOf(
        BridgeContract.PLAY_STORE,
        BridgeContract.PLAY_SERVICES,
        BridgeContract.GOOGLE_SERVICES_FRAMEWORK,
      )
  }
}
