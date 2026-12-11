package com.vex.multispace

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vex.multispace.data.LogEntry
import com.vex.multispace.domain.model.SelfCheckId
import com.vex.multispace.domain.model.SelfCheckLine
import com.vex.multispace.domain.model.SelfCheckStatus
import com.vex.multispace.ui.screens.LogsScreen
import com.vex.multispace.ui.screens.SelfCheckScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What a screen reader actually gets from the two screens that are read, not tapped. Each test
 * renders the real screen and reads the node's own text list, so "one node" is checked as a fact
 * about the tree rather than assumed from the code.
 */
@RunWith(AndroidJUnit4::class)
class A11ySemanticsTest {
  @get:Rule
  val rule = createComposeRule()

  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  /** A step and its result are one node, and the step's name is read before its outcome. */
  @Test
  fun aStepAndItsResultAreOneNode() {
    val title = context.getString(R.string.self_check_step_create_space)
    val passed = context.getString(R.string.self_check_status_passed)
    rule.setContent {
      SelfCheckScreen(
        lines = listOf(SelfCheckLine(SelfCheckId.CREATE_SPACE, SelfCheckStatus.PASSED)),
        running = false,
        report = null,
        onRun = {},
        onShare = {},
        onBack = {},
      )
    }
    val spoken = spokenTexts(rule.onNodeWithText(title))
    assertTrue("the step is not a single node with its result: $spoken", spoken.size >= 2)
    assertTrue("the result is not in the step's own node: $spoken", spoken[1].contains(passed))
  }

  /** Time, tag and message are one node, so an entry is one swipe and is read in that order. */
  @Test
  fun aLogEntryIsOneNode() {
    val entry = LogEntry(time = "10:00:00", tag = "CLONE", detail = "clone failed")
    rule.setContent {
      LogsScreen(
        entries = listOf(entry),
        onRefresh = {},
        onClear = {},
        onCopy = { "" },
        onShare = { "" },
        onBack = {},
      )
    }
    val spoken = spokenTexts(rule.onNodeWithText(entry.detail))
    assertTrue("time and message are not in one node: $spoken", spoken.size >= 2)
    assertTrue("the time is not read first: $spoken", spoken[0].contains(entry.time))
    assertTrue("the tag is not read with the time: $spoken", spoken[0].contains(entry.tag))
    assertTrue("the message is missing from the entry: $spoken", spoken[1].contains(entry.detail))
  }

  /** What the screen reader would say for this node, in order. */
  private fun spokenTexts(node: SemanticsNodeInteraction): List<String> {
    val config = node.fetchSemanticsNode().config
    if (!config.contains(SemanticsProperties.Text)) return emptyList()
    return config[SemanticsProperties.Text].map { it.text }
  }
}
