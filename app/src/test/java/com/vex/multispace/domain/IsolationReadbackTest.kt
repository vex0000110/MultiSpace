package com.vex.multispace.domain

import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.IsolationReadback
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the space reports back, turned into the switches the screen draws. */
class IsolationReadbackTest {
  @Test
  fun `names the space reports become the controls it has`() {
    val reported = setOf(IsolationControl.CONTACT_SEARCH.name, IsolationControl.CALLER_ID.name)
    assertEquals(
      setOf(IsolationControl.CONTACT_SEARCH, IsolationControl.CALLER_ID),
      IsolationReadback.controlsFrom(reported),
    )
  }

  @Test
  fun `a name this build does not know is ignored`() {
    val reported = setOf(IsolationControl.SCREEN_CAPTURE.name, "FUTURE_CONTROL")
    assertEquals(
      setOf(IsolationControl.SCREEN_CAPTURE),
      IsolationReadback.controlsFrom(reported),
    )
  }

  @Test
  fun `a space that reports nothing leaves every switch off`() {
    assertEquals(emptySet<IsolationControl>(), IsolationReadback.controlsFrom(emptySet()))
  }
}
