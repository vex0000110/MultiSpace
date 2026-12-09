package com.example.multispace.data.bridge

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.example.multispace.data.bridge.BridgeContract.Command
import com.example.multispace.domain.gateway.BridgeResult
import com.example.multispace.domain.gateway.ProfileBridge
import com.example.multispace.domain.model.DomainError
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

class MessengerProfileBridge(
  private val context: Context,
  private val activityHost: ActivityHost,
  private val timeoutMs: Long = 3_500L,
) : ProfileBridge {

  override suspend fun ping(): BridgeResult<Boolean> {
    return sendCommand(Command.PING) { bundle ->
      bundle.getBoolean(BridgeContract.REPLY_BOOL_VALUE, false)
    }
  }

  override suspend fun ensurePostProvisioningSetup(profileName: String): BridgeResult<Unit> {
    val safeName = BridgeContract.sanitizeProfileName(profileName) ?: "Work Space"
    return sendUnitCommand(
      command = Command.SETUP_PROFILE,
      configure = { putExtra(BridgeContract.EXTRA_PROFILE_NAME, safeName) },
    )
  }

  override suspend fun enableSystemApp(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidInput("packageName"))
    }
    return sendUnitCommand(
      command = Command.ENABLE_SYSTEM_APP,
      configure = { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) },
    )
  }

  override suspend fun openPlayStoreInWorkProfile(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidInput("packageName"))
    }
    return sendUnitCommand(
      command = Command.OPEN_PLAY_STORE,
      configure = { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) },
    )
  }

  override suspend fun renameProfile(newName: String): BridgeResult<Unit> {
    val sanitized = BridgeContract.sanitizeProfileName(newName)
      ?: return BridgeResult.Error(DomainError.InvalidInput("profileName"))
    return sendUnitCommand(
      command = Command.RENAME_PROFILE,
      configure = { putExtra(BridgeContract.EXTRA_PROFILE_NAME, sanitized) },
    )
  }

  override suspend fun wipeProfile(): BridgeResult<Unit> {
    return sendUnitCommand(Command.WIPE_PROFILE)
  }

  override suspend fun requestUninstallInWorkProfile(packageName: String): BridgeResult<Unit> {
    if (!BridgeContract.isValidPackageName(packageName)) {
      return BridgeResult.Error(DomainError.InvalidInput("packageName"))
    }
    return sendUnitCommand(
      command = Command.REQUEST_UNINSTALL,
      configure = { putExtra(BridgeContract.EXTRA_PACKAGE_NAME, packageName) },
    )
  }

  private suspend fun sendUnitCommand(
    command: Command,
    configure: Intent.() -> Unit = {},
  ): BridgeResult<Unit> = sendCommand(command = command, configure = configure, mapSuccess = {})

  private suspend fun <T> sendCommand(
    command: Command,
    configure: Intent.() -> Unit = {},
    mapSuccess: (Bundle) -> T,
  ): BridgeResult<T> {
    val nonce = UUID.randomUUID().toString()
    val deferred = CompletableDeferred<Bundle>()
    val handler =
      object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
          val data = Bundle(msg.data)
          if (data.getString(BridgeContract.REPLY_NONCE) == nonce && !deferred.isCompleted) {
            deferred.complete(data)
          }
        }
      }
    val replyMessenger = Messenger(handler)
    val intent =
      BridgeContract.createBridgeIntent(context.packageName).apply {
        putExtra(BridgeContract.EXTRA_COMMAND, command.name)
        putExtra(BridgeContract.EXTRA_NONCE, nonce)
        putExtra(BridgeContract.EXTRA_REPLY_TO, replyMessenger)
        configure()
      }

    try {
      activityHost.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      return BridgeResult.Unreachable
    } catch (_: SecurityException) {
      return BridgeResult.Error(DomainError.SecurityDenied)
    } catch (_: RuntimeException) {
      return BridgeResult.Unreachable
    }

    val reply = withTimeoutOrNull(timeoutMs) { deferred.await() } ?: return BridgeResult.Unreachable

    // F3: Reject any answer from a copy that is not profile owner.
    if (!reply.getBoolean(BridgeContract.REPLY_AGENT_VERIFIED, false)) {
      return BridgeResult.Unreachable
    }

    val ok = reply.getBoolean(BridgeContract.REPLY_OK, false)
    if (ok) {
      return BridgeResult.Success(mapSuccess(reply))
    }
    return BridgeResult.Error(mapErrorCode(reply.getString(BridgeContract.REPLY_ERROR_CODE)))
  }

  private fun mapErrorCode(code: String?): DomainError {
    return when (code) {
      BridgeContract.ERR_SECURITY,
      BridgeContract.ERR_NOT_PROFILE_OWNER -> DomainError.SecurityDenied
      BridgeContract.ERR_PLAY_STORE_UNAVAILABLE -> DomainError.PlayStoreUnavailable
      BridgeContract.ERR_INVALID_ARGS -> DomainError.InvalidInput("bridge")
      else -> DomainError.Unexpected(code ?: "BRIDGE_ERROR")
    }
  }
}
