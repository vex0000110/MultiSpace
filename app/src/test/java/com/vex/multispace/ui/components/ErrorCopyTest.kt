package com.vex.multispace.ui.components

import com.vex.multispace.R
import com.vex.multispace.domain.model.DomainError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The user asked that every blocking problem shows its real reason. These tests keep that true:
 * no failure may fall back to a generic sentence, and no two failures may read the same.
 */
class ErrorCopyTest {
  private val all: List<DomainError> =
    listOf(
      DomainError.BridgeUnreachable,
      DomainError.ProfilePaused,
      DomainError.DeviceOwnerRequired,
      DomainError.MaxUsersReached,
      DomainError.MultiUserDisabled,
      DomainError.SecurityDenied,
      DomainError.InvalidName("space"),
      DomainError.LaunchFailed("com.example.app"),
      DomainError.SystemAppCannotUninstall,
      DomainError.PlayStoreUnavailable,
      DomainError.UnsupportedOnThisAndroid,
      DomainError.CloneUnsupported,
      DomainError.CloneTimedOut,
      DomainError.CloneNotAffiliated,
      DomainError.ProfileOnly,
      DomainError.Unexpected("NO_USER_MANAGER"),
    )

  @Test
  fun everyErrorHasTitleBodyAndNextStep() {
    all.forEach { error ->
      val copy = errorCopyOf(error)
      assertTrue("$error has no title", copy.titleRes != 0)
      assertTrue("$error has no body", copy.bodyRes != 0)
      assertTrue("$error has no next step", copy.nextRes != 0)
    }
  }

  @Test
  fun noErrorUsesTheGenericSentence() {
    all.forEach { error ->
      val copy = errorCopyOf(error)
      assertNotEquals("$error fell back to the generic body", R.string.error_unexpected, copy.bodyRes)
      assertNotEquals("$error fell back to the unknown-step body", R.string.err_step_unknown, copy.bodyRes)
    }
  }

  @Test
  fun everyErrorReadsDifferently() {
    val titles = all.map { errorCopyOf(it).titleRes }.distinct()
    val bodies = all.map { errorCopyOf(it).bodyRes }.distinct()
    // The three clone failures share a title on purpose: the heading says the copy did not finish
    // and the body says which of the three things happened. So compare the pairs, and let the
    // titles repeat within that one family only.
    val pairs = all.map { errorCopyOf(it).let { c -> c.titleRes to c.bodyRes } }.distinct()
    assertEquals(pairs.size, all.size)
    assertTrue(titles.size >= all.size - 2)
    assertEquals(all.size, bodies.size)
  }

  @Test
  fun knownStepCodesGetTheirOwnReason() {
    val known =
      listOf(
        "NO_SETTINGS_SCREEN",
        "NO_USER_MANAGER",
        "NO_USER",
        "NO_DEVICE_POLICY",
        "NO_PROFILE",
        "NO_LAUNCHER_APPS",
        "LIST_APPS",
        "SUSPEND_APPS",
        "QUIET_MODE",
        "CREATE_USER",
        "SWITCH_USER",
        "SWITCH_REFUSED",
        "REMOVE_USER",
        "REMOVE_REFUSED",
        "SETUP_INSPECT",
        "LOAD_SPACES",
        "CRASH",
      )
    known.forEach { code ->
      val copy = errorCopyOf(DomainError.Unexpected(code))
      assertNotEquals("$code has no specific reason", R.string.err_step_unknown, copy.bodyRes)
      assertEquals(code, copy.detail)
    }
  }

  @Test
  fun unknownStepStillQuotesTheStepName() {
    val copy = errorCopyOf(DomainError.Unexpected("SOMETHING_NEW"))
    assertEquals(R.string.err_step_unknown, copy.bodyRes)
    assertEquals("SOMETHING_NEW", copy.detail)
  }

  @Test
  fun failuresThatCarryThePhoneReasonKeepIt() {
    assertEquals("com.example.app", errorCopyOf(DomainError.LaunchFailed("com.example.app")).detail)
    // The name field is named in the sentence itself, so it does not need a quoted detail line.
    assertNull(errorCopyOf(DomainError.InvalidName("space")).detail)
  }
}
