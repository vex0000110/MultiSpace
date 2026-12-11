package com.vex.multispace.domain

import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.SpaceAppEntry
import com.vex.multispace.fake.FakeSpaceConsoleGateway
import com.vex.multispace.ui.screens.SpaceConsoleViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Freezing is the one action in the console that can take an app away from the user, so what the
 * screen shows afterwards has to be what the phone did, not what was asked for.
 */
class SpaceConsoleViewModelTest {
  private val console = FakeSpaceConsoleGateway()

  private val chat = SpaceAppEntry(packageName = "com.example.chat", label = "Chat", frozen = false)

  private fun runVmTest(block: suspend TestScope.() -> Unit) =
    runTest {
      Dispatchers.setMain(StandardTestDispatcher(testScheduler))
      try {
        block()
      } finally {
        Dispatchers.resetMain()
      }
    }

  private fun TestScope.viewModel() = SpaceConsoleViewModel(console, StandardTestDispatcher(testScheduler))

  @Test
  fun freezingAnAppShowsItAsFrozen() =
    runVmTest {
      console.apps = listOf(chat)
      val vm = viewModel()
      advanceUntilIdle()
      val before =
        vm.state.value
          ?.apps
          .orEmpty()
      assertFalse(before.first().frozen)

      vm.setFrozen(chat.packageName, true)
      advanceUntilIdle()

      val after =
        vm.state.value
          ?.apps
          .orEmpty()
      assertTrue(after.first().frozen)
      assertEquals(listOf(chat.packageName to true), console.freezeCalls)
    }

  @Test
  fun aRefusedFreezeIsReportedAndTheAppStaysAsItWas() =
    runVmTest {
      console.apps = listOf(chat)
      console.freezeError = DomainError.SecurityDenied
      val vm = viewModel()
      advanceUntilIdle()

      vm.setFrozen(chat.packageName, true)
      advanceUntilIdle()

      assertEquals(DomainError.SecurityDenied, vm.error.value)
      val after =
        vm.state.value
          ?.apps
          .orEmpty()
      assertFalse(after.first().frozen)
    }

  @Test
  fun theConsoleLoadsTheAppsItWillOfferToFreeze() =
    runVmTest {
      console.apps =
        listOf(
          chat,
          SpaceAppEntry(packageName = "com.example.notes", label = "Notes", frozen = true),
        )
      val vm = viewModel()
      advanceUntilIdle()

      val apps =
        vm.state.value
          ?.apps
          .orEmpty()
      assertEquals(2, apps.size)
      assertEquals(1, apps.count { it.frozen })
    }

  @Test
  fun theConsoleListsWhatArrivedNewestFirstAsThePhoneReportedIt() =
    runVmTest {
      console.received = listOf("photo.jpg", "notes.txt")
      val vm = viewModel()
      advanceUntilIdle()

      assertEquals(listOf("photo.jpg", "notes.txt"), vm.state.value?.received)
    }
}
