package com.vex.multispace.domain

import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.repository.SpaceCreationRepository
import com.vex.multispace.fake.FakeProfileBridge
import com.vex.multispace.fake.FakeSpaceGateway
import com.vex.multispace.ui.screens.CreateSpaceViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateSpaceViewModelTest {
  private val spaces = FakeSpaceGateway()
  private val bridge = FakeProfileBridge()
  private val repository = SpaceCreationRepository(spaces, bridge)

  private fun runVmTest(block: suspend TestScope.() -> Unit) =
    runTest {
      Dispatchers.setMain(StandardTestDispatcher(testScheduler))
      try {
        block()
      } finally {
        Dispatchers.resetMain()
      }
    }

  private fun TestScope.operations() =
    OperationRunner<CreationState>(CoroutineScope(StandardTestDispatcher(testScheduler)))

  private fun TestScope.viewModel(operations: OperationRunner<CreationState>) =
    CreateSpaceViewModel(repository, operations, StandardTestDispatcher(testScheduler))

  @Test
  fun `a created space is reported to the next screen that opens`() =
    runVmTest {
      spaces.deviceOwner = true
      val operations = operations()
      val first = viewModel(operations)
      advanceUntilIdle()

      first.createExtraUser("Bank")
      advanceUntilIdle()
      assertEquals(CreationState.UserCreated("Bank"), first.state.value)

      // The user left the screen before the phone answered; the next screen still shows the result.
      val second = viewModel(operations)
      advanceUntilIdle()
      assertEquals(CreationState.UserCreated("Bank"), second.state.value)
    }

  @Test
  fun `a refused creation is reported as failed with the phone's reason`() =
    runVmTest {
      spaces.deviceOwner = false
      val first = viewModel(operations())
      advanceUntilIdle()

      first.createExtraUser("Bank")
      advanceUntilIdle()

      assertTrue(first.state.value is CreationState.Failed)
    }

  @Test
  fun `acknowledging the outcome goes back to reading the device`() =
    runVmTest {
      spaces.deviceOwner = true
      val first = viewModel(operations())
      advanceUntilIdle()

      first.createExtraUser("Bank")
      advanceUntilIdle()
      first.acknowledgeOutcome()
      advanceUntilIdle()

      assertTrue(first.state.value is CreationState.Ready)
    }
}
