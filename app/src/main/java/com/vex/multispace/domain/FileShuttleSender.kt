package com.vex.multispace.domain

import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException

/**
 * The sending end of the file shuttle: announces the file, sends its pieces in order, and only
 * then asks the space to write it.
 *
 * A refusal at any point stops the transfer there. Carrying on would leave the space holding half
 * a file it will never write, and the user waiting for something that is not coming.
 */
class FileShuttleSender(
  private val bridge: ProfileBridge,
) {
  suspend fun send(
    name: String,
    bytes: ByteArray,
  ): Result<String> {
    val safeName =
      FileShuttle.safeName(name)
        ?: return Result.failure(DomainException(DomainError.Unexpected("BAD_NAME")))
    if (bytes.isEmpty()) return Result.failure(DomainException(DomainError.Unexpected("EMPTY_FILE")))
    if (bytes.size > FileShuttle.MAX_BYTES) {
      return Result.failure(DomainException(DomainError.Unexpected("FILE_TOO_BIG")))
    }

    refusalOf(bridge.shuttleStart(safeName, bytes.size))?.let { return it }

    val pieces = FileShuttle.pieces(bytes)
    var index = 0
    while (index < pieces.size) {
      val end = minOf(index + FileShuttle.PIECES_PER_CALL, pieces.size)
      val payload = FileShuttle.join(pieces.subList(index, end))
      refusalOf(bridge.shuttlePiece(index, payload))?.let { return it }
      index = end
    }

    return when (val done = bridge.shuttleFinish()) {
      is BridgeResult.Success -> Result.success(done.value)
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(done.error))
    }
  }

  /** A bridge answer as a failure this app can show, or null when the step was accepted. */
  private fun refusalOf(result: BridgeResult<*>): Result<String>? =
    when (result) {
      is BridgeResult.Success -> null
      is BridgeResult.Unreachable -> Result.failure(DomainException(DomainError.BridgeUnreachable))
      is BridgeResult.Error -> Result.failure(DomainException(result.error))
    }
}
