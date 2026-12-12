package com.vex.multispace.domain

import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationRunnerTest {
  private fun TestScope.runner(onFinished: (String, OperationRecord<String>) -> Unit = { _, _ -> }) =
    OperationRunner<String>(CoroutineScope(StandardTestDispatcher(testScheduler)), onFinished)

  @Test
  fun `a finished operation keeps its end state`() =
    runTest {
      val runner = runner()
      runner.start("k", "working") { publish ->
        publish("half")
        "done"
      }
      advanceUntilIdle()
      assertEquals(OperationRecord("done", finished = true), runner.record("k"))
    }

  @Test
  fun `the first state is readable before the block runs`() =
    runTest {
      val runner = runner()
      runner.start("k", "working") { "done" }
      assertEquals(OperationRecord("working", finished = false), runner.record("k"))
      advanceUntilIdle()
      assertEquals(OperationRecord("done", finished = true), runner.record("k"))
    }

  @Test
  fun `an operation finishes even when the coroutine that started it is cancelled`() =
    runTest {
      val runner = runner()
      val screen =
        launch {
          runner.start("k", "working") { publish ->
            publish("half")
            "done"
          }
          awaitCancellation()
        }
      runCurrent()
      screen.cancel()
      advanceUntilIdle()
      assertEquals(OperationRecord("done", finished = true), runner.record("k"))
    }

  @Test
  fun `a second operation under the same key is refused while one is running`() =
    runTest {
      val runner = runner()
      assertTrue(runner.start("k", "working") { "done" })
      assertFalse(runner.start("k", "again") { "other" })
      advanceUntilIdle()
      assertEquals("done", runner.record("k")?.state)
    }

  @Test
  fun `a failure keeps the last state and the phone's error`() =
    runTest {
      val runner = runner()
      runner.start("k", "working") { publish ->
        publish("half")
        throw DomainException(DomainError.CloneTimedOut)
      }
      advanceUntilIdle()
      assertEquals(
        OperationRecord("half", finished = true, error = DomainError.CloneTimedOut),
        runner.record("k"),
      )
    }

  @Test
  fun `an unexpected throw is recorded as unexpected, with the key`() =
    runTest {
      val runner = runner()
      runner.start("k", "working") { throw IllegalStateException("boom") }
      advanceUntilIdle()
      assertEquals(DomainError.Unexpected("k"), runner.record("k")?.error)
      assertEquals("working", runner.record("k")?.state)
    }

  @Test
  fun `the end of an operation is reported once, not on every progress`() =
    runTest {
      var reported = 0
      val runner = runner { _, _ -> reported++ }
      runner.start("k", "working") { publish ->
        publish("a")
        publish("b")
        "done"
      }
      advanceUntilIdle()
      assertEquals(1, reported)
    }

  @Test
  fun `forgetting a record drops it`() =
    runTest {
      val runner = runner()
      runner.start("k", "working") { "done" }
      advanceUntilIdle()
      runner.forget("k")
      assertNull(runner.record("k"))
    }
}
