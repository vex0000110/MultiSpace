package com.vex.multispace.domain

import com.vex.multispace.domain.model.SelfCheckId
import com.vex.multispace.domain.model.SelfCheckStatus
import com.vex.multispace.domain.model.waitingSelfCheckLines
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The screen shows these before anything runs, so the list has to be every step, in the order the
 * runner takes them, all waiting.
 */
class WaitingSelfCheckLinesTest {
  @Test
  fun everyStepIsListedInOrderAndWaiting() {
    val lines = waitingSelfCheckLines()

    assertEquals(SelfCheckId.entries, lines.map { it.id })
    assertEquals(List(lines.size) { SelfCheckStatus.WAITING }, lines.map { it.status })
    assertEquals(List(lines.size) { null }, lines.map { it.detail })
  }
}
