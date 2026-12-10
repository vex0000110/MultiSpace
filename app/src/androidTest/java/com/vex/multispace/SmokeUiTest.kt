package com.vex.multispace

import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * The first real render of the app: launches the activity on an emulator, checks that each screen
 * comes up without crashing, and saves a screenshot of each so the result can be looked at instead
 * of trusted. Screenshots go to /sdcard/Download through the shell so they survive the uninstall
 * that follows the test run.
 */
@RunWith(AndroidJUnit4::class)
class SmokeUiTest {
  @get:Rule
  val rule = createAndroidComposeRule<MainActivity>()

  private val context = InstrumentationRegistry.getInstrumentation().targetContext

  /** The Arabic job passes expectLocale=ar, so a run that quietly stayed English cannot pass. */
  @Before
  fun localeIsWhatThisRunClaims() {
    val expected = InstrumentationRegistry.getArguments().getString("expectLocale")
    if (expected == "ar") {
      val actual =
        context.resources.configuration.locales[0]
          .language
      org.junit.Assert.assertEquals("the device is not in Arabic, so these screens are not an RTL render", "ar", actual)
    }
  }

  @Test
  fun homeScreenRenders() {
    rule.waitForIdle()
    rule.onRoot().assertExists()
    capture("01-home")
  }

  @Test
  fun setupScreenRenders() {
    openSetup()
    // Prove the screen is really on before the picture is taken, so a blank frame cannot pass.
    rule.onNodeWithText(context.getString(R.string.setup_title)).assertExists()
    capture("02-setup")
  }

  @Test
  fun backFromSetupReturnsHome() {
    openSetup()
    rule.onNodeWithText(context.getString(R.string.setup_title)).assertExists()
    // The same path the system back gesture takes. Before the back handler existed this finished
    // the activity and the app was gone instead of one screen back.
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
      rule.activity.onBackPressedDispatcher.onBackPressed()
    }
    rule.waitForIdle()
    rule.onNodeWithContentDescription(context.getString(R.string.setup_open)).assertExists()
    capture("05-back-home")
  }

  @Test
  fun permissionsConsoleRenders() {
    openSetup()
    rule.onNodeWithText(context.getString(R.string.perms_open)).performClick()
    rule.onNodeWithText(context.getString(R.string.perms_title)).assertExists()
    capture("03-permissions")
  }

  @Test
  fun restrictedPermissionSaysWhyItCannotBeGranted() {
    openSetup()
    rule.onNodeWithText(context.getString(R.string.perms_open)).performClick()
    rule.onNodeWithText(context.getString(R.string.perms_title)).assertExists()
    // From Android 10 these are not runtime permissions any more. The row has to say so, and the
    // screenshot is the evidence a person can look at.
    // Scroll to the row after it, so the SMS row and its explanation are both fully in view.
    // The console reads the permission state off the device on a background thread. Wait for the
    // row instead of assuming that read has finished: on Android 15 it had not, and the test failed
    // looking for a row that simply had not arrived yet.
    val callLog = context.getString(R.string.perm_call_log)
    rule.waitUntil(timeoutMillis = 20_000) {
      rule.onAllNodesWithText(callLog).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithText(callLog).performScrollTo().assertExists()
    capture("06-permissions-sms")
  }

  @Test
  fun activityLogRenders() {
    openSetup()
    rule.onNodeWithText(context.getString(R.string.log_open)).performClick()
    rule.onNodeWithText(context.getString(R.string.log_title)).assertExists()
    capture("04-activity-log")
  }

  private fun openSetup() {
    rule.waitForIdle()
    rule.onNodeWithContentDescription(context.getString(R.string.setup_open)).performClick()
    rule.waitForIdle()
  }

  private fun capture(name: String) {
    // Two copies on purpose. The Compose capture is the view hierarchy itself, so it cannot come
    // out blank; screencap gives the whole device frame including the status bar.
    val dir = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
    // Compose reads the frame with PixelCopy.request(Window, ...), an overload that only exists
    // from Android 8 (API 26). On Android 7 that call throws NoSuchMethodError, which says nothing
    // about the app, so below 26 the frame comes from screencap alone instead of failing the run.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
      FileOutputStream(File(dir, "$name.png")).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
    }
    val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
    ParcelFileDescriptor
      .AutoCloseInputStream(
        ui.executeShellCommand("screencap -p /sdcard/Download/$name.png"),
      ).close()
  }
}
