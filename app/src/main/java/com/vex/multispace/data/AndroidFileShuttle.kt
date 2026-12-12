package com.vex.multispace.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.vex.multispace.domain.FileShuttle
import com.vex.multispace.domain.FileShuttleSender
import com.vex.multispace.domain.gateway.FileShuttleGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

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
        val meta = metadata(parsed)
        val name = meta.name ?: parsed.lastPathSegment ?: DEFAULT_NAME
        // A provider that states the size lets the file be read one call's worth at a time, so a
        // large pick never sits in memory whole. An unknown size falls back to the bounded read.
        if (meta.size in 1..FileShuttle.MAX_BYTES) {
          // Inside the range checked above, so this cannot lose anything.
          return@withContext readInPieces(parsed, name, meta.size.toInt())
        }
        val bytes =
          readBounded(parsed)
            ?: return@withContext Result.failure(DomainException(DomainError.Unexpected("READ_FILE")))
        if (bytes.size > FileShuttle.MAX_BYTES) {
          // Stopped while reading rather than after: a two gigabyte pick must not be loaded into
          // memory only to be refused for being too big.
          return@withContext Result.failure(DomainException(DomainError.Unexpected("FILE_TOO_BIG")))
        }
        sender.send(name, bytes)
      } catch (_: SecurityException) {
        Result.failure(DomainException(DomainError.SecurityDenied))
      } catch (_: RuntimeException) {
        Result.failure(DomainException(DomainError.Unexpected("READ_FILE")))
      }
    }

  /** Streams the document to the space, one call's worth of pieces at a time. */
  private suspend fun readInPieces(
    uri: Uri,
    name: String,
    sizeBytes: Int,
  ): Result<String> {
    val input =
      context.contentResolver.openInputStream(uri)
        ?: return Result.failure(DomainException(DomainError.Unexpected("NO_STREAM")))
    return input.use { stream ->
      sender.sendStreaming(name, sizeBytes) { count -> readPieces(stream, count) }
    }
  }

  /** Reads exactly [count] pieces, or fewer when the stream ends early. */
  private fun readPieces(
    input: java.io.InputStream,
    count: Int,
  ): List<ByteArray> {
    val pieces = mutableListOf<ByteArray>()
    repeat(count) {
      val piece = readPiece(input)
      if (piece != null) pieces.add(piece)
    }
    return pieces
  }

  private fun readPiece(input: java.io.InputStream): ByteArray? {
    val buffer = ByteArray(FileShuttle.CHUNK_BYTES)
    var filled = 0
    while (filled < buffer.size) {
      val read = input.read(buffer, filled, buffer.size - filled)
      if (read <= 0) break
      filled += read
    }
    return if (filled == 0) null else buffer.copyOfRange(0, filled)
  }

  /**
   * Reads at most one byte more than the limit, so the caller can tell "too big" from "empty"
   * without ever holding more than the cap in memory.
   */
  private fun readBounded(uri: Uri): ByteArray? =
    context.contentResolver.openInputStream(uri)?.use { input ->
      val out = ByteArrayOutputStream()
      val chunk = ByteArray(READ_CHUNK)
      while (true) {
        val read = input.read(chunk)
        if (read <= 0) break
        out.write(chunk, 0, read)
        if (out.size() > FileShuttle.MAX_BYTES) return out.toByteArray()
      }
      out.toByteArray()
    }

  /** The name the file has where it came from, and its size when the provider states one. */
  private fun metadata(uri: Uri): Metadata =
    try {
      context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
          if (!cursor.moveToFirst()) return Metadata(null, UNKNOWN_SIZE)
          Metadata(
            name = cursor.getString(0),
            size = if (cursor.columnCount > 1 && !cursor.isNull(1)) cursor.getLong(1) else UNKNOWN_SIZE,
          )
        } ?: Metadata(null, UNKNOWN_SIZE)
    } catch (_: RuntimeException) {
      Metadata(null, UNKNOWN_SIZE)
    }

  private data class Metadata(
    val name: String?,
    val size: Long,
  )

  private companion object {
    const val DEFAULT_NAME = "file"
    const val READ_CHUNK = 64 * 1024

    /** What a provider reports when it cannot say how big the file is. */
    const val UNKNOWN_SIZE = -1L
  }
}
