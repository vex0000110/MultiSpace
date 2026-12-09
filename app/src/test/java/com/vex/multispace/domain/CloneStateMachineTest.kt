package com.vex.multispace.domain

import com.vex.multispace.domain.model.CloneEvent
import com.vex.multispace.domain.model.CloneState
import com.vex.multispace.domain.model.CloneStateMachine
import com.vex.multispace.domain.model.DomainError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloneStateMachineTest {
  private val pkg = "com.example.mail"

  private fun reduce(
    state: CloneState,
    event: CloneEvent,
  ) = CloneStateMachine.reduce(state, event)

  @Test
  fun `a request moves to requesting`() {
    assertEquals(
      CloneState.Requesting(pkg),
      reduce(CloneState.Idle, CloneEvent.Requested(pkg)),
    )
  }

  @Test
  fun `accepted only follows a request for the same package`() {
    assertEquals(
      CloneState.WaitingForInstall(pkg),
      reduce(CloneState.Requesting(pkg), CloneEvent.Accepted(pkg)),
    )
    assertEquals(
      CloneState.Idle,
      reduce(CloneState.Idle, CloneEvent.Accepted(pkg)),
    )
    assertEquals(
      CloneState.Requesting("com.other"),
      reduce(CloneState.Requesting("com.other"), CloneEvent.Accepted(pkg)),
    )
  }

  @Test
  fun `an app that appears in the space is installed`() {
    assertEquals(
      CloneState.Installed(pkg),
      reduce(CloneState.WaitingForInstall(pkg), CloneEvent.Verified(pkg, installed = true)),
    )
  }

  @Test
  fun `an app that never appears is a timeout not a success`() {
    assertEquals(
      CloneState.Failed(pkg, DomainError.CloneTimedOut),
      reduce(CloneState.WaitingForInstall(pkg), CloneEvent.Verified(pkg, installed = false)),
    )
  }

  @Test
  fun `a verification for another package does not change this clone`() {
    assertEquals(
      CloneState.WaitingForInstall(pkg),
      reduce(CloneState.WaitingForInstall(pkg), CloneEvent.Verified("com.other", installed = true)),
    )
  }

  @Test
  fun `unsupported and failure are reported as themselves`() {
    assertEquals(
      CloneState.Unsupported(pkg),
      reduce(CloneState.Requesting(pkg), CloneEvent.Unsupported(pkg)),
    )
    assertEquals(
      CloneState.Failed(pkg, DomainError.BridgeUnreachable),
      reduce(CloneState.Requesting(pkg), CloneEvent.Failed(pkg, DomainError.BridgeUnreachable)),
    )
  }

  @Test
  fun `reset clears everything`() {
    assertEquals(CloneState.Idle, reduce(CloneState.Installed(pkg), CloneEvent.Reset))
    assertNull(CloneStateMachine.packageOf(CloneState.Idle))
    assertEquals(pkg, CloneStateMachine.packageOf(CloneState.Installed(pkg)))
  }
}
