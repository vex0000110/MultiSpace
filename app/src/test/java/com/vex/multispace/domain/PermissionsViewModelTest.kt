package com.vex.multispace.domain

import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.PermissionCatalog
import com.vex.multispace.domain.model.PermissionKind
import com.vex.multispace.domain.model.PermissionState
import com.vex.multispace.domain.repository.PermissionsRepository
import com.vex.multispace.fake.FakePermissionGateway
import com.vex.multispace.ui.screens.PermissionsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The console's behaviour: what it shows, what a denial does, and what a tap on Settings does. */
class PermissionsViewModelTest {
  private val gateway = FakePermissionGateway()
  private val repository = PermissionsRepository(gateway)

  @Before
  fun setUp() {
    Dispatchers.setMain(StandardTestDispatcher())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  /** Unconfined so the read this test triggers has already landed when the next line runs. */
  private fun viewModel() = PermissionsViewModel(repository, Dispatchers.Unconfined)

  private val notifications = "android.permission.POST_NOTIFICATIONS"
  private val contacts = "android.permission.READ_CONTACTS"

  @Test
  fun `everything starts unasked or not grantable, never granted`() {
    val vm = viewModel()
    val rows = vm.rows.value
    assertTrue(rows.isNotEmpty())
    assertEquals(
      PermissionState.NEVER_ASKED,
      rows.first { it.spec.permission == notifications }.state,
    )
    assertEquals(
      PermissionState.NOT_GRANTABLE,
      rows.first { it.spec.kind == PermissionKind.ADB_ONLY }.state,
    )
  }

  @Test
  fun `a granted permission shows as granted`() {
    gateway.granted.add(notifications)
    val vm = viewModel()
    assertEquals(
      PermissionState.GRANTED,
      vm.rows.value
        .first { it.spec.permission == notifications }
        .state,
    )
  }

  @Test
  fun `a denial is recorded and reported as denied`() {
    val vm = viewModel()
    vm.onRequestResult(notifications, granted = false)
    assertTrue(gateway.asked.contains(notifications))
    assertEquals(
      PermissionState.DENIED,
      vm.rows.value
        .first { it.spec.permission == notifications }
        .state,
    )
    val answer = vm.lastAnswer.value
    assertTrue(answer != null && !answer.granted && !answer.blocked)
  }

  @Test
  fun `a second denial that android will not repeat is reported as blocked`() {
    val vm = viewModel()
    vm.onRequestResult(notifications, granted = false)
    gateway.canAsk[notifications] = false
    vm.onRequestResult(notifications, granted = false)
    assertEquals(
      PermissionState.BLOCKED,
      vm.rows.value
        .first { it.spec.permission == notifications }
        .state,
    )
    assertTrue(vm.lastAnswer.value?.blocked == true)
  }

  @Test
  fun `a grant is reported as granted and clears the denial`() {
    val vm = viewModel()
    vm.onRequestResult(notifications, granted = false)
    gateway.granted.add(notifications)
    vm.onRequestResult(notifications, granted = true)
    assertEquals(
      PermissionState.GRANTED,
      vm.rows.value
        .first { it.spec.permission == notifications }
        .state,
    )
    assertTrue(vm.lastAnswer.value?.granted == true)
  }

  @Test
  fun `opening a settings screen is recorded and never marks the permission granted`() {
    val vm = viewModel()
    val overlay = vm.rows.value.first { it.spec.id == "overlay" }
    vm.openSpecial(overlay.spec)
    assertEquals(listOf("overlay"), gateway.openedSpecs)
    assertEquals(
      PermissionState.DENIED,
      vm.rows.value
        .first { it.spec.id == "overlay" }
        .state,
    )
  }

  @Test
  fun `returning from settings re-reads the real state`() {
    val vm = viewModel()
    gateway.specialOn.add("overlay")
    vm.onReturnedFromSettings()
    assertEquals(
      PermissionState.GRANTED,
      vm.rows.value
        .first { it.spec.id == "overlay" }
        .state,
    )
  }

  @Test
  fun `a settings screen that does not exist is reported, not swallowed`() {
    gateway.openFails = true
    val vm = viewModel()
    val overlay = vm.rows.value.first { it.spec.id == "overlay" }
    vm.openSpecial(overlay.spec)
    assertEquals(DomainError.Unexpected("NO_SETTINGS_SCREEN"), vm.error.value)
    vm.clearError()
    assertEquals(null, vm.error.value)
  }

  @Test
  fun `the console covers every group, including the impossible ones`() {
    val kinds =
      viewModel()
        .rows.value
        .map { it.spec.kind }
        .toSet()
    assertEquals(PermissionKind.entries.toSet(), kinds)
  }

  @Test
  fun `the declared set is what the manifest really has`() {
    // The fake declares two runtime permissions; the console must not invent others.
    val declared = gateway.declaredPermissions()
    assertTrue(declared.contains(notifications))
    assertFalse(declared.contains(contacts))
    val contactsRow = repository.load().first { it.spec.permission == contacts }
    assertEquals(PermissionState.NEVER_ASKED, contactsRow.state)
    assertFalse(repository.isDeclared(contactsRow.spec))
  }

  @Test
  fun `the catalog is built with the real package name`() {
    assertTrue(
      PermissionCatalog
        .adbOnly("com.other.app")
        .all { it.adbCommand!!.contains("com.other.app") },
    )
  }
}
