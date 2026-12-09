package com.vex.multispace

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The first real render of the app: launches the activity on an emulator, checks that the UI comes
 * up without crashing, walks into the screens reachable from the home screen, and saves a screenshot
 * of each so the result can be looked at instead of trusted.
 */
@RunWith(AndroidJUnit4::class)
class SmokeUiTest {

  @get:Rule
  val rule = createAndroidComposeRule<MainActivity>()

  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  @Test
  fun homeScreenRenders() {
    rule.waitForIdle()
    rule.onRoot().assertExists()
    capture("01-home")
  }

  @Test
  fun permissionsConsoleRenders() {
    rule.waitForIdle()
    val label = context.getString(R.string.perms_open)
    assertTrue("the permissions button is not on the home screen", open(label))
    capture("02-permissions")
  }

  @Test
  fun activityLogRenders() {
    rule.waitForIdle()
    val label = context.getString(R.string.log_open)
    assertTrue("the activity log button is not on the home screen", open(label))
    capture("03-activity-log")
  }

  private fun open(label: String): Boolean {
    val found = rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    if (found) {
      rule.onNodeWithText(label).performClick()
      rule.waitForIdle()
    }
    return found
  }

  private fun capture(name: String) {
    val dir = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
    FileOutputStream(File(dir, "$name.png")).use { out ->
      bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
    }
  }
}
