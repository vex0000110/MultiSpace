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
import com.vex.multispace.domain.FileShuttle
import com.vex.multispace.domain.gateway.SpaceConsoleGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.PhoneApp
import com.vex.multispace.domain.model.SpaceAppEntry
import java.io.File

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

  override suspend fun apps(): List<SpaceAppEntry> {
    val admin = ProfilePostProvisioner.adminComponent(context)
    val visible =
      try {
        context
          .getSystemService(LauncherApps::class.java)
          ?.getActivityList(null, Process.myUserHandle())
          .orEmpty()
          .map { activity ->
            val info = activity.applicationInfo
            SpaceAppEntry(
              packageName = info.packageName,
              label = activity.label?.toString()?.takeIf { it.isNotBlank() } ?: info.packageName,
              frozen = false,
            )
          }.distinctBy { it.packageName }
      } catch (_: RuntimeException) {
        emptyList()
      }

    // A frozen app is hidden from this user, so the launcher no longer lists it and the only way
    // to offer it again is the set this space wrote down, checked one package at a time against
    // the phone. A package the phone no longer hides is dropped instead of shown as frozen.
    val frozen =
      frozenCandidates().mapNotNull { packageName ->
        if (isHidden(admin, packageName)) {
          SpaceAppEntry(
            packageName = packageName,
            label = labelOfPackage(packageName),
            frozen = true,
          )
        } else {
          rememberFrozen(packageName, frozen = false)
          null
        }
      }

    return (frozen + visible.filter { it.packageName != context.packageName })
      .sortedBy { it.label.lowercase() }
  }

  override suspend fun setFrozen(
    packageName: String,
    frozen: Boolean,
  ): Result<Unit> {
    val manager =
      policy ?: return Result.failure(DomainException(DomainError.Unexpected("NO_DEVICE_POLICY")))
    // This app is the only way back in here: hiding it would leave the space with no console.
    if (packageName == context.packageName || !BridgeContract.isValidPackageName(packageName)) {
      return Result.failure(DomainException(DomainError.Unexpected("REFUSED_PACKAGE")))
    }
    val admin = ProfilePostProvisioner.adminComponent(context)
    return try {
      manager.setApplicationHidden(admin, packageName, frozen)
      // What was asked for is not the answer: report what the phone now reports.
      if (isHidden(admin, packageName) == frozen) {
        rememberFrozen(packageName, frozen)
        Result.success(Unit)
      } else {
        Result.failure(DomainException(DomainError.Unexpected("HIDE_NOT_APPLIED")))
      }
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: IllegalArgumentException) {
      Result.failure(DomainException(DomainError.Unexpected("UNKNOWN_PACKAGE")))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("FREEZE_APP")))
    }
  }

  override suspend fun receivedFiles(): List<String> {
    val folder = File(context.filesDir, FileShuttle.FOLDER)
    return try {
      folder
        .listFiles()
        .orEmpty()
        .filter { it.isFile }
        .sortedByDescending { it.lastModified() }
        .map { it.name }
    } catch (_: RuntimeException) {
      emptyList()
    }
  }

  private fun isHidden(
    admin: ComponentName,
    packageName: String,
  ): Boolean =
    try {
      policy?.isApplicationHidden(admin, packageName) ?: false
    } catch (_: RuntimeException) {
      false
    }

  private fun frozenCandidates(): Set<String> = prefs.getStringSet(KEY_FROZEN_APPS, emptySet()).orEmpty()

  private fun rememberFrozen(
    packageName: String,
    frozen: Boolean,
  ) {
    val next = frozenCandidates().toMutableSet()
    if (frozen) next.add(packageName) else next.remove(packageName)
    prefs.edit { putStringSet(KEY_FROZEN_APPS, next) }
  }

  /** A hidden app still has a label this space can read, because this app is the one hiding it. */
  private fun labelOfPackage(packageName: String): String =
    try {
      val info =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          context.packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          context.packageManager.getApplicationInfo(packageName, 0)
        }
      info.loadLabel(context.packageManager).toString().ifBlank { packageName }
    } catch (_: PackageManager.NameNotFoundException) {
      packageName
    } catch (_: RuntimeException) {
      packageName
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

    /** Packages this space has frozen, used only as candidates: the phone decides if they are. */
    const val KEY_FROZEN_APPS = "frozen_apps"

    /** The store, and the services it cannot run without. */
    val GOOGLE_PACKAGES =
      listOf(
        BridgeContract.PLAY_STORE,
        BridgeContract.PLAY_SERVICES,
        BridgeContract.GOOGLE_SERVICES_FRAMEWORK,
      )
  }
}
