package com.vex.multispace.data

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.vex.multispace.bridge.ActivityHost
import com.vex.multispace.domain.gateway.PermissionGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.PermissionKind
import com.vex.multispace.domain.model.PermissionProbe
import com.vex.multispace.domain.model.PermissionSpec

/**
 * Reads permission state from the system and opens the one Settings screen that can change each
 * special permission. It never asks for anything by itself.
 */
class AndroidPermissionGateway(
  private val context: Context,
  private val activityHost: ActivityHost,
) : PermissionGateway {
  private val prefs = context.getSharedPreferences("multispace_permissions", Context.MODE_PRIVATE)

  override val appPackage: String = context.packageName

  override val sdkInt: Int get() = Build.VERSION.SDK_INT

  private val declared: Set<String> by lazy {
    try {
      val info =
        context.packageManager.getPackageInfo(
          context.packageName,
          PackageManager.GET_PERMISSIONS,
        )
      info.requestedPermissions?.toSet() ?: emptySet()
    } catch (_: RuntimeException) {
      emptySet()
    }
  }

  override fun declaredPermissions(): Set<String> = declared

  override fun probe(spec: PermissionSpec): PermissionProbe =
    when (spec.kind) {
      PermissionKind.RUNTIME -> {
        val granted =
          ContextCompat.checkSelfPermission(context, spec.permission) ==
            PackageManager.PERMISSION_GRANTED
        val asked = prefs.getBoolean(askedKey(spec.permission), false)
        val canAsk =
          if (!asked) {
            true
          } else {
            val activity = activityHost.currentActivity()
            activity == null ||
              ActivityCompat.shouldShowRequestPermissionRationale(activity, spec.permission)
          }
        PermissionProbe(granted = granted, askedBefore = asked, canAskAgain = canAsk)
      }

      PermissionKind.SPECIAL ->
        PermissionProbe(
          granted = specialGranted(spec.id),
          askedBefore = true,
          canAskAgain = false,
        )

      PermissionKind.ADB_ONLY, PermissionKind.IMPOSSIBLE ->
        PermissionProbe(
          granted =
            ContextCompat.checkSelfPermission(context, spec.permission) ==
              PackageManager.PERMISSION_GRANTED,
          askedBefore = true,
          canAskAgain = false,
        )
    }

  override fun markAsked(permission: String) {
    prefs.edit { putBoolean(askedKey(permission), true) }
  }

  override fun openSpecialAccess(spec: PermissionSpec): Result<Unit> =
    try {
      activityHost.startActivity(settingsIntent(spec.id))
      Result.success(Unit)
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("NO_SETTINGS_SCREEN")))
    }

  private fun specialGranted(id: String): Boolean =
    try {
      when (id) {
        "overlay" -> Settings.canDrawOverlays(context)
        "write_settings" -> Settings.System.canWrite(context)
        "all_files" ->
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            Environment.isExternalStorageManager()
        "battery" ->
          context
            .getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(appPackage) ?: false
        "usage" -> {
          val ops = context.getSystemService(AppOpsManager::class.java)
          val mode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              ops?.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appPackage)
            } else {
              @Suppress("DEPRECATION")
              ops?.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appPackage)
            }
          mode == AppOpsManager.MODE_ALLOWED
        }
        else -> false
      }
    } catch (_: RuntimeException) {
      false
    }

  // The battery-optimisation screen is exactly what this console is asked to offer, and the
  // Play policy risk of that permission is stated to the user on the same screen.
  @android.annotation.SuppressLint("BatteryLife")
  private fun settingsIntent(id: String): Intent {
    val packageUri = Uri.fromParts("package", appPackage, null)
    return when (id) {
      "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri)
      "write_settings" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, packageUri)
      "all_files" ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)
        } else {
          Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
        }
      "battery" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
      "usage" -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
      else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
    }
  }

  private fun askedKey(permission: String): String = "asked:$permission"
}
