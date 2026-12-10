package com.vex.multispace.domain

import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.SelfCheckGateway
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SelfCheckId
import com.vex.multispace.domain.model.SelfCheckLine
import com.vex.multispace.domain.model.SelfCheckReport
import com.vex.multispace.domain.model.SelfCheckStatus
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckRunnerTest {
  private val serial = 7L

  private class FakePhone : SelfCheckGateway {
    var deviceOwner = true
    var multiUser = true
    var createFails = false
    var removeFails = false
    var hasProfile = true
    var profileAnswers = true
    val listed = mutableListOf<Long>()
    val removed = mutableListOf<Long>()

    override fun isDeviceOwner(): Boolean = deviceOwner

    override fun supportsMultipleUsers(): Boolean = multiUser

    override suspend fun createTestSpace(name: String): Result<SpaceItem> {
      if (createFails) return Result.failure(DomainException(DomainError.DeviceOwnerRequired))
      listed += 7L
      return Result.success(
        SpaceItem(
          id = "user_7",
          userSerial = 7L,
          type = SpaceType.EXTRA_USER,
          name = name,
          isActive = false,
          isPaused = false,
          appCount = null,
        ),
      )
    }

    override suspend fun extraSpaceSerials(): Result<List<Long>> = Result.success(listed.toList())

    override suspend fun removeSpace(userSerial: Long): Result<Unit> {
      if (removeFails) return Result.failure(DomainException(DomainError.SecurityDenied))
      removed += userSerial
      listed.remove(userSerial)
      return Result.success(Unit)
    }

    override fun hasManagedProfile(): Boolean = hasProfile

    override suspend fun pingProfile(): BridgeResult<Boolean> =
      if (profileAnswers) BridgeResult.Success(true) else BridgeResult.Unreachable
  }

  private fun statusOf(
    report: SelfCheckReport,
    id: SelfCheckId,
  ): SelfCheckStatus = report.lines.first { it.id == id }.status

  private suspend fun run(phone: FakePhone): SelfCheckReport = SelfCheckRunner(phone).run()

  @Test
  fun `a phone that behaves passes every step`() =
    runTest {
      val phone = FakePhone()
      val report = run(phone)
      assertTrue(report.lines.all { it.status == SelfCheckStatus.PASSED })
      assertEquals(listOf(serial), phone.removed)
      assertEquals(emptyList<Long>(), phone.listed)
    }

  @Test
  fun `without the device owner role the rest is skipped`() =
    runTest {
      val phone = FakePhone()
      phone.deviceOwner = false
      val report = run(phone)
      assertEquals(SelfCheckStatus.FAILED, statusOf(report, SelfCheckId.DEVICE_OWNER))
      assertEquals(SelfCheckStatus.SKIPPED, statusOf(report, SelfCheckId.CREATE_SPACE))
      assertEquals(SelfCheckStatus.SKIPPED, statusOf(report, SelfCheckId.NO_LEFTOVERS))
      assertEquals(emptyList<Long>(), phone.removed)
    }

  @Test
  fun `a create that fails removes nothing because nothing was created`() =
    runTest {
      val phone = FakePhone()
      phone.createFails = true
      val report = run(phone)
      assertEquals(SelfCheckStatus.FAILED, statusOf(report, SelfCheckId.CREATE_SPACE))
      assertEquals(SelfCheckStatus.SKIPPED, statusOf(report, SelfCheckId.SPACE_LISTED))
      assertEquals(emptyList<Long>(), phone.removed)
    }

  @Test
  fun `a removal that fails is reported and the space is still listed`() =
    runTest {
      val phone = FakePhone()
      phone.removeFails = true
      val report = run(phone)
      assertEquals(SelfCheckStatus.FAILED, statusOf(report, SelfCheckId.REMOVE_SPACE))
      assertEquals(SelfCheckStatus.FAILED, statusOf(report, SelfCheckId.SPACE_GONE))
      assertEquals(SelfCheckStatus.FAILED, statusOf(report, SelfCheckId.NO_LEFTOVERS))
      assertTrue(report.failed)
    }

  @Test
  fun `a phone without a managed profile skips the profile step`() =
    runTest {
      val phone = FakePhone()
      phone.hasProfile = false
      val report = run(phone)
      assertEquals(SelfCheckStatus.SKIPPED, statusOf(report, SelfCheckId.PROFILE_ANSWER))
      assertEquals(SelfCheckStatus.PASSED, statusOf(report, SelfCheckId.NO_LEFTOVERS))
    }

  @Test
  fun `the progress callback sees each step as it lands`() =
    runTest {
      val seen = mutableListOf<List<SelfCheckLine>>()
      SelfCheckRunner(FakePhone()).run { seen += it }
      assertTrue(seen.size >= 6)
      assertEquals(SelfCheckId.DEVICE_OWNER, seen.first().first().id)
    }
}
