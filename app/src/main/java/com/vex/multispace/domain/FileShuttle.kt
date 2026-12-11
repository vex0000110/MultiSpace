package com.vex.multispace.domain

/**
 * Moving one file between the personal side and a space.
 *
 * There is no folder the two sides share, and the only transport that already works across the
 * profile boundary is the bridge, which carries a small message at a time. So a file travels in
 * pieces, and the receiving side proves it has every piece exactly once before anything is
 * written. Everything here is pure: the risky part of a file shuttle is the data, and the data can
 * be right before any of it touches a phone.
 */
object FileShuttle {
  /** Base64 of 128 KiB is about 175 KB, well inside what one bridge message may carry. */
  const val CHUNK_BYTES = 128 * 1024

  /** A file bigger than this is refused instead of quietly filling the space's storage. */
  const val MAX_BYTES = 64 * 1024 * 1024

  /** How many pieces a file of this size travels in. Zero for nothing at all. */
  fun pieceCount(sizeBytes: Int): Int {
    if (sizeBytes <= 0) return 0
    return (sizeBytes + CHUNK_BYTES - 1) / CHUNK_BYTES
  }

  /** The pieces of a file, in order. Empty for an empty file, which is refused rather than sent. */
  fun pieces(bytes: ByteArray): List<ByteArray> {
    if (bytes.isEmpty()) return emptyList()
    val count = pieceCount(bytes.size)
    return (0 until count).map { index ->
      val start = index * CHUNK_BYTES
      bytes.copyOfRange(start, minOf(start + CHUNK_BYTES, bytes.size))
    }
  }

  /**
   * A name the space can write inside its own folder. A separator, a parent step or a leading dot
   * is refused instead of being cleaned up into a name the user did not ask for.
   */
  fun safeName(raw: String?): String? {
    val name = raw?.trim().orEmpty()
    if (name.isEmpty() || name.length > MAX_NAME_CHARS) return null
    if (name.startsWith(".")) return null
    if (name.contains("..")) return null
    if (name.any { it == '/' || it == '\\' || it == '\u0000' }) return null
    return name
  }

  const val MAX_NAME_CHARS = 128
}

/** Why a piece or a whole file was refused. Every value is something the user can be told. */
enum class ShuttleRefusal {
  EMPTY_FILE,
  TOO_BIG,
  BAD_NAME,
  PIECE_OUT_OF_RANGE,
  PIECE_DUPLICATE,
  PIECE_TOO_BIG,
}

/** The file, or the reason it cannot be written yet. */
sealed interface ShuttleResult {
  class Ready(
    val bytes: ByteArray,
  ) : ShuttleResult

  data object Incomplete : ShuttleResult

  /** Every piece arrived and they still do not add up to the size that was announced. */
  data object WrongSize : ShuttleResult
}

/**
 * Collects the pieces of one file. A piece can arrive in any order, and the same piece arriving
 * twice is refused rather than allowed to overwrite what is already there.
 */
class FileShuttleReceiver(
  val name: String,
  val sizeBytes: Int,
) {
  private val expected = FileShuttle.pieceCount(sizeBytes)
  private val parts = arrayOfNulls<ByteArray>(expected)

  fun accept(
    index: Int,
    bytes: ByteArray,
  ): ShuttleRefusal? {
    val refusal = refusalFor(index, bytes)
    if (refusal != null) return refusal
    parts[index] = bytes
    return null
  }

  private fun refusalFor(
    index: Int,
    bytes: ByteArray,
  ): ShuttleRefusal? =
    when {
      sizeBytes <= 0 -> ShuttleRefusal.EMPTY_FILE
      sizeBytes > FileShuttle.MAX_BYTES -> ShuttleRefusal.TOO_BIG
      FileShuttle.safeName(name) == null -> ShuttleRefusal.BAD_NAME
      index < 0 || index >= expected -> ShuttleRefusal.PIECE_OUT_OF_RANGE
      parts[index] != null -> ShuttleRefusal.PIECE_DUPLICATE
      bytes.isEmpty() || bytes.size > FileShuttle.CHUNK_BYTES -> ShuttleRefusal.PIECE_TOO_BIG
      else -> null
    }

  /** The whole file once every piece is in, and only then. */
  fun assemble(): ShuttleResult {
    var total = 0
    for (index in 0 until expected) {
      val piece = parts[index] ?: return ShuttleResult.Incomplete
      total += piece.size
    }
    if (total != sizeBytes) return ShuttleResult.WrongSize
    val joined = ByteArray(total)
    var at = 0
    for (index in 0 until expected) {
      val piece = parts[index] ?: return ShuttleResult.Incomplete
      piece.copyInto(joined, at)
      at += piece.size
    }
    return ShuttleResult.Ready(joined)
  }
}
