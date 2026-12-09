package com.example.multispace.data.bridge

import android.app.Activity
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import com.example.BuildConfig
import com.example.multispace.data.admin.ProfilePostProvisioner
import com.example.multispace.data.bridge.BridgeContract.Command
import java.io.File

class BridgeActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val replyTo = readMessengerExtra()
    val nonce = intent.getStringExtra(BridgeContract.EXTRA_NONCE)
    if (replyTo == null || nonce.isNullOrBlank()) {
      finish()
      return
    }

    val dpm = getSystemService(DevicePolicyManager::class.java)
    if (dpm == null || !dpm.isProfileOwnerApp(packageName)) {
      sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_NOT_PROFILE_OWNER)
      finish()
      return
    }

    val command = BridgeContract.parseCommand(intent.getStringExtra(BridgeContract.EXTRA_COMMAND))
    if (command == null) {
      sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
      finish()
      return
    }

    executeCommand(dpm, command, replyTo, nonce)
    finish()
  }

  private fun executeCommand(
    dpm: DevicePolicyManager,
    command: Command,
    replyTo: Messenger,
    nonce: String,
  ) {
    val admin = ProfilePostProvisioner.adminComponent(this)
    when (command) {
      Command.PING -> {
        sendReply(replyTo, nonce, ok = true, boolValue = true)
      }

      Command.SETUP_PROFILE -> {
        val name = BridgeContract.sanitizeProfileName(intent.getStringExtra(BridgeContract.EXTRA_PROFILE_NAME))
          ?: "MultiSpace Work"
        val success = ProfilePostProvisioner.runIdempotentSetup(this, name)
        sendReply(replyTo, nonce, ok = success, errorCode = if (success) null else BridgeContract.ERR_SECURITY)
      }

      Command.ENABLE_SYSTEM_APP -> {
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          dpm.enableSystemApp(admin, pkg!!)
          sendReply(replyTo, nonce, ok = true)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: IllegalArgumentException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.OPEN_PLAY_STORE -> {
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          dpm.enableSystemApp(admin, BridgeContract.PLAY_STORE_PACKAGE)
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        } catch (_: RuntimeException) {
        }

        val marketIntent =
          Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
            setPackage(BridgeContract.PLAY_STORE_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        val resolved =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(marketIntent, PackageManager.ResolveInfoFlags.of(0L))
          } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(marketIntent, 0)
          }
        if (resolved == null) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_PLAY_STORE_UNAVAILABLE)
          return
        }
        try {
          startActivity(marketIntent)
          sendReply(replyTo, nonce, ok = true)
        } catch (_: ActivityNotFoundException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_PLAY_STORE_UNAVAILABLE)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.INSTALL_EXISTING_IF_AFFILIATED -> {
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        if (!dpm.isAffiliatedUser) {
          sendReply(replyTo, nonce, ok = true, boolValue = false)
          return
        }
        try {
          val installed = dpm.installExistingPackage(admin, pkg!!)
          sendReply(replyTo, nonce, ok = true, boolValue = installed)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, ok = true, boolValue = false)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, ok = true, boolValue = false)
        }
      }

      Command.INSTALL_APK_FALLBACK -> {
        if (!BuildConfig.ENABLE_APK_CLONE_FALLBACK) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INSTALL_FAILED)
          return
        }
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        val started = startUnmodifiedApkInstall(pkg!!)
        sendReply(
          replyTo,
          nonce,
          ok = started,
          errorCode = if (started) null else BridgeContract.ERR_INSTALL_FAILED,
        )
      }

      Command.SET_PACKAGES_SUSPENDED -> {
        val packages = intent.getStringArrayExtra(BridgeContract.EXTRA_PACKAGES)
        if (packages == null || packages.isEmpty() || packages.size > 200 || packages.any { !BridgeContract.isValidPackageName(it) }) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        val suspended = intent.getBooleanExtra(BridgeContract.EXTRA_SUSPENDED, false)
        try {
          val failed = dpm.setPackagesSuspended(admin, packages, suspended)
          sendReply(
            replyTo = replyTo,
            nonce = nonce,
            ok = true,
            extraBundle =
              Bundle().apply {
                putInt(BridgeContract.REPLY_ATTEMPTED_COUNT, packages.size)
                putStringArray(BridgeContract.REPLY_FAILED_PACKAGES, failed)
              },
          )
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.RENAME_PROFILE -> {
        val newName = BridgeContract.sanitizeProfileName(intent.getStringExtra(BridgeContract.EXTRA_PROFILE_NAME))
        if (newName == null) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          dpm.setProfileName(admin, newName)
          sendReply(replyTo, nonce, ok = true)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.WIPE_PROFILE -> {
        try {
          sendReply(replyTo, nonce, ok = true)
          dpm.wipeData(0)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.REQUEST_UNINSTALL -> {
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          val appInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              packageManager.getApplicationInfo(pkg!!, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
              @Suppress("DEPRECATION")
              packageManager.getApplicationInfo(pkg!!, 0)
            }
          if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) {
            sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_SECURITY)
            return
          }
          val uninstallIntent =
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).apply {
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
          startActivity(uninstallIntent)
          sendReply(replyTo, nonce, ok = true)
        } catch (_: PackageManager.NameNotFoundException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
        } catch (_: ActivityNotFoundException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }
    }
  }

  private fun startUnmodifiedApkInstall(pkg: String): Boolean {
    return try {
      val appInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          packageManager.getApplicationInfo(pkg, 0)
        }
      val apkPaths = buildList {
        add(appInfo.sourceDir)
        appInfo.splitSourceDirs?.let { addAll(it) }
      }
      val installer = packageManager.packageInstaller
      val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
      params.setAppPackageName(pkg)
      val sessionId = installer.createSession(params)
      installer.openSession(sessionId).use { session ->
        apkPaths.forEachIndexed { index, path ->
          val file = File(path)
          session.openWrite("split_$index.apk", 0, file.length()).use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
            session.fsync(out)
          }
        }
        val callbackIntent = Intent(this, ApkInstallResultReceiver::class.java)
        val pendingFlags =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
          } else {
            PendingIntent.FLAG_UPDATE_CURRENT
          }
        val statusReceiver = PendingIntent.getBroadcast(this, sessionId, callbackIntent, pendingFlags)
        session.commit(statusReceiver.intentSender)
      }
      true
    } catch (_: SecurityException) {
      false
    } catch (_: RuntimeException) {
      false
    } catch (_: java.io.IOException) {
      false
    }
  }

  private fun readMessengerExtra(): Messenger? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(BridgeContract.EXTRA_REPLY_TO, Messenger::class.java)
    } else {
      @Suppress("DEPRECATION")
      intent.getParcelableExtra(BridgeContract.EXTRA_REPLY_TO)
    }
  }

  private fun sendReply(
    replyTo: Messenger,
    nonce: String,
    ok: Boolean,
    boolValue: Boolean = false,
    errorCode: String? = null,
    extraBundle: Bundle? = null,
  ) {
    val bundle =
      Bundle().apply {
        putString(BridgeContract.REPLY_NONCE, nonce)
        putBoolean(BridgeContract.REPLY_OK, ok)
        putBoolean(BridgeContract.REPLY_BOOL_VALUE, boolValue)
        if (errorCode != null) {
          putString(BridgeContract.REPLY_ERROR_CODE, errorCode)
        }
        if (extraBundle != null) {
          putAll(extraBundle)
        }
      }
    val msg = Message.obtain().apply { data = bundle }
    try {
      replyTo.send(msg)
    } catch (_: RemoteException) {
    }
  }
}
