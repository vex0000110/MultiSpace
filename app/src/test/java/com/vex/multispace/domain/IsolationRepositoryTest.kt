package com.vex.multispace.domain

import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.IsolationControl
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.repository.SpaceRepository
import com.vex.multispace.fake.FakePackageGateway
import com.vex.multispace.fake.FakeProfileBridge
import com.vex.multispace.fake.FakeSpaceGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The isolation calls as the app makes them: what reaches the profile, and what is refused. */
class IsolationRepositoryTest {
  private val spaces = FakeSpaceGateway()
  private val packages = FakePackageGateway()
  private val bridge = FakeProfileBridge()
  private val repository = SpaceRepository(spaces, packages, bridge)

  private val managed =
    SpaceItem(
      id = "managed_profile",
      userSerial = 0L,
      type = SpaceType.MANAGED_PROFILE,
      name = "Work",
      isActive = true,
      isPaused = false,
      appCount = 1,
    )

  private val secondary =
    SpaceItem(
      id = "user_11",
      userSerial = 11L,
      type = SpaceType.EXTRA_USER,
      name = "Bank",
      isActive = true,
      isPaused = false,
      appCount = null,
    )

  @Test
  fun `isolation is applied inside the profile by name`() =
    runTest {
      val result = repository.applyIsolation(managed, IsolationControl.SCREEN_CAPTURE, true)
      assertTrue(result.isSuccess)
      assertEquals(listOf("SCREEN_CAPTURE" to true), bridge.isolationCalls)
    }

  @Test
  fun `turning a control off is passed through as off`() =
    runTest {
      repository.applyIsolation(managed, IsolationControl.CONTACT_SEARCH, false)
      assertEquals(listOf("CONTACT_SEARCH" to false), bridge.isolationCalls)
    }

  @Test
  fun `a secondary user space never gets a profile owner call`() =
    runTest {
      val result = repository.applyIsolation(secondary, IsolationControl.SCREEN_CAPTURE, true)
      val error = (result.exceptionOrNull() as DomainException).error
      assertEquals(DomainError.ProfileOnly, error)
      assertTrue(bridge.isolationCalls.isEmpty())
    }

  @Test
  fun `an unreachable profile reports the bridge failure`() =
    runTest {
      bridge.answers = false
      val result = repository.applyIsolation(managed, IsolationControl.SCREEN_CAPTURE, true)
      assertEquals(
        DomainError.BridgeUnreachable,
        (result.exceptionOrNull() as DomainException).error,
      )
    }

  @Test
  fun `space time zone goes to the profile only`() =
    runTest {
      assertTrue(repository.setSpaceTimeZone(managed, "Africa/Cairo").isSuccess)
      val refused = repository.setSpaceTimeZone(secondary, "Africa/Cairo")
      assertEquals(
        DomainError.ProfileOnly,
        (refused.exceptionOrNull() as DomainException).error,
      )
    }

  @Test
  fun `space time zone failure is surfaced`() =
    runTest {
      bridge.timeZoneResult = BridgeResult.Error(DomainError.UnsupportedOnThisAndroid)
      val result = repository.setSpaceTimeZone(managed, "Africa/Cairo")
      assertEquals(DomainError.UnsupportedOnThisAndroid, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `space home goes to the profile only`() =
    runTest {
      assertTrue(repository.setSpaceHome(managed).isSuccess)
      val refused = repository.setSpaceHome(secondary)
      assertEquals(DomainError.ProfileOnly, (refused.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `suspending personal apps sends every personal package`() =
    runTest {
      packages.primaryApps =
        listOf(
          SpaceApp("com.example.mail", "Mail", false),
          SpaceApp("com.example.chat", "Chat", false),
        )
      val result = repository.setPersonalAppsSuspended(true)
      assertEquals(1, result.getOrNull())
      assertEquals(listOf("com.example.mail", "com.example.chat"), spaces.suspendedPackages)
      assertEquals(true, spaces.lastSuspendFlag)
    }

  @Test
  fun `resuming personal apps uses the same list`() =
    runTest {
      packages.primaryApps = listOf(SpaceApp("com.example.mail", "Mail", false))
      repository.setPersonalAppsSuspended(false)
      assertEquals(false, spaces.lastSuspendFlag)
    }
}
