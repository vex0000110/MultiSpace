package com.vex.multispace.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A file that arrives with a piece missing, a piece twice, or a piece of the wrong length would be
 * written into the space as a broken file that looks fine. These are the checks that stop it.
 */
class FileShuttleTest {
  private fun bytes(count: Int): ByteArray = ByteArray(count) { (it % 251).toByte() }

  @Test
  fun aFileTravelsInPiecesOfTheAgreedSize() {
    val file = bytes(FileShuttle.CHUNK_BYTES * 2 + 44)
    val pieces = FileShuttle.pieces(file)

    assertEquals(3, pieces.size)
    assertEquals(FileShuttle.CHUNK_BYTES, pieces[0].size)
    assertEquals(FileShuttle.CHUNK_BYTES, pieces[1].size)
    assertEquals(44, pieces[2].size)
  }

  @Test
  fun anEmptyFileHasNoPieces() {
    assertTrue(FileShuttle.pieces(ByteArray(0)).isEmpty())
    assertEquals(0, FileShuttle.pieceCount(0))
  }

  @Test
  fun thePiecesRebuildTheSameFileWhateverOrderTheyArriveIn() {
    val file = bytes(FileShuttle.CHUNK_BYTES + 1000)
    val pieces = FileShuttle.pieces(file)
    val receiver = FileShuttleReceiver(name = "photo.jpg", sizeBytes = file.size)

    assertNull(receiver.accept(1, pieces[1]))
    assertEquals(ShuttleResult.Incomplete, receiver.assemble())
    assertNull(receiver.accept(0, pieces[0]))

    val ready = receiver.assemble()
    assertTrue(ready is ShuttleResult.Ready)
    assertArrayEquals(file, (ready as ShuttleResult.Ready).bytes)
  }

  @Test
  fun theSamePieceTwiceIsRefused() {
    val file = bytes(10)
    val receiver = FileShuttleReceiver(name = "note.txt", sizeBytes = file.size)
    assertNull(receiver.accept(0, file))
    assertEquals(ShuttleRefusal.PIECE_DUPLICATE, receiver.accept(0, file))
  }

  @Test
  fun aPieceOutsideTheFileIsRefused() {
    val receiver = FileShuttleReceiver(name = "note.txt", sizeBytes = 10)
    assertEquals(ShuttleRefusal.PIECE_OUT_OF_RANGE, receiver.accept(1, bytes(10)))
    assertEquals(ShuttleRefusal.PIECE_OUT_OF_RANGE, receiver.accept(-1, bytes(10)))
  }

  @Test
  fun piecesThatDoNotAddUpAreNotAFile() {
    val receiver = FileShuttleReceiver(name = "note.txt", sizeBytes = 10)
    assertNull(receiver.accept(0, bytes(4)))
    assertEquals(ShuttleResult.WrongSize, receiver.assemble())
  }

  @Test
  fun anEmptyOrOversizedFileIsRefusedBeforeAnythingIsWritten() {
    assertEquals(
      ShuttleRefusal.EMPTY_FILE,
      FileShuttleReceiver(name = "note.txt", sizeBytes = 0).accept(0, bytes(1)),
    )
    assertEquals(
      ShuttleRefusal.TOO_BIG,
      FileShuttleReceiver(name = "note.txt", sizeBytes = FileShuttle.MAX_BYTES + 1).accept(0, bytes(1)),
    )
  }

  @Test
  fun aNameThatCouldLeaveTheSpacesOwnFolderIsRefused() {
    assertNull(FileShuttle.safeName("../escape.txt"))
    assertNull(FileShuttle.safeName("folder/name.txt"))
    assertNull(FileShuttle.safeName("folder\\name.txt"))
    assertNull(FileShuttle.safeName(".hidden"))
    assertNull(FileShuttle.safeName(""))
    assertNull(FileShuttle.safeName(null))
    assertNull(FileShuttle.safeName("a".repeat(FileShuttle.MAX_NAME_CHARS + 1)))

    assertEquals("photo.jpg", FileShuttle.safeName("photo.jpg"))
    assertEquals("صورة.jpg", FileShuttle.safeName("صورة.jpg"))
    assertEquals("my notes.txt", FileShuttle.safeName("  my notes.txt  "))
  }

  @Test
  fun aFileWithABadNameIsRefusedBeforeAPieceIsAccepted() {
    val receiver = FileShuttleReceiver(name = "../escape.txt", sizeBytes = 10)
    assertEquals(ShuttleRefusal.BAD_NAME, receiver.accept(0, bytes(10)))
  }
}
