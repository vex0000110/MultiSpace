package com.vex.multispace.domain

import java.io.File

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

  /** Where a space keeps what arrived. One name, so the receiver and the console agree. */
  const val FOLDER = "received"

  /**
   * How many pieces travel in one bridge call. Each call starts the space's bridge activity again,
   * so batching cuts hundreds of activity starts down to dozens, while 4 x 128 KiB stays well
   * inside what one message may carry.
   */
  const val PIECES_PER_CALL = 4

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

  /** Several pieces as one payload, which is what a batched call carries. */
  fun join(pieces: List<ByteArray>): ByteArray {
    val joined = ByteArray(pieces.sumOf { it.size })
    var at = 0
    for (piece in pieces) {
      piece.copyInto(joined, at)
      at += piece.size
    }
    return joined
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

/** What happened to a finished transfer: the file, or the reason nothing was written. */
sealed interface ShuttleOutcome {
  class Saved(
    val file: File,
  ) : ShuttleOutcome

  data class Refused(
    val refusal: ShuttleRefusal,
  ) : ShuttleOutcome
}

/**
 * The receiving end: one transfer at a time, into one folder. A transfer that never finishes is
 * dropped when the next one starts, and nothing is written until every piece is in.
 */
class ShuttleSink(
  private val folder: File,
) {
  private var current: FileShuttleReceiver? = null

  /** Begins a transfer. A previous one that never finished is dropped, not resumed. */
  fun start(
    name: String,
    sizeBytes: Int,
  ): ShuttleRefusal? {
    val refusal = refusalForStart(name, sizeBytes)
    if (refusal != null) {
      current = null
      return refusal
    }
    current = FileShuttleReceiver(name = FileShuttle.safeName(name)!!, sizeBytes = sizeBytes)
    return null
  }

  /**
   * One bridge call's worth of pieces, starting at [startIndex]. A payload longer than one piece is
   * split the same way the sender split it, so the two ends cannot disagree about the boundaries.
   */
  fun piece(
    startIndex: Int,
    payload: ByteArray,
  ): ShuttleRefusal? {
    // Null from accept means the piece was taken, so it cannot be folded into the missing-transfer
    // case with an elvis: that would report every accepted piece as refused.
    val receiver = current ?: return ShuttleRefusal.PIECE_OUT_OF_RANGE
    if (payload.isEmpty()) return ShuttleRefusal.PIECE_TOO_BIG
    var at = 0
    var index = startIndex
    while (at < payload.size) {
      val end = minOf(at + FileShuttle.CHUNK_BYTES, payload.size)
      val refusal = receiver.accept(index, payload.copyOfRange(at, end))
      if (refusal != null) return refusal
      at = end
      index += 1
    }
    return null
  }

  /** Writes the file, and only a complete one. */
  fun finish(): ShuttleOutcome {
    val receiver = current ?: return ShuttleOutcome.Refused(ShuttleRefusal.PIECE_OUT_OF_RANGE)
    return when (val result = receiver.assemble()) {
      is ShuttleResult.Ready -> {
        current = null
        ShuttleOutcome.Saved(write(receiver.name, result.bytes))
      }
      ShuttleResult.Incomplete -> ShuttleOutcome.Refused(ShuttleRefusal.PIECE_OUT_OF_RANGE)
      ShuttleResult.WrongSize -> ShuttleOutcome.Refused(ShuttleRefusal.PIECE_TOO_BIG)
    }
  }

  private fun write(
    name: String,
    bytes: ByteArray,
  ): File {
    folder.mkdirs()
    // A name that already exists is given a suffix instead of being overwritten: the file that is
    // already in the space is not this transfer's to replace.
    var target = File(folder, name)
    var copy = 1
    while (target.exists() && copy <= MAX_COPIES) {
      val dot = name.lastIndexOf('.')
      val stem = if (dot > 0) name.substring(0, dot) else name
      val suffix = if (dot > 0) name.substring(dot) else ""
      target = File(folder, "$stem ($copy)$suffix")
      copy += 1
    }
    target.writeBytes(bytes)
    return target
  }

  private fun refusalForStart(
    name: String,
    sizeBytes: Int,
  ): ShuttleRefusal? =
    when {
      sizeBytes <= 0 -> ShuttleRefusal.EMPTY_FILE
      sizeBytes > FileShuttle.MAX_BYTES -> ShuttleRefusal.TOO_BIG
      FileShuttle.safeName(name) == null -> ShuttleRefusal.BAD_NAME
      else -> null
    }

  private companion object {
    const val MAX_COPIES = 100
  }
}
