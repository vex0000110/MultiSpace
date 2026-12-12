package com.vex.multispace.domain

import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.fake.FakeProfileBridge
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sender decides the order of the bridge calls, so the order is what these tests pin down: a
 * file is announced, sent, and only then written, and a refusal anywhere stops the transfer.
 */
class FileShuttleSenderTest {
  private val bridge = FakeProfileBridge()
  private val sender = FileShuttleSender(bridge)

  private fun bytes(count: Int): ByteArray = ByteArray(count) { (it % 97).toByte() }

  @Test
  fun aFileIsAnnouncedSentAndOnlyThenWritten() =
    runTest {
      val file = bytes(FileShuttle.CHUNK_BYTES + 5)

      val result = sender.send("photo.jpg", file)

      assertTrue(result.isSuccess)
      assertEquals("/data/received/file", result.getOrNull())
      // Two pieces fit in one call, so the space's bridge activity is started once, not twice.
      assertEquals(
        listOf(
          "start:photo.jpg:${file.size}",
          "piece:0:${file.size}",
          "finish",
        ),
        bridge.shuttleSteps,
      )
    }

  @Test
  fun aRefusedPieceStopsTheTransferBeforeAnythingIsWritten() =
    runTest {
      bridge.shuttlePieceFailureAt = 0

      val result = sender.send("photo.jpg", bytes(FileShuttle.CHUNK_BYTES + 5))

      assertTrue(result.isFailure)
      assertTrue(bridge.shuttleSteps.none { it == "finish" })
      assertEquals(DomainError.Unexpected("PIECE_REFUSED"), (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun aBridgeThatNeverAnswersIsReportedAsUnreachable() =
    runTest {
      bridge.answers = false

      val result = sender.send("photo.jpg", bytes(10))

      assertTrue(result.isFailure)
      assertEquals(DomainError.BridgeUnreachable, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun aNameOrSizeTheSpaceWouldRefuseIsRefusedHereFirst() =
    runTest {
      assertTrue(sender.send("../escape.txt", bytes(10)).isFailure)
      assertTrue(sender.send("photo.jpg", ByteArray(0)).isFailure)
      assertTrue(sender.send("photo.jpg", ByteArray(FileShuttle.MAX_BYTES + 1)).isFailure)
      // None of those reached the bridge at all.
      assertTrue(bridge.shuttleSteps.isEmpty())
    }

  @Test
  fun aFileBiggerThanOneCallTravelsInAsManyCallsAsItNeeds() =
    runTest {
      // Five pieces with four to a call is two calls, the second carrying one piece.
      val file = bytes(FileShuttle.CHUNK_BYTES * 4 + 10)

      val result = sender.send("video.mp4", file)

      assertTrue(result.isSuccess)
      assertEquals(
        listOf(
          "start:video.mp4:${file.size}",
          "piece:0:${FileShuttle.CHUNK_BYTES * FileShuttle.PIECES_PER_CALL}",
          "piece:${FileShuttle.PIECES_PER_CALL}:10",
          "finish",
        ),
        bridge.shuttleSteps,
      )
    }

  @Test
  fun aStreamedFileIsSentInCallsOfFourPiecesAndNeverHeldWhole() =
    runTest {
      val file = bytes(FileShuttle.CHUNK_BYTES * 5 + 3)
      val all = FileShuttle.pieces(file)
      var offset = 0

      val result =
        sender.sendStreaming("video.mp4", file.size) { count ->
          // The sender asks for the next pieces in order, so the reader keeps its own position.
          val batch = all.drop(offset).take(count)
          offset += batch.size
          batch
        }

      assertTrue(result.isSuccess)
      assertEquals(
        listOf(
          "start:video.mp4:${file.size}",
          "piece:0:${FileShuttle.CHUNK_BYTES * FileShuttle.PIECES_PER_CALL}",
          "piece:${FileShuttle.PIECES_PER_CALL}:${FileShuttle.CHUNK_BYTES + 3}",
          "finish",
        ),
        bridge.shuttleSteps,
      )
    }

  @Test
  fun aStreamThatEndsEarlyStopsBeforeTheSpaceWritesAnything() =
    runTest {
      val result = sender.sendStreaming("video.mp4", FileShuttle.CHUNK_BYTES * 2) { emptyList() }

      assertTrue(result.isFailure)
      assertEquals(DomainError.Unexpected("SHORT_READ"), (result.exceptionOrNull() as DomainException).error)
      assertTrue(bridge.shuttleSteps.none { it == "finish" })
    }
}
