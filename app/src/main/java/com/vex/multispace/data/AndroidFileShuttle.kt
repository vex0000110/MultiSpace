package com.vex.multispace.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.vex.multispace.domain.FileShuttleSender
import com.vex.multispace.domain.gateway.FileShuttleGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the document the user picked and hands its bytes to the sender. Reading happens on the IO
 * dispatcher, and the file never leaves the phone: it crosses from this user into the space.
 */
class AndroidFileShuttle(
  private val context: Context,
  bridge: ProfileBridge,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : FileShuttleGateway {
  private val sender = FileShuttleSender(bridge)

  override suspend fun send(uri: String): Result<String> =
    withContext(io) {
      val parsed = uri.toUri()
      try {
        val name = displayName(parsed) ?: parsed.lastPathSegment ?: DEFAULT_NAME
        val bytes =
          context.contentResolver.openInputStream(parsed)?.use { it.readBytes() }
            ?: return@withContext Result.failure(DomainException(DomainError.Unexpected("NO_STREAM")))
        sender.send(name, bytes)
      } catch (_: SecurityException) {
        Result.failure(DomainException(DomainError.SecurityDenied))
      } catch (_: RuntimeException) {
        Result.failure(DomainException(DomainError.Unexpected("READ_FILE")))
      }
    }

  /** The name the file has where it came from, which is the name the space should keep. */
  private fun displayName(uri: Uri): String? =
    try {
      context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst() && cursor.columnCount > 0) cursor.getString(0) else null
        }
    } catch (_: RuntimeException) {
      null
    }

  private companion object {
    const val DEFAULT_NAME = "file"
  }
}
