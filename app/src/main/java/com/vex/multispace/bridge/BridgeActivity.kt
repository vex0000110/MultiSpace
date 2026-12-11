package com.vex.multispace.bridge

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.app.admin.PackagePolicy
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import android.os.UserManager
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.vex.multispace.admin.ProfilePostProvisioner
import com.vex.multispace.domain.ShuttleOutcome
import com.vex.multispace.domain.ShuttleRefusal
import com.vex.multispace.domain.ShuttleSink
import com.vex.multispace.domain.model.CrossProfileAccess
import com.vex.multispace.domain.model.CrossProfileAccessPolicy
import com.vex.multispace.domain.model.IsolationControl
import java.io.File

/**
 * Lives inside the managed profile. It is disabled in the primary profile by the manifest,
 * and answers only when this copy really is the profile owner.
 */
class BridgeActivity : Activity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val replyTo = readReplyMessenger()
    val nonce = intent.getStringExtra(BridgeContract.EXTRA_NONCE)
    if (replyTo == null || nonce.isNullOrBlank()) {
      finish()
      return
    }

    if (!callerIsOurPackage()) {
      reply(replyTo, nonce, agentVerified = false, ok = false, errorCode = BridgeContract.ERR_SECURITY)
      finish()
      return
    }

    val policy = getSystemService(DevicePolicyManager::class.java)
    if (policy == null || !policy.isProfileOwnerApp(packageName)) {
      // The wrong copy was reached. Say so explicitly instead of failing silently.
      reply(replyTo, nonce, agentVerified = false, ok = false, errorCode = BridgeContract.ERR_SECURITY)
      finish()
      return
    }

    val command = BridgeContract.parseCommand(intent.getStringExtra(BridgeContract.EXTRA_COMMAND))
    if (command == null) {
      reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
      finish()
      return
    }

    execute(policy, command, replyTo, nonce)
    finish()
  }

  private fun execute(
    policy: DevicePolicyManager,
    command: BridgeContract.Command,
    replyTo: Messenger,
    nonce: String,
  ) {
    val admin = ProfilePostProvisioner.adminComponent(this)
    when (command) {
      BridgeContract.Command.PING ->
        reply(replyTo, nonce, agentVerified = true, ok = true, boolValue = true)

      BridgeContract.Command.SETUP_PROFILE -> {
        val name =
          BridgeContract.sanitizeName(intent.getStringExtra(BridgeContract.EXTRA_PROFILE_NAME))
            ?: getString(com.vex.multispace.R.string.default_profile_name)
        val ok = ProfilePostProvisioner.runIdempotentSetup(this, name)
        reply(
          replyTo,
          nonce,
          agentVerified = true,
          ok = ok,
          errorCode = if (ok) null else BridgeContract.ERR_BRIDGE_CLOSED,
        )
      }

      BridgeContract.Command.ENABLE_SYSTEM_APP -> {
        val target = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(target)) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          policy.enableSystemApp(admin, target!!)
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: SecurityException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: IllegalArgumentException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
        } catch (_: RuntimeException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      BridgeContract.Command.OPEN_PLAY_STORE -> {
        val target = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(target)) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          policy.enableSystemApp(admin, BridgeContract.PLAY_STORE)
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        } catch (_: RuntimeException) {
        }

        val market =
          Intent(Intent.ACTION_VIEW, "market://details?id=$target".toUri()).apply {
            setPackage(BridgeContract.PLAY_STORE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        val resolved =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(market, PackageManager.ResolveInfoFlags.of(0L))
          } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(market, 0)
          }
        if (resolved == null) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_PLAY_STORE_UNAVAILABLE)
          return
        }
        try {
          startActivity(market)
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: ActivityNotFoundException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_PLAY_STORE_UNAVAILABLE)
        } catch (_: SecurityException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      BridgeContract.Command.RENAME_PROFILE -> {
        val name = BridgeContract.sanitizeName(intent.getStringExtra(BridgeContract.EXTRA_PROFILE_NAME))
        if (name == null) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          policy.setProfileName(admin, name)
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: SecurityException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      BridgeContract.Command.WIPE_PROFILE -> {
        try {
          // Reply first: wiping the profile kills this process.
          reply(replyTo, nonce, agentVerified = true, ok = true)
          policy.wipeData(0)
        } catch (_: SecurityException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      BridgeContract.Command.APPLY_ISOLATION -> {
        val control = intent.getStringExtra(BridgeContract.EXTRA_CONTROL)
        val enabled = intent.getBooleanExtra(BridgeContract.EXTRA_ENABLED, true)
        val applied = applyIsolation(policy, admin, control, enabled)
        if (applied) {
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } else {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNSUPPORTED_CONTROL)
        }
      }

      BridgeContract.Command.READ_ISOLATION -> {
        val controls = readIsolationControls(policy, admin)
        reply(replyTo, nonce, agentVerified = true, ok = true, controls = controls)
      }

      BridgeContract.Command.SET_SPACE_TIMEZONE -> {
        val zoneId = intent.getStringExtra(BridgeContract.EXTRA_TIMEZONE)
        val ok = zoneId != null && setTimeZone(policy, admin, zoneId)
        if (ok) {
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } else {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNSUPPORTED_CONTROL)
        }
      }

      BridgeContract.Command.SET_SPACE_HOME -> {
        val ok =
          try {
            val filter =
              IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
              }
            // The home screen ships disabled so the personal copy never offers itself as a
            // launcher. Pointing the space at it only works with the component switched on, so
            // the state is set here rather than assumed from an earlier setup pass.
            ProfilePostProvisioner.setComponentEnabled(
              this,
              com.vex.multispace.SpaceHomeActivity::class.java,
              enabled = true,
            )
            policy.clearPackagePersistentPreferredActivities(admin, packageName)
            policy.addPersistentPreferredActivity(
              admin,
              filter,
              ComponentName(this, com.vex.multispace.SpaceHomeActivity::class.java),
            )
            true
          } catch (_: SecurityException) {
            false
          } catch (_: RuntimeException) {
            false
          }
        if (ok) {
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } else {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNSUPPORTED_CONTROL)
        }
      }

      BridgeContract.Command.ENABLE_GOOGLE_PLAY -> {
        // A profile owner may switch on system apps for its own user, one package at a time.
        var storeReady = false
        var refused = false
        for (packageName in googlePackages) {
          try {
            policy.enableSystemApp(admin, packageName)
            if (packageName == BridgeContract.PLAY_STORE) storeReady = true
          } catch (_: IllegalArgumentException) {
            // This phone does not carry that package.
          } catch (_: SecurityException) {
            refused = true
          } catch (_: RuntimeException) {
          }
        }
        if (refused && !storeReady) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } else {
          reply(replyTo, nonce, agentVerified = true, ok = true, boolValue = storeReady)
        }
      }

      BridgeContract.Command.OPEN_ADD_ACCOUNT -> {
        val addAccount =
          Intent(android.provider.Settings.ACTION_ADD_ACCOUNT).apply {
            putExtra(
              android.provider.Settings.EXTRA_ACCOUNT_TYPES,
              arrayOf(BridgeContract.GOOGLE_ACCOUNT_TYPE),
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        try {
          startActivity(addAccount)
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: ActivityNotFoundException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_NO_ACCOUNT_SCREEN)
        } catch (_: SecurityException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      BridgeContract.Command.CLONE_PACKAGE -> {
        val target = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(target)) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        when (val outcome = installExisting(policy, admin, target!!)) {
          CloneOutcome.ACCEPTED -> reply(replyTo, nonce, agentVerified = true, ok = true)
          CloneOutcome.UNSUPPORTED ->
            reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_CLONE_UNSUPPORTED)
          CloneOutcome.REFUSED ->
            reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
          CloneOutcome.NOT_AFFILIATED ->
            reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_CLONE_NOT_AFFILIATED)
        }
      }

      BridgeContract.Command.OPEN_APP -> {
        val target = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(target)) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        // The app's own launcher entry, resolved inside this space, so what opens is the copy that
        // lives here and not the one on the phone.
        val launch = packageManager.getLaunchIntentForPackage(target!!)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch == null) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_NO_LAUNCH_INTENT)
          return
        }
        try {
          startActivity(launch)
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: ActivityNotFoundException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_NO_LAUNCH_INTENT)
        } catch (_: SecurityException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }

      BridgeContract.Command.SHUTTLE_START -> {
        val name = intent.getStringExtra(BridgeContract.EXTRA_FILE_NAME)
        val size = intent.getIntExtra(BridgeContract.EXTRA_FILE_SIZE, 0)
        val refusal = shuttleSink().start(name.orEmpty(), size)
        replyShuttle(replyTo, nonce, refusal)
      }

      BridgeContract.Command.SHUTTLE_PIECE -> {
        val index = intent.getIntExtra(BridgeContract.EXTRA_PIECE_INDEX, -1)
        val bytes = intent.getByteArrayExtra(BridgeContract.EXTRA_PIECE_BYTES)
        if (bytes == null) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        replyShuttle(replyTo, nonce, shuttleSink().piece(index, bytes))
      }

      BridgeContract.Command.SHUTTLE_FINISH -> {
        when (val outcome = shuttleSink().finish()) {
          is ShuttleOutcome.Saved ->
            reply(replyTo, nonce, agentVerified = true, ok = true, path = outcome.file.absolutePath)
          is ShuttleOutcome.Refused -> replyShuttle(replyTo, nonce, outcome.refusal)
        }
      }

      BridgeContract.Command.UNINSTALL_APP -> {
        val target = intent.getStringExtra(BridgeContract.EXTRA_PACKAGE_NAME)
        if (!BridgeContract.isValidPackageName(target)) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
          return
        }
        try {
          val info =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              packageManager.getApplicationInfo(target!!, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
              @Suppress("DEPRECATION")
              packageManager.getApplicationInfo(target!!, 0)
            }
          if ((info.flags and ApplicationInfo.FLAG_SYSTEM) != 0) {
            reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
            return
          }
          startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", target, null))
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
          )
          reply(replyTo, nonce, agentVerified = true, ok = true)
        } catch (_: PackageManager.NameNotFoundException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_INVALID_ARGS)
        } catch (_: SecurityException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_SECURITY)
        } catch (_: RuntimeException) {
          reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = BridgeContract.ERR_UNEXPECTED)
        }
      }
    }
  }

  /**
   * Defence in depth on top of the signature permission: the command has to come from our own
   * package. Returns true when the platform cannot say who launched this activity.
   */
  private fun callerIsOurPackage(): Boolean {
    // The platform only reports the launching app from Android 14 on; below that the
    // signature permission is the control that applies.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
    val uid = launchedFromUid
    if (uid == Process.INVALID_UID) return true
    val launchedFrom = packageManager.getNameForUid(uid)?.substringBefore(':') ?: return true
    return launchedFrom == packageName
  }

  private enum class CloneOutcome { ACCEPTED, UNSUPPORTED, REFUSED, NOT_AFFILIATED }

  /**
   * The package policy that carries one cross-profile switch on Android 14 and later. Isolation on
   * is an allowlist that names no package, so the phone's own dialer and contacts are shut out
   * too; isolation off is a blocklist that blocks nobody.
   */
  @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
  private fun crossProfilePackagePolicy(enabled: Boolean): PackagePolicy =
    when (CrossProfileAccessPolicy.mode(enabled, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
      CrossProfileAccess.PACKAGE_BLOCKLIST -> PackagePolicy(PackagePolicy.PACKAGE_POLICY_BLOCKLIST)
      else -> PackagePolicy(PackagePolicy.PACKAGE_POLICY_ALLOWLIST)
    }

  /**
   * What the space really has on, read from the platform instead of remembered. Two controls are
   * absent on purpose: Android has no public getter for the home screen or the time zone, so those
   * two stay actions this session performed rather than state we claim to know.
   */
  private fun readIsolationControls(
    policy: DevicePolicyManager,
    admin: ComponentName,
  ): List<String> {
    val applied = mutableListOf<String>()
    if (policy.getScreenCaptureDisabled(admin)) applied.add(IsolationControl.SCREEN_CAPTURE.name)
    if (contactsSearchDenied(policy, admin)) applied.add(IsolationControl.CONTACT_SEARCH.name)
    if (callerIdDenied(policy, admin)) applied.add(IsolationControl.CALLER_ID.name)
    if (policy.getBluetoothContactSharingDisabled(admin)) {
      applied.add(IsolationControl.BLUETOOTH_CONTACTS.name)
    }
    if (profileLockIsOn(policy, admin)) applied.add(IsolationControl.PROFILE_LOCK.name)
    val restrictions = policy.getUserRestrictions(admin)
    if (restrictions.getBoolean(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)) {
      applied.add(IsolationControl.UNKNOWN_SOURCES_INSTALLS.name)
    }
    return applied
  }

  @Suppress("DEPRECATION")
  private fun contactsSearchDenied(
    policy: DevicePolicyManager,
    admin: ComponentName,
  ): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val access = policy.managedProfileContactsAccessPolicy
      access != null && access.policyType != PackagePolicy.PACKAGE_POLICY_BLOCKLIST
    } else {
      policy.getCrossProfileContactsSearchDisabled(admin)
    }

  @Suppress("DEPRECATION")
  private fun callerIdDenied(
    policy: DevicePolicyManager,
    admin: ComponentName,
  ): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val access = policy.managedProfileCallerIdAccessPolicy
      access != null && access.policyType != PackagePolicy.PACKAGE_POLICY_BLOCKLIST
    } else {
      policy.getCrossProfileCallerIdDisabled(admin)
    }

  @Suppress("DEPRECATION")
  private fun profileLockIsOn(
    policy: DevicePolicyManager,
    admin: ComponentName,
  ): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      policy.requiredPasswordComplexity != DevicePolicyManager.PASSWORD_COMPLEXITY_NONE
    } else {
      policy.getPasswordQuality(admin) != DevicePolicyManager.PASSWORD_QUALITY_UNSPECIFIED
    }

  @Suppress("DEPRECATION")
  private fun applyIsolation(
    policy: DevicePolicyManager,
    admin: ComponentName,
    control: String?,
    enabled: Boolean,
  ): Boolean {
    return try {
      when (control) {
        "SCREEN_CAPTURE" -> policy.setScreenCaptureDisabled(admin, enabled)
        "CONTACT_SEARCH" ->
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            policy.setManagedProfileContactsAccessPolicy(crossProfilePackagePolicy(enabled))
          } else {
            policy.setCrossProfileContactsSearchDisabled(admin, enabled)
          }
        "CALLER_ID" ->
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            policy.setManagedProfileCallerIdAccessPolicy(crossProfilePackagePolicy(enabled))
          } else {
            policy.setCrossProfileCallerIdDisabled(admin, enabled)
          }
        "BLUETOOTH_CONTACTS" -> policy.setBluetoothContactSharingDisabled(admin, enabled)
        "PROFILE_LOCK" -> setProfileLock(policy, admin, enabled)
        "UNKNOWN_SOURCES_INSTALLS" -> {
          if (enabled) {
            policy.addUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
          } else {
            policy.clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
          }
        }
        else -> return false
      }
      true
    } catch (_: SecurityException) {
      false
    } catch (_: IllegalArgumentException) {
      false
    } catch (_: RuntimeException) {
      false
    }
  }

  @Suppress("DEPRECATION")
  private fun setProfileLock(
    policy: DevicePolicyManager,
    admin: ComponentName,
    enabled: Boolean,
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      policy.setRequiredPasswordComplexity(
        if (enabled) {
          DevicePolicyManager.PASSWORD_COMPLEXITY_MEDIUM
        } else {
          DevicePolicyManager.PASSWORD_COMPLEXITY_NONE
        },
      )
    } else {
      policy.setPasswordQuality(
        admin,
        if (enabled) {
          DevicePolicyManager.PASSWORD_QUALITY_NUMERIC
        } else {
          DevicePolicyManager.PASSWORD_QUALITY_UNSPECIFIED
        },
      )
    }
  }

  private fun setTimeZone(
    policy: DevicePolicyManager,
    admin: ComponentName,
    zoneId: String,
  ): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    return try {
      policy.setSystemSetting(admin, "auto_time_zone", "0")
      policy.setSystemSetting(admin, "time_zone", zoneId)
      true
    } catch (_: SecurityException) {
      false
    } catch (_: IllegalArgumentException) {
      false
    } catch (_: RuntimeException) {
      false
    }
  }

  private val googlePackages =
    listOf(
      BridgeContract.PLAY_STORE,
      BridgeContract.PLAY_SERVICES,
      BridgeContract.GOOGLE_SERVICES_FRAMEWORK,
    )

  /**
   * Installs a copy of a package that already exists on the phone into this profile.
   *
   * - A system app is switched on for this user with the device policy manager (API 21+).
   * - Android 9+ can install an existing package as the profile owner
   *   (DevicePolicyManager.installExistingPackage, API 28+).
   * - PackageInstaller.installExistingPackage is deliberately not used: it requires
   *   INSTALL_PACKAGES and com.android.permission.INSTALL_EXISTING_PACKAGES, which are system
   *   permissions an ordinary profile owner never holds.
   * - Android 7-8 have no public way to do this, so the caller is told to use the store instead.
   */
  private fun installExisting(
    policy: DevicePolicyManager,
    admin: android.content.ComponentName,
    packageName: String,
  ): CloneOutcome {
    val enabledAsSystemApp =
      try {
        policy.enableSystemApp(admin, packageName)
        true
      } catch (_: IllegalArgumentException) {
        false
      } catch (_: SecurityException) {
        return CloneOutcome.REFUSED
      } catch (_: RuntimeException) {
        false
      }
    if (enabledAsSystemApp) return CloneOutcome.ACCEPTED

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      return try {
        if (policy.installExistingPackage(admin, packageName)) {
          CloneOutcome.ACCEPTED
        } else {
          CloneOutcome.UNSUPPORTED
        }
      } catch (_: SecurityException) {
        // The one refusal that has a reason the user can act on: a profile owner may install an
        // existing package only into a user affiliated with the device (Android 9 and later).
        // Reported as itself instead of as an app Android will not copy.
        if (isAffiliated(policy)) CloneOutcome.REFUSED else CloneOutcome.NOT_AFFILIATED
      } catch (_: IllegalArgumentException) {
        CloneOutcome.UNSUPPORTED
      } catch (_: RuntimeException) {
        CloneOutcome.UNSUPPORTED
      }
    }

    return CloneOutcome.UNSUPPORTED
  }

  /**
   * Whether this user is affiliated with the device. Only an affiliated user may receive a package
   * that a profile owner installs. Unknown counts as affiliated, so the failure is reported as a
   * plain refusal rather than inventing a reason the phone did not give.
   */
  private fun isAffiliated(policy: DevicePolicyManager): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return true
    return try {
      policy.isAffiliatedUser()
    } catch (_: RuntimeException) {
      true
    }
  }

  /** One transfer at a time, kept across the three calls that carry it. */
  private fun shuttleSink(): ShuttleSink = ShuttleInbox.sink(this)

  private fun replyShuttle(
    replyTo: Messenger,
    nonce: String,
    refusal: ShuttleRefusal?,
  ) {
    if (refusal == null) {
      reply(replyTo, nonce, agentVerified = true, ok = true)
    } else {
      reply(replyTo, nonce, agentVerified = true, ok = false, errorCode = refusal.name)
    }
  }

  private fun readReplyMessenger(): Messenger? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(BridgeContract.EXTRA_REPLY_TO, Messenger::class.java)
    } else {
      @Suppress("DEPRECATION")
      intent.getParcelableExtra(BridgeContract.EXTRA_REPLY_TO)
    }

  private fun reply(
    replyTo: Messenger,
    nonce: String,
    agentVerified: Boolean,
    ok: Boolean,
    boolValue: Boolean = false,
    errorCode: String? = null,
    controls: List<String>? = null,
    path: String? = null,
  ) {
    val data =
      Bundle().apply {
        putString(BridgeContract.REPLY_NONCE, nonce)
        putBoolean(BridgeContract.REPLY_AGENT_VERIFIED, agentVerified)
        putBoolean(BridgeContract.REPLY_OK, ok)
        putBoolean(BridgeContract.REPLY_BOOL_VALUE, boolValue)
        if (errorCode != null) putString(BridgeContract.REPLY_ERROR_CODE, errorCode)
        if (controls != null) putStringArrayList(BridgeContract.REPLY_CONTROLS, ArrayList(controls))
        if (path != null) putString(BridgeContract.REPLY_PATH, path)
      }
    try {
      replyTo.send(Message.obtain().apply { this.data = data })
    } catch (_: RemoteException) {
    }
  }
}

/**
 * The transfer in progress. The three shuttle commands arrive as three separate activity
 * instances, so the sink has to live outside them; a second transfer replaces the first, which is
 * the honest behaviour for a shuttle that moves one file at a time.
 */
private object ShuttleInbox {
  private var sink: ShuttleSink? = null

  fun sink(context: Activity): ShuttleSink {
    val existing = sink
    if (existing != null) return existing
    val created = ShuttleSink(File(context.filesDir, FOLDER))
    sink = created
    return created
  }

  /** What arrives lands in the space's own storage, not anywhere shared. */
  private const val FOLDER = "received"
}
