package com.vex.multispace.bridge

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.model.DomainError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Sends commands to the profile-owner copy. A reply is only accepted when that copy proved
 * it is the profile owner, so the primary profile's own copy can never answer.
 */
class MessengerProfileBridge(
  private val context: Context,
  private val activityHost: ActivityHost,
  private val timeoutMs: Long = 10_000L,
) : ProfileBridge {
  private val pending = ConcurrentHashMap<String, CompletableDeferred<Bundle>>()

  private val replyMessenger: Messenger by lazy {
    Messenger(
      object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
          val data = Bundle(msg.data)
          val nonce = data.getString(BridgeContract.REPLY_NONCE) ?: return
          pending.remove(nonce)?.complete(data)
        }
      },
    )
  }

  override suspend fun ping(): BridgeResult<Boolean> =
    send(BridgeContract.Command.PING) { bundle ->
      bundle.getBoolean(BridgeContract.REPLY_BOOL_VALUE, false)
    }

  override suspend fun setupProfile(name: String): BridgeResult<Unit> {
    val safe = BridgeContract.sanitizeName(name) ?: return BridgeResult.Error(DomainError.InvalidName("profile"))
    return send(BridgeContract.Command.SETUP_PROFILE, { putExtra(BridgeContract.EXTRA_PROFILE_NAME, safe) }) { }
  }

  override suspend fun enableSystemApp(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidName("packageName"))
    }
    return send(
      BridgeContract.Command.ENABLE_SYSTEM_APP,
      { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) },
    ) { }
  }

  override suspend fun openPlayStore(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidName("packageName"))
    }
    return send(
      BridgeContract.Command.OPEN_PLAY_STORE,
      { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) },
    ) { }
  }

  override suspend fun renameProfile(name: String): BridgeResult<Unit> {
    val safe = BridgeContract.sanitizeName(name) ?: return BridgeResult.Error(DomainError.InvalidName("name"))
    return send(BridgeContract.Command.RENAME_PROFILE, { putExtra(BridgeContract.EXTRA_PROFILE_NAME, safe) }) { }
  }

  override suspend fun wipeProfile(): BridgeResult<Unit> = send(BridgeContract.Command.WIPE_PROFILE) { }

  override suspend fun uninstallApp(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidName("packageName"))
    }
    return send(BridgeContract.Command.UNINSTALL_APP, { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) }) { }
  }

  override suspend fun cloneExistingPackage(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidName("packageName"))
    }
    return send(BridgeContract.Command.CLONE_PACKAGE, { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) }) { }
  }

  override suspend fun enableGooglePlay(): BridgeResult<Boolean> =
    send(BridgeContract.Command.ENABLE_GOOGLE_PLAY) { bundle ->
      bundle.getBoolean(BridgeContract.REPLY_BOOL_VALUE, false)
    }

  override suspend fun openAddAccount(): BridgeResult<Unit> = send(BridgeContract.Command.OPEN_ADD_ACCOUNT) { }

  override suspend fun applyIsolation(
    control: String,
    enabled: Boolean,
  ): BridgeResult<Unit> =
    send(
      BridgeContract.Command.APPLY_ISOLATION,
      {
        putExtra(BridgeContract.EXTRA_CONTROL, control)
        putExtra(BridgeContract.EXTRA_ENABLED, enabled)
      },
    ) { }

  override suspend fun setSpaceTimeZone(zoneId: String): BridgeResult<Unit> =
    send(BridgeContract.Command.SET_SPACE_TIMEZONE, { putExtra(BridgeContract.EXTRA_TIMEZONE, zoneId) }) { }

  override suspend fun setSpaceHome(): BridgeResult<Unit> = send(BridgeContract.Command.SET_SPACE_HOME) { }

  override suspend fun openApp(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidName("packageName"))
    }
    return send(BridgeContract.Command.OPEN_APP, { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) }) { }
  }

  override suspend fun shuttleStart(
    name: String,
    sizeBytes: Int,
  ): BridgeResult<Unit> =
    send(
      BridgeContract.Command.SHUTTLE_START,
      {
        putExtra(BridgeContract.EXTRA_FILE_NAME, name)
        putExtra(BridgeContract.EXTRA_FILE_SIZE, sizeBytes)
      },
    ) { }

  override suspend fun shuttlePiece(
    index: Int,
    bytes: ByteArray,
  ): BridgeResult<Unit> =
    send(
      BridgeContract.Command.SHUTTLE_PIECE,
      {
        putExtra(BridgeContract.EXTRA_PIECE_INDEX, index)
        putExtra(BridgeContract.EXTRA_PIECE_BYTES, bytes)
      },
    ) { }

  override suspend fun shuttleFinish(): BridgeResult<String> =
    send(BridgeContract.Command.SHUTTLE_FINISH) { bundle ->
      bundle.getString(BridgeContract.REPLY_PATH).orEmpty()
    }

  override suspend fun readIsolation(): BridgeResult<Set<String>> =
    send(BridgeContract.Command.READ_ISOLATION) { bundle ->
      bundle.getStringArrayList(BridgeContract.REPLY_CONTROLS)?.toSet().orEmpty()
    }

  private suspend fun <T> send(
    command: BridgeContract.Command,
    configure: Intent.() -> Unit = {},
    mapSuccess: (Bundle) -> T,
  ): BridgeResult<T> {
    val nonce = UUID.randomUUID().toString()
    val deferred = CompletableDeferred<Bundle>()
    val intent =
      BridgeContract.createBridgeIntent(context.packageName).apply {
        putExtra(BridgeContract.EXTRA_COMMAND, command.name)
        putExtra(BridgeContract.EXTRA_NONCE, nonce)
        putExtra(BridgeContract.EXTRA_REPLY_TO, replyMessenger)
        configure()
      }

    pending[nonce] = deferred
    try {
      activityHost.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      pending.remove(nonce)
      return BridgeResult.Unreachable
    } catch (_: SecurityException) {
      pending.remove(nonce)
      return BridgeResult.Error(DomainError.SecurityDenied)
    } catch (_: RuntimeException) {
      pending.remove(nonce)
      return BridgeResult.Unreachable
    }

    // The profile may be paused or busy: a late reply is dropped rather than left registered.
    val reply =
      try {
        withTimeoutOrNull(timeoutMs) { deferred.await() }
      } finally {
        pending.remove(nonce)
      } ?: return BridgeResult.Unreachable

    if (!reply.getBoolean(BridgeContract.REPLY_AGENT_VERIFIED, false)) {
      // A copy that is not the profile owner answered. Treat the bridge as unavailable.
      return BridgeResult.Unreachable
    }
    if (reply.getBoolean(BridgeContract.REPLY_OK, false)) {
      return BridgeResult.Success(mapSuccess(reply))
    }
    return BridgeResult.Error(mapError(reply.getString(BridgeContract.REPLY_ERROR_CODE)))
  }

  private fun mapError(code: String?): DomainError =
    when (code) {
      BridgeContract.ERR_SECURITY -> DomainError.SecurityDenied
      BridgeContract.ERR_INVALID_ARGS -> DomainError.InvalidName("bridge")
      BridgeContract.ERR_PLAY_STORE_UNAVAILABLE -> DomainError.PlayStoreUnavailable
      BridgeContract.ERR_CLONE_UNSUPPORTED -> DomainError.CloneUnsupported
      BridgeContract.ERR_CLONE_NOT_AFFILIATED -> DomainError.CloneNotAffiliated
      BridgeContract.ERR_NO_ACCOUNT_SCREEN -> DomainError.PlayStoreUnavailable
      BridgeContract.ERR_UNSUPPORTED_CONTROL -> DomainError.UnsupportedOnThisAndroid
      else -> DomainError.Unexpected(code ?: "BRIDGE_ERROR")
    }
}
