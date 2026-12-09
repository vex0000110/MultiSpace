package com.example.multispace.data.bridge

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import com.example.multispace.data.admin.ProfilePostProvisioner
import com.example.multispace.data.bridge.BridgeContract.Command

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
      sendReply(
        replyTo = replyTo,
        nonce = nonce,
        agentVerified = false,
        ok = false,
        errorCode = BridgeContract.ERR_NOT_PROFILE_OWNER,
      )
      finish()
      return
    }

    val command = BridgeContract.parseCommand(intent.getStringExtra(BridgeContract.EXTRA_COMMAND))
    if (command == null) {
      sendReply(
        replyTo = replyTo,
        nonce = nonce,
        agentVerified = true,
        ok = false,
        errorCode = BridgeContract.ERR_INVALID_ARGS,
      )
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
        sendReply(replyTo, nonce, agentVerified = true, ok = true, boolValue = true)
      }

      Command.SETUP_PROFILE -> {
        val name =
          BridgeContract.sanitizeProfileName(intent.getStringExtra(BridgeContract.EXTRA_PROFILE_NAME))
            ?: "Work Space"
        val success = ProfilePostProvisioner.runIdempotentSetup(this, name)
        sendReply(
          replyTo = replyTo,
          nonce = nonce,
          agentVerified = true,
          ok = success,
          errorCode = if (success) null else BridgeContract.ERR_SECURITY,
        )
      }

      Command.ENABLE_SYSTEM_APP -> {
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          dpm.enableSystemApp(admin, pkg!!)
          sendReply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: IllegalArgumentException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.OPEN_PLAY_STORE -> {
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          dpm.enableSystemApp(admin, BridgeContract.PLAY_STORE_PACKAGE)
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
          sendReply(
            replyTo,
            nonce,
            agentVerified = true,
            ok = false,
            errorCode = BridgeContract.ERR_PLAY_STORE_UNAVAILABLE,
          )
          return
        }
        try {
          startActivity(marketIntent)
          sendReply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: ActivityNotFoundException) {
          sendReply(
            replyTo,
            nonce,
            agentVerified = true,
            ok = false,
            errorCode = BridgeContract.ERR_PLAY_STORE_UNAVAILABLE,
          )
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.RENAME_PROFILE -> {
        val newName =
          BridgeContract.sanitizeProfileName(intent.getStringExtra(BridgeContract.EXTRA_PROFILE_NAME))
        if (newName == null) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          dpm.setProfileName(admin, newName)
          sendReply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.WIPE_PROFILE -> {
        try {
          sendReply(replyTo, nonce, agentVerified = true, ok = true)
          dpm.wipeData(0)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      Command.REQUEST_UNINSTALL -> {
        val pkg = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(pkg)) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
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
            sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
            return
          }
          val uninstallIntent =
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).apply {
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
          startActivity(uninstallIntent)
          sendReply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: PackageManager.NameNotFoundException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
        } catch (_: ActivityNotFoundException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        } catch (_: SecurityException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          sendReply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }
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
    agentVerified: Boolean,
    ok: Boolean,
    boolValue: Boolean = false,
    errorCode: String? = null,
  ) {
    val bundle =
      Bundle().apply {
        putString(BridgeContract.REPLY_NONCE, nonce)
        putBoolean(BridgeContract.REPLY_AGENT_VERIFIED, agentVerified)
        putBoolean(BridgeContract.REPLY_OK, ok)
        putBoolean(BridgeContract.REPLY_BOOL_VALUE, boolValue)
        if (errorCode != null) {
          putString(BridgeContract.REPLY_ERROR_CODE, errorCode)
        }
      }
    val msg = Message.obtain().apply { data = bundle }
    try {
      replyTo.send(msg)
    } catch (_: RemoteException) {
    }
  }
}
