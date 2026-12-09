package com.vex.multispace.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceApp
import kotlinx.coroutines.delay

class AndroidPackageGateway(
  private val context: Context,
  private val spaceGateway: AndroidSpaceGateway,
) : PackageGateway {
  private val launcherApps: LauncherApps? = context.getSystemService(LauncherApps::class.java)

  override suspend fun listManagedApps(): Result<List<SpaceApp>> {
    val workUser =
      spaceGateway.findManagedProfileUser()
        ?: return Result.failure(DomainException(DomainError.Unexpected("NO_PROFILE")))
    return listAppsFor(workUser, context.packageName)
  }

  override suspend fun listPrimaryApps(excludePackage: String): Result<List<SpaceApp>> =
    listAppsFor(Process.myUserHandle(), excludePackage)

  private fun listAppsFor(
    user: UserHandle,
    excludePackage: String,
  ): Result<List<SpaceApp>> {
    val launcher =
      launcherApps
        ?: return Result.failure(DomainException(DomainError.Unexpected("NO_LAUNCHER_APPS")))
    return try {
      val seen = HashSet<String>()
      val apps =
        launcher
          .getActivityList(null, user)
          .mapNotNull { info ->
            val packageName = info.applicationInfo.packageName
            if (packageName == excludePackage || !seen.add(packageName)) return@mapNotNull null
            SpaceApp(
              packageName = packageName,
              label = info.label?.toString()?.ifBlank { packageName } ?: packageName,
              isSystemApp = (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            )
          }.sortedBy { it.label.lowercase() }
      Result.success(apps)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("LIST_APPS")))
    }
  }

  override suspend fun isInManagedProfile(packageName: String): Boolean {
    val launcher = launcherApps ?: return false
    val workUser = spaceGateway.findManagedProfileUser() ?: return false
    return try {
      launcher.getActivityList(packageName, workUser).isNotEmpty() &&
        launcher.isPackageEnabled(packageName, workUser)
    } catch (_: RuntimeException) {
      false
    }
  }

  override suspend fun isSystemApp(packageName: String): Boolean =
    try {
      val info =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          context.packageManager.getApplicationInfo(
            packageName,
            PackageManager.ApplicationInfoFlags.of(0L),
          )
        } else {
          @Suppress("DEPRECATION")
          context.packageManager.getApplicationInfo(packageName, 0)
        }
      (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    } catch (_: PackageManager.NameNotFoundException) {
      false
    } catch (_: RuntimeException) {
      false
    }

  override suspend fun launchInManagedProfile(packageName: String): Result<Unit> {
    val launcher =
      launcherApps
        ?: return Result.failure(DomainException(DomainError.Unexpected("NO_LAUNCHER_APPS")))
    val workUser =
      spaceGateway.findManagedProfileUser()
        ?: return Result.failure(DomainException(DomainError.LaunchFailed(packageName)))
    return try {
      val component =
        launcher.getActivityList(packageName, workUser).firstOrNull()?.componentName
          ?: return Result.failure(DomainException(DomainError.LaunchFailed(packageName)))
      launcher.startMainActivity(component, workUser, null, null)
      Result.success(Unit)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.LaunchFailed(packageName)))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.LaunchFailed(packageName)))
    }
  }

  override suspend fun awaitAddedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean =
    poll(timeoutMs) {
      isInManagedProfile(packageName)
    }

  override suspend fun awaitRemovedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean =
    poll(timeoutMs) {
      !isInManagedProfile(packageName)
    }

  private suspend fun poll(
    timeoutMs: Long,
    condition: suspend () -> Boolean,
  ): Boolean {
    val deadline = SystemClock.elapsedRealtime() + timeoutMs
    while (SystemClock.elapsedRealtime() < deadline) {
      if (condition()) return true
      delay(POLL_INTERVAL_MS)
    }
    return condition()
  }

  private companion object {
    const val POLL_INTERVAL_MS = 400L
  }
}
