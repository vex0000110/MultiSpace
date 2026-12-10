package com.vex.multispace.domain

import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.repository.SpaceRepository
import com.vex.multispace.fake.FakePackageGateway
import com.vex.multispace.fake.FakeProfileBridge
import com.vex.multispace.fake.FakeSpaceGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceRepositoryTest {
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
      appCount = 2,
    )

  private val extra =
    SpaceItem(
      id = "user_11",
      userSerial = 11L,
      type = SpaceType.EXTRA_USER,
      name = "Bank",
      isActive = false,
      isPaused = false,
      appCount = null,
    )

  @Test
  fun `loadSpaces passes the gateway result through`() =
    runTest {
      spaces.spaces = listOf(managed, extra)
      assertEquals(Result.success(listOf(managed, extra)), repository.loadSpaces())
    }

  @Test
  fun `loadSpaces surfaces a gateway failure instead of an empty list`() =
    runTest {
      spaces.listFailure = DomainError.SecurityDenied
      val result = repository.loadSpaces()
      assertTrue(result.isFailure)
      assertEquals(DomainError.SecurityDenied, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `renaming a managed profile goes through the bridge and is saved`() =
    runTest {
      val result = repository.renameSpace(managed, "  Office  ")
      assertTrue(result.isSuccess)
      assertEquals("Office", bridge.renamedTo)
      assertEquals("Office", spaces.savedName)
    }

  @Test
  fun `renaming is refused for empty or too long names`() =
    runTest {
      val empty = repository.renameSpace(managed, "   ")
      assertTrue(empty.isFailure)
      assertEquals(DomainError.InvalidName("name"), (empty.exceptionOrNull() as DomainException).error)

      val long = repository.renameSpace(managed, "x".repeat(41))
      assertTrue(long.isFailure)
      assertNull(bridge.renamedTo)
    }

  @Test
  fun `renaming a managed profile fails when the bridge is silent`() =
    runTest {
      bridge.answers = false
      val result = repository.renameSpace(managed, "Office")
      assertTrue(result.isFailure)
      assertEquals(DomainError.BridgeUnreachable, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `renaming an extra space only changes the label`() =
    runTest {
      val result = repository.renameSpace(extra, "Bank 2")
      assertTrue(result.isSuccess)
      assertEquals("Bank 2", spaces.extraNames[11L])
      assertNull(bridge.renamedTo)
    }

  @Test
  fun `deleting a managed profile asks the profile owner to wipe`() =
    runTest {
      assertTrue(repository.deleteSpace(managed).isSuccess)
      assertEquals(1, bridge.wipeCalls)
      assertTrue(spaces.removedSerials.isEmpty())
    }

  @Test
  fun `deleting a managed profile surfaces a refused wipe`() =
    runTest {
      bridge.wipeResult = BridgeResult.Error(DomainError.SecurityDenied)
      val result = repository.deleteSpace(managed)
      assertTrue(result.isFailure)
      assertEquals(DomainError.SecurityDenied, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `deleting an extra space removes the user`() =
    runTest {
      assertTrue(repository.deleteSpace(extra).isSuccess)
      assertEquals(listOf(11L), spaces.removedSerials)
      assertEquals(0, bridge.wipeCalls)
    }

  @Test
  fun `switching is only allowed for extra spaces`() =
    runTest {
      val onExtra = repository.switchToSpace(extra)
      assertTrue(onExtra.isSuccess)
      assertEquals(listOf(11L), spaces.switchedSerials)

      val onProfile = repository.switchToSpace(managed)
      assertTrue(onProfile.isFailure)
      assertEquals(listOf(11L), spaces.switchedSerials)
    }

  @Test
  fun `pause reports the state the system actually holds`() =
    runTest {
      spaces.pausedResult = Result.success(true)
      assertEquals(Result.success(true), repository.setManagedProfilePaused(true))

      spaces.pausedResult = Result.failure(DomainException(DomainError.SecurityDenied))
      assertTrue(repository.setManagedProfilePaused(true).isFailure)
    }

  @Test
  fun `cloning into the managed profile asks the profile owner`() =
    runTest {
      val result = repository.cloneIntoProfile(managed, "com.example.mail")
      assertTrue(result.isSuccess)
      assertEquals(listOf("com.example.mail"), bridge.clonedPackages)
    }

  @Test
  fun `cloning into an extra space is refused before any device call`() =
    runTest {
      val result = repository.cloneIntoProfile(extra, "com.example.mail")
      assertTrue(result.isFailure)
      assertEquals(DomainError.CloneUnsupported, (result.exceptionOrNull() as DomainException).error)
      assertTrue(bridge.clonedPackages.isEmpty())
    }

  @Test
  fun `a clone the profile will not take is reported as unsupported`() =
    runTest {
      bridge.cloneResult = BridgeResult.Error(DomainError.CloneUnsupported)
      val result = repository.cloneIntoProfile(managed, "com.example.mail")
      assertTrue(result.isFailure)
      assertEquals(DomainError.CloneUnsupported, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `a clone fails when the profile does not answer`() =
    runTest {
      bridge.answers = false
      val result = repository.cloneIntoProfile(managed, "com.example.mail")
      assertTrue(result.isFailure)
      assertEquals(DomainError.BridgeUnreachable, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `google setup asks the profile owner and reports whether the store arrived`() =
    runTest {
      bridge.enableGoogleResult = BridgeResult.Success(true)
      assertEquals(Result.success(true), repository.setUpGoogle(managed))

      bridge.enableGoogleResult = BridgeResult.Success(false)
      assertEquals(Result.success(false), repository.setUpGoogle(managed))
    }

  @Test
  fun `google setup is refused for an extra space before any device call`() =
    runTest {
      val result = repository.setUpGoogle(extra)
      assertTrue(result.isFailure)
      assertEquals(DomainError.ProfileOnly, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `adding a google account opens the profile screen only for the profile`() =
    runTest {
      assertTrue(repository.openGoogleAccountSetup(managed).isSuccess)
      assertEquals(1, bridge.addAccountCalls)

      val onExtra = repository.openGoogleAccountSetup(extra)
      assertTrue(onExtra.isFailure)
      assertEquals(1, bridge.addAccountCalls)
    }

  @Test
  fun `a google setup that cannot reach the profile fails plainly`() =
    runTest {
      bridge.answers = false
      val result = repository.setUpGoogle(managed)
      assertTrue(result.isFailure)
      assertEquals(DomainError.BridgeUnreachable, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `pausing the personal apps fails when the app list cannot be read`() =
    runTest {
      packages.primaryAppsFailure = DomainError.SecurityDenied
      val result = repository.setPersonalAppsSuspended(true)
      assertTrue(result.isFailure)
      assertEquals(DomainError.SecurityDenied, (result.exceptionOrNull() as DomainException).error)
      // Nothing was suspended, so the phone was never asked to suspend an empty list.
      assertNull(spaces.lastSuspendFlag)
    }

  @Test
  fun `pausing the personal apps passes every listed app on`() =
    runTest {
      packages.primaryApps =
        listOf(
          SpaceApp("com.vex.multispace", "MultiSpace", false),
          SpaceApp("com.example.mail", "Mail", false),
        )
      assertEquals(Result.success(1), repository.setPersonalAppsSuspended(true))
      assertEquals(listOf("com.vex.multispace", "com.example.mail"), spaces.suspendedPackages)
      assertEquals(true, spaces.lastSuspendFlag)
    }

  @Test
  fun `primary app list never contains our own package`() =
    runTest {
      packages.primaryApps =
        listOf(
          SpaceApp("com.vex.multispace", "MultiSpace", false),
          SpaceApp("com.example.mail", "Mail", false),
        )
      val apps = repository.loadPrimaryApps("com.vex.multispace").getOrThrow()
      assertEquals(listOf("com.example.mail"), apps.map { it.packageName })
    }
}
