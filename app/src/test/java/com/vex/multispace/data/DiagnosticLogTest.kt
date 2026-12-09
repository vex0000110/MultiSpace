package com.vex.multispace.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The in-app log has to stay readable and bounded, and must survive being written to a lot. */
class DiagnosticLogTest {

  @get:Rule
  val tmp = TemporaryFolder()

  private fun log(): DiagnosticLog = DiagnosticLog(File(tmp.root, "diagnostics.log"))

  @Test
  fun entriesComeBackNewestFirst() {
    val log = log()
    log.record("error", "first")
    log.record("error", "second")
    val entries = log.entries()
    assertEquals(2, entries.size)
    assertEquals("second", entries[0].detail)
    assertEquals("first", entries[1].detail)
  }

  @Test
  fun theLogIsCapped() {
    val log = log()
    repeat(DiagnosticLog.MAX_ENTRIES + 50) { log.record("error", "entry $it") }
    assertEquals(DiagnosticLog.MAX_ENTRIES, log.entries().size)
    assertEquals("entry ${DiagnosticLog.MAX_ENTRIES + 49}", log.entries()[0].detail)
  }

  @Test
  fun detailsWithDoubleSpacesSurvive() {
    val log = log()
    log.record("CRASH", "IllegalStateException:  bad  state")
    assertEquals("IllegalStateException:  bad  state", log.entries()[0].detail)
  }

  @Test
  fun copyTextIsReadable() {
    val log = log()
    log.record("error", "Unexpected(code=NO_USER)")
    val text = log.asText()
    assertTrue(text.contains("error"))
    assertTrue(text.contains("Unexpected(code=NO_USER)"))
  }

  @Test
  fun clearEmptiesIt() {
    val log = log()
    log.record("error", "gone")
    log.clear()
    assertEquals(0, log.entries().size)
    assertTrue(log.asText().isEmpty())
  }

  @Test
  fun emptyLogReadsAsEmpty() {
    assertEquals(0, log().entries().size)
  }
}
