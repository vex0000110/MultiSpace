package com.vex.multispace.domain

import com.vex.multispace.domain.model.BlockReason
import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.repository.SpaceCreationRepository
import com.vex.multispace.fake.FakeProfileBridge
import com.vex.multispace.fake.FakeSpaceGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceCreationRepositoryTest {
  private val spaces = FakeSpaceGateway()
  private val bridge = FakeProfileBridge()
  private val repository = SpaceCreationRepository(spaces, bridge)

  @Test
  fun `check reports a ready device`() =
    runTest {
      assertEquals(
        CreationState.Ready(canProvisionProfile = true, canCreateUser = false),
        repository.check(),
      )
    }

  @Test
  fun `check reports a blocked device`() =
    runTest {
      spaces.environment = spaces.environment.copy(disallowAddManaged = true)
      assertEquals(CreationState.Blocked(BlockReason.POLICY_RESTRICTION), repository.check())
    }

  @Test
  fun `extra user creation needs the device owner`() =
    runTest {
      spaces.deviceOwner = false
      val result = repository.createExtraUser("Bank")
      assertTrue(result.isFailure)
      assertEquals(DomainError.DeviceOwnerRequired, (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `extra user creation validates the name before touching the device`() =
    runTest {
      spaces.deviceOwner = true
      val result = repository.createExtraUser("   ")
      assertTrue(result.isFailure)
      assertEquals(DomainError.InvalidName("name"), (result.exceptionOrNull() as DomainException).error)
    }

  @Test
  fun `extra user creation delegates when allowed`() =
    runTest {
      spaces.deviceOwner = true
      val result = repository.createExtraUser(" Bank ")
      assertTrue(result.isSuccess)
      assertEquals("Bank", result.getOrThrow().name)
    }
}
