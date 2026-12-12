package com.vex.multispace.domain

import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.SelfCheckGateway
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SelfCheckId
import com.vex.multispace.domain.model.SelfCheckLine
import com.vex.multispace.domain.model.SelfCheckReport
import com.vex.multispace.domain.model.SelfCheckStatus
import com.vex.multispace.domain.model.waitingSelfCheckLines

/**
 * Runs the operations this app depends on, in the cheapest order, and reports what the phone did.
 *
 * It creates one extra space under a fixed name, checks that the phone lists it, removes it, and
 * checks that it is gone. It never touches the personal side's apps and never leaves a space
 * behind: the removal runs even when an earlier step failed.
 */
class SelfCheckRunner(
  private val gateway: SelfCheckGateway,
  private val testSpaceName: String = "MultiSpace check",
) {
  suspend fun run(onProgress: (List<SelfCheckLine>) -> Unit = {}): SelfCheckReport {
    // The same list the screen shows before the run, so the two cannot drift apart.
    val lines = waitingSelfCheckLines().associateBy { it.id }.toMutableMap()

    fun publish() = onProgress(snapshot(lines))

    if (!checkOwner(lines, ::publish)) return SelfCheckReport(snapshot(lines))
    if (!checkMultiUser(lines, ::publish)) return SelfCheckReport(snapshot(lines))

    val serial = createTestSpace(lines, ::publish) ?: return SelfCheckReport(snapshot(lines))
    try {
      checkListed(lines, serial, ::publish)
    } finally {
      removeTestSpace(lines, serial, ::publish)
    }
    checkGone(lines, serial, ::publish)
    checkProfile(lines, ::publish)
    checkLeftovers(lines, serial, ::publish)
    return SelfCheckReport(snapshot(lines))
  }

  private fun checkOwner(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    publish: () -> Unit,
  ): Boolean {
    val isOwner = gateway.isDeviceOwner()
    mark(lines, SelfCheckId.DEVICE_OWNER, if (isOwner) SelfCheckStatus.PASSED else SelfCheckStatus.FAILED)
    if (!isOwner) skipRest(lines, SelfCheckId.MULTI_USER)
    publish()
    return isOwner
  }

  private fun checkMultiUser(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    publish: () -> Unit,
  ): Boolean {
    val supported = gateway.supportsMultipleUsers()
    mark(lines, SelfCheckId.MULTI_USER, if (supported) SelfCheckStatus.PASSED else SelfCheckStatus.FAILED)
    if (!supported) skipRest(lines, SelfCheckId.CREATE_SPACE)
    publish()
    return supported
  }

  private suspend fun createTestSpace(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    publish: () -> Unit,
  ): Long? {
    val created = gateway.createTestSpace(testSpaceName)
    val serial = created.getOrNull()?.userSerial
    mark(
      lines,
      SelfCheckId.CREATE_SPACE,
      if (serial == null) SelfCheckStatus.FAILED else SelfCheckStatus.PASSED,
      created.exceptionOrNull()?.let(::reasonOf),
    )
    if (serial == null) skipRest(lines, SelfCheckId.SPACE_LISTED)
    publish()
    return serial
  }

  private suspend fun checkListed(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    serial: Long,
    publish: () -> Unit,
  ) {
    val listed = gateway.extraSpaceSerials()
    val present = listed.getOrNull()?.contains(serial) == true
    mark(
      lines,
      SelfCheckId.SPACE_LISTED,
      if (present) SelfCheckStatus.PASSED else SelfCheckStatus.FAILED,
      listed.exceptionOrNull()?.let(::reasonOf) ?: if (present) null else listed.getOrNull()?.let { "not in $it" },
    )
    publish()
  }

  private suspend fun removeTestSpace(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    serial: Long,
    publish: () -> Unit,
  ) {
    val removed = gateway.removeSpace(serial)
    mark(
      lines,
      SelfCheckId.REMOVE_SPACE,
      if (removed.isSuccess) SelfCheckStatus.PASSED else SelfCheckStatus.FAILED,
      removed.exceptionOrNull()?.let(::reasonOf),
    )
    publish()
  }

  private suspend fun checkGone(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    serial: Long,
    publish: () -> Unit,
  ) {
    val remaining = gateway.extraSpaceSerials()
    val stillThere = remaining.getOrNull()?.contains(serial) == true
    mark(
      lines,
      SelfCheckId.SPACE_GONE,
      if (stillThere) SelfCheckStatus.FAILED else SelfCheckStatus.PASSED,
      remaining.exceptionOrNull()?.let(::reasonOf),
    )
    publish()
  }

  private suspend fun checkProfile(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    publish: () -> Unit,
  ) {
    if (!gateway.hasManagedProfile()) {
      mark(lines, SelfCheckId.PROFILE_ANSWER, SelfCheckStatus.SKIPPED, "no managed profile on this phone")
      publish()
      return
    }
    val ping = gateway.pingProfile()
    val answered = ping is BridgeResult.Success && ping.value
    mark(
      lines,
      SelfCheckId.PROFILE_ANSWER,
      if (answered) SelfCheckStatus.PASSED else SelfCheckStatus.FAILED,
      when (ping) {
        is BridgeResult.Success -> if (ping.value) null else "the profile answered but reported failure"
        is BridgeResult.Unreachable -> "the copy inside the profile did not answer"
        is BridgeResult.Error -> ping.error.toString()
      },
    )
    publish()
  }

  private suspend fun checkLeftovers(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    serial: Long,
    publish: () -> Unit,
  ) {
    val remaining = gateway.extraSpaceSerials().getOrNull().orEmpty()
    val clean = !remaining.contains(serial)
    mark(
      lines,
      SelfCheckId.NO_LEFTOVERS,
      if (clean) SelfCheckStatus.PASSED else SelfCheckStatus.FAILED,
      if (clean) null else "the test space is still on the phone",
    )
    publish()
  }

  private fun mark(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    id: SelfCheckId,
    status: SelfCheckStatus,
    detail: String? = null,
  ) {
    lines[id] = SelfCheckLine(id, status, detail)
  }

  private fun skipRest(
    lines: MutableMap<SelfCheckId, SelfCheckLine>,
    from: SelfCheckId,
  ) {
    var skipping = false
    for (id in SelfCheckId.values()) {
      if (id == from) skipping = true
      if (skipping && lines[id]?.status == SelfCheckStatus.WAITING) {
        lines[id] = SelfCheckLine(id, SelfCheckStatus.SKIPPED)
      }
    }
  }

  private fun snapshot(lines: Map<SelfCheckId, SelfCheckLine>): List<SelfCheckLine> =
    SelfCheckId.values().map { lines.getValue(it) }

  private fun reasonOf(throwable: Throwable): String =
    (throwable as? DomainException)?.error?.toString() ?: throwable.message ?: throwable.javaClass.simpleName
}
