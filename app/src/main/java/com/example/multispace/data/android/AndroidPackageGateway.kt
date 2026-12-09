package com.example.multispace.data.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import com.example.multispace.domain.gateway.PackageGateway
import com.example.multispace.domain.model.AppEntry
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.DomainException
import com.example.multispace.domain.model.SpaceApp
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class AndroidPackageGateway(
  private val context: Context,
  private val spaceGateway: AndroidSpaceGateway,
) : PackageGateway {

  private val launcherApps: LauncherApps? = context.getSystemService(LauncherApps::class.java)
  private val mainHandler = Handler(Looper.getMainLooper())

  override suspend fun getPrimaryLaunchableApps(excludePackage: String): Result<List<AppEntry>> {
    val la = launcherApps ?: return Result.failure(DomainException(DomainError.Unexpected("NO_LA")))
    return try {
      val primaryUser = Process.myUserHandle()
      val workUser = spaceGateway.findManagedUserHandle()

      val workPackages: Set<String> =
        if (workUser != null && !spaceGateway.isManagedProfilePaused()) {
          la.getActivityList(null, workUser).mapTo(HashSet()) { it.applicationInfo.packageName }
        } else {
          emptySet()
        }

      val seen = HashSet<String>()
      val items =
        la.getActivityList(null, primaryUser).mapNotNull { info ->
          val pkg = info.applicationInfo.packageName
          if (pkg == excludePackage || !seen.add(pkg)) return@mapNotNull null
          val isSystem = (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
          AppEntry(
            packageName = pkg,
            label = info.label?.toString()?.ifBlank { pkg } ?: pkg,
            isSystemApp = isSystem,
            isCloned = pkg in workPackages,
          )
        }.sortedBy { it.label.lowercase() }

      Result.success(items)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("LA_PRIMARY")))
    }
  }

  override suspend fun getManagedProfileApps(): Result<List<SpaceApp>> {
    val la = launcherApps ?: return Result.failure(DomainException(DomainError.Unexpected("NO_LA")))
    val workUser =
      spaceGateway.findManagedUserHandle()
        ?: return Result.failure(DomainException(DomainError.BridgeUnreachable))
    if (spaceGateway.isManagedProfilePaused()) {
      return Result.failure(DomainException(DomainError.ProfilePaused))
    }

    return try {
      val seen = HashSet<String>()
      val items =
        la.getActivityList(null, workUser).mapNotNull { info ->
          val pkg = info.applicationInfo.packageName
          if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null
          val flags = info.applicationInfo.flags
          SpaceApp(
            packageName = pkg,
            label = info.label?.toString()?.ifBlank { pkg } ?: pkg,
            isSystemApp = (flags and ApplicationInfo.FLAG_SYSTEM) != 0,
          )
        }.sortedBy { it.label.lowercase() }
      Result.success(items)
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.Unexpected("LA_WORK")))
    }
  }

  override suspend fun isPackageInManagedProfile(packageName: String): Boolean {
    val la = launcherApps ?: return false
    val workUser = spaceGateway.findManagedUserHandle() ?: return false
    return try {
      la.getActivityList(packageName, workUser).isNotEmpty() &&
        la.isPackageEnabled(packageName, workUser)
    } catch (_: RuntimeException) {
      false
    }
  }

  override suspend fun isSystemApp(packageName: String): Boolean {
    return try {
      val appInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          context.packageManager.getApplicationInfo(
            packageName,
            PackageManager.ApplicationInfoFlags.of(0L),
          )
        } else {
          @Suppress("DEPRECATION")
          context.packageManager.getApplicationInfo(packageName, 0)
        }
      (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    } catch (_: PackageManager.NameNotFoundException) {
      false
    } catch (_: RuntimeException) {
      false
    }
  }

  override suspend fun launchInManagedProfile(packageName: String): Result<Unit> {
    val la = launcherApps ?: return Result.failure(DomainException(DomainError.ActivityLaunchFailed))
    val workUser =
      spaceGateway.findManagedUserHandle()
        ?: return Result.failure(DomainException(DomainError.BridgeUnreachable))
    return try {
      val activities = la.getActivityList(packageName, workUser)
      val component =
        activities.firstOrNull()?.componentName
          ?: return Result.failure(DomainException(DomainError.ActivityLaunchFailed))
      la.startMainActivity(component, workUser, null, null)
      Result.success(Unit)
    } catch (_: ActivityNotFoundException) {
      Result.failure(DomainException(DomainError.ActivityLaunchFailed))
    } catch (_: SecurityException) {
      Result.failure(DomainException(DomainError.ActivityLaunchFailed))
    } catch (_: IllegalStateException) {
      Result.failure(DomainException(DomainError.ActivityLaunchFailed))
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.ActivityLaunchFailed))
    }
  }

  override suspend fun awaitPackageAddedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean {
    if (isPackageInManagedProfile(packageName)) return true
    val la = launcherApps ?: return false
    val workUser = spaceGateway.findManagedUserHandle() ?: return false

    return withTimeoutOrNull(timeoutMs) {
      suspendCancellableCoroutine { cont ->
        val callback =
          object : LauncherApps.Callback() {
            private fun checkAndResume(pkg: String?, user: UserHandle?) {
              if (pkg == packageName && user == workUser && cont.isActive) {
                if (la.getActivityList(packageName, workUser).isNotEmpty()) {
                  la.unregisterCallback(this)
                  cont.resume(true)
                }
              }
            }

            override fun onPackageRemoved(packageName: String?, user: UserHandle?) = Unit

            override fun onPackageAdded(packageName: String?, user: UserHandle?) =
              checkAndResume(packageName, user)

            override fun onPackageChanged(packageName: String?, user: UserHandle?) =
              checkAndResume(packageName, user)

            override fun onPackagesAvailable(
              packageNames: Array<out String>?,
              user: UserHandle?,
              replacing: Boolean,
            ) {
              packageNames?.forEach { checkAndResume(it, user) }
            }

            override fun onPackagesUnavailable(
              packageNames: Array<out String>?,
              user: UserHandle?,
              replacing: Boolean,
            ) = Unit
          }
        la.registerCallback(callback, mainHandler)
        cont.invokeOnCancellation {
          try {
            la.unregisterCallback(callback)
          } catch (_: RuntimeException) {
          }
        }
        if (la.getActivityList(packageName, workUser).isNotEmpty() && cont.isActive) {
          la.unregisterCallback(callback)
          cont.resume(true)
        }
      }
    } ?: isPackageInManagedProfile(packageName)
  }

  override suspend fun awaitPackageRemovedInManagedProfile(
    packageName: String,
    timeoutMs: Long,
  ): Boolean {
    if (!isPackageInManagedProfile(packageName)) return true
    val la = launcherApps ?: return false
    val workUser = spaceGateway.findManagedUserHandle() ?: return true

    return withTimeoutOrNull(timeoutMs) {
      suspendCancellableCoroutine { cont ->
        val callback =
          object : LauncherApps.Callback() {
            override fun onPackageRemoved(removedPkg: String?, user: UserHandle?) {
              if (removedPkg == packageName && user == workUser && cont.isActive) {
                la.unregisterCallback(this)
                cont.resume(true)
              }
            }

            override fun onPackageAdded(packageName: String?, user: UserHandle?) = Unit

            override fun onPackageChanged(packageName: String?, user: UserHandle?) = Unit

            override fun onPackagesAvailable(
              packageNames: Array<out String>?,
              user: UserHandle?,
              replacing: Boolean,
            ) = Unit

            override fun onPackagesUnavailable(
              packageNames: Array<out String>?,
              user: UserHandle?,
              replacing: Boolean,
            ) = Unit
          }
        la.registerCallback(callback, mainHandler)
        cont.invokeOnCancellation {
          try {
            la.unregisterCallback(callback)
          } catch (_: RuntimeException) {
          }
        }
        if (la.getActivityList(packageName, workUser).isEmpty() && cont.isActive) {
          la.unregisterCallback(callback)
          cont.resume(true)
        }
      }
    } ?: !isPackageInManagedProfile(packageName)
  }

  override fun observeManagedProfileChanges(): Flow<Unit> = callbackFlow {
    val la = launcherApps
    if (la == null) {
      close()
      return@callbackFlow
    }
    val callback =
      object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) {
          trySend(Unit)
        }

        override fun onPackageAdded(packageName: String?, user: UserHandle?) {
          trySend(Unit)
        }

        override fun onPackageChanged(packageName: String?, user: UserHandle?) {
          trySend(Unit)
        }

        override fun onPackagesAvailable(
          packageNames: Array<out String>?,
          user: UserHandle?,
          replacing: Boolean,
        ) {
          trySend(Unit)
        }

        override fun onPackagesUnavailable(
          packageNames: Array<out String>?,
          user: UserHandle?,
          replacing: Boolean,
        ) {
          trySend(Unit)
        }
      }
    try {
      la.registerCallback(callback, mainHandler)
    } catch (_: RuntimeException) {
    }
    awaitClose {
      try {
        la.unregisterCallback(callback)
      } catch (_: RuntimeException) {
      }
    }
  }

  fun loadAppIcon(packageName: String, inManagedProfile: Boolean, densityDpi: Int): Drawable? {
    val la = launcherApps ?: return null
    val user = if (inManagedProfile) spaceGateway.findManagedUserHandle() else Process.myUserHandle()
    if (user == null) return null
    return try {
      val info: LauncherActivityInfo = la.getActivityList(packageName, user).firstOrNull() ?: return null
      if (inManagedProfile) info.getBadgedIcon(densityDpi) else info.getIcon(densityDpi)
    } catch (_: RuntimeException) {
      null
    }
  }
}
