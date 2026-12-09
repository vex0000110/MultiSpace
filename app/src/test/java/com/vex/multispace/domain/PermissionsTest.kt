package com.vex.multispace.domain

import com.vex.multispace.domain.model.PermissionCatalog
import com.vex.multispace.domain.model.PermissionKind
import com.vex.multispace.domain.model.PermissionPolicy
import com.vex.multispace.domain.model.PermissionProbe
import com.vex.multispace.domain.model.PermissionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The permission state machine and the catalog behind the console. */
class PermissionsTest {
  private fun probe(
    granted: Boolean,
    asked: Boolean,
    canAsk: Boolean,
  ) = PermissionProbe(granted = granted, askedBefore = asked, canAskAgain = canAsk)

  @Test
  fun `a runtime permission starts as never asked`() {
    assertEquals(
      PermissionState.NEVER_ASKED,
      PermissionPolicy.state(PermissionKind.RUNTIME, probe(false, false, true)),
    )
  }

  @Test
  fun `a denial that android would still re-ask is a plain denial`() {
    assertEquals(
      PermissionState.DENIED,
      PermissionPolicy.state(PermissionKind.RUNTIME, probe(false, true, true)),
    )
  }

  @Test
  fun `a denial with no more dialogs is blocked`() {
    assertEquals(
      PermissionState.BLOCKED,
      PermissionPolicy.state(PermissionKind.RUNTIME, probe(false, true, false)),
    )
  }

  @Test
  fun `granted wins over everything else`() {
    for (kind in PermissionKind.entries) {
      assertEquals(
        kind.name,
        PermissionState.GRANTED,
        PermissionPolicy.state(kind, probe(true, true, false)),
      )
    }
  }

  @Test
  fun `special permissions are on or off, never blocked`() {
    assertEquals(
      PermissionState.DENIED,
      PermissionPolicy.state(PermissionKind.SPECIAL, probe(false, false, false)),
    )
    assertEquals(
      PermissionState.GRANTED,
      PermissionPolicy.state(PermissionKind.SPECIAL, probe(true, false, false)),
    )
  }

  @Test
  fun `adb only and impossible permissions are never grantable by a tap`() {
    for (kind in listOf(PermissionKind.ADB_ONLY, PermissionKind.IMPOSSIBLE)) {
      assertEquals(
        kind.name,
        PermissionState.NOT_GRANTABLE,
        PermissionPolicy.state(kind, probe(false, false, true)),
      )
      assertFalse(PermissionPolicy.canRequestWithDialog(kind))
    }
  }

  @Test
  fun `only runtime permissions get a system dialog`() {
    assertTrue(PermissionPolicy.canRequestWithDialog(PermissionKind.RUNTIME))
    assertFalse(PermissionPolicy.canRequestWithDialog(PermissionKind.SPECIAL))
  }

  @Test
  fun `sms and call log are declared as runtime permissions, on the user instruction`() {
    val all = PermissionCatalog.all("com.vex.multispace", 28)
    for (permission in listOf(
      "android.permission.READ_SMS",
      "android.permission.READ_CALL_LOG",
      "android.permission.WRITE_CALL_LOG",
    )) {
      val spec = all.firstOrNull { it.permission == permission }
      assertNotNull(permission, spec)
      assertEquals(permission, PermissionKind.RUNTIME, spec!!.kind)
    }
    // Nothing beyond what was asked for: no sending, no phone numbers.
    assertTrue(all.none { it.permission == "android.permission.SEND_SMS" })
    assertTrue(all.none { it.permission == "android.permission.READ_PHONE_NUMBERS" })
  }

  @Test
  fun `from android 10 sms and call log are shown as ungrantable, not as a tap`() {
    val all = PermissionCatalog.all("com.vex.multispace", 34)
    for (permission in listOf(
      "android.permission.READ_SMS",
      "android.permission.READ_CALL_LOG",
      "android.permission.WRITE_CALL_LOG",
    )) {
      val spec = all.firstOrNull { it.permission == permission }
      assertNotNull(permission, spec)
      assertEquals(permission, PermissionKind.IMPOSSIBLE, spec!!.kind)
      assertNull(spec.adbCommand)
      assertNotNull(permission, spec.note)
    }
  }

  @Test
  fun `the notification permission only appears where android has it`() {
    val old = PermissionCatalog.all("com.vex.multispace", 32).first { it.id == "notifications" }
    assertEquals(PermissionKind.IMPOSSIBLE, old.kind)
    val current = PermissionCatalog.all("com.vex.multispace", 33).first { it.id == "notifications" }
    assertEquals(PermissionKind.RUNTIME, current.kind)
  }

  @Test
  fun `every adb only permission carries the exact command for this package`() {
    val all = PermissionCatalog.all("com.vex.multispace", 34)
    val adb = all.filter { it.kind == PermissionKind.ADB_ONLY }
    assertTrue(adb.isNotEmpty())
    for (spec in adb) {
      val command = spec.adbCommand
      assertNotNull(spec.id, command)
      assertTrue(spec.id, command!!.startsWith("adb shell pm grant com.vex.multispace "))
      assertTrue(spec.id, command.endsWith(spec.permission))
      assertNotNull(spec.id, spec.note)
    }
  }

  @Test
  fun `impossible permissions carry no adb command, because adb cannot grant them`() {
    val impossible =
      PermissionCatalog
        .all("com.vex.multispace", 34)
        .filter { it.kind == PermissionKind.IMPOSSIBLE }
    assertTrue(impossible.isNotEmpty())
    for (spec in impossible) {
      assertNull(spec.id, spec.adbCommand)
      assertNotNull(spec.id, spec.note)
    }
  }

  @Test
  fun `ids are unique so every row is one permission`() {
    val ids = PermissionCatalog.all("com.vex.multispace", 34).map { it.id }
    assertEquals(ids.size, ids.distinct().size)
  }

  @Test
  fun `runtime entries are exactly the runtime kind and never repeat`() {
    val runtime = PermissionCatalog.runtime(28)
    // The notification permission does not exist before Android 13, so it is not grantable there.
    assertTrue(runtime.filter { it.id != "notifications" }.all { it.kind == PermissionKind.RUNTIME })
    assertEquals(runtime.size, runtime.map { it.permission }.distinct().size)
  }

  @Test
  fun `on a current version every declared runtime entry is listed once, and the ungrantable ones say why`() {
    val runtime = PermissionCatalog.runtime(34)
    assertEquals(runtime.size, runtime.map { it.permission }.distinct().size)
    val ungrantable = runtime.filter { it.kind == PermissionKind.IMPOSSIBLE }
    assertTrue(ungrantable.isNotEmpty())
    for (spec in ungrantable) {
      assertNotNull(spec.id, spec.note)
      assertNull(spec.id, spec.adbCommand)
    }
  }

  @Test
  fun `nothing claims to be used by a feature that does not exist yet`() {
    for (spec in PermissionCatalog.all("com.vex.multispace", 34)) {
      assertNull(spec.id, spec.usedByFeature)
    }
  }
}
