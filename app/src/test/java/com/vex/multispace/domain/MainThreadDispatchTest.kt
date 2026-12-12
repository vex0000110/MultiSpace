package com.vex.multispace.domain

import com.vex.multispace.data.DiagnosticLog
import com.vex.multispace.domain.model.SpaceApp
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType
import com.vex.multispace.domain.repository.PermissionsRepository
import com.vex.multispace.domain.repository.SetupRepository
import com.vex.multispace.domain.repository.SpaceRepository
import com.vex.multispace.fake.FakePackageGateway
import com.vex.multispace.fake.FakePermissionGateway
import com.vex.multispace.fake.FakeProfileBridge
import com.vex.multispace.fake.FakeSetupGateway
import com.vex.multispace.fake.FakeSpaceGateway
import com.vex.multispace.ui.screens.LogsViewModel
import com.vex.multispace.ui.screens.PermissionsViewModel
import com.vex.multispace.ui.screens.SetupViewModel
import com.vex.multispace.ui.screens.SpaceDetailViewModel
import com.vex.multispace.ui.screens.SpacesViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.coroutines.CoroutineContext

/**
 * Proves the data layer is reached off the main thread.
 *
 * The view models are built with their production default dispatcher (Dispatchers.IO), while the
 * main dispatcher is replaced by a test dispatcher. If binder work ever runs on the main
 * dispatcher again, the recorded thread is the test thread and these tests fail.
 */
class MainThreadDispatchTest {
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

  @Before
  fun setUp() {
    Dispatchers.setMain(StandardTestDispatcher())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun awaitThreadName(read: () -> String?): String {
    val deadline = System.currentTimeMillis() + 5_000
    while (System.currentTimeMillis() < deadline) {
      read()?.let { return it }
      Thread.sleep(20)
    }
    throw AssertionError("data layer was never called")
  }

  @Test
  fun `loading spaces runs off the main thread`() {
    SpacesViewModel(repository)
    val thread = awaitThreadName { spaces.lastThreadName }
    assertTrue(thread, thread.startsWith("DefaultDispatcher-worker"))
  }

  @Test
  fun `loading apps runs off the main thread`() {
    packages.managedApps = listOf(SpaceApp("com.example.mail", "Mail", false))
    SpaceDetailViewModel(
      managed,
      repository,
      bridge,
      packages,
      OperationRunner(CoroutineScope(Dispatchers.IO)),
      OperationRunner(CoroutineScope(Dispatchers.IO)),
    )
    val thread = awaitThreadName { packages.lastThreadName }
    assertTrue(thread, thread.startsWith("DefaultDispatcher-worker"))
  }

  @Test
  fun `reading the device for the setup screen runs off the main thread`() {
    val setupGateway = FakeSetupGateway()
    SetupViewModel(SetupRepository(setupGateway))
    val thread = awaitThreadName { setupGateway.lastThreadName }
    assertTrue(thread, thread.startsWith("DefaultDispatcher-worker"))
  }

  @Test
  fun `reading the permission console runs off the main thread`() {
    val permissionGateway = FakePermissionGateway()
    PermissionsViewModel(PermissionsRepository(permissionGateway))
    val thread = awaitThreadName { permissionGateway.lastThreadName }
    assertTrue(thread, thread.startsWith("DefaultDispatcher-worker"))
  }

  @Test
  fun `reading the log runs off the main thread`() {
    val file = File.createTempFile("multispace-diagnostics", ".log")
    try {
      val log = DiagnosticLog(file)
      log.record("TEST", "written before the screen opened")
      val recorder = RecordingDispatcher(Dispatchers.IO)
      LogsViewModel(log, recorder)
      val thread = awaitThreadName { recorder.threadName }
      assertTrue(thread, thread.startsWith("DefaultDispatcher-worker"))
    } finally {
      file.delete()
    }
  }

  /** Records the thread a dispatcher really ran the work on. */
  private class RecordingDispatcher(
    private val delegate: CoroutineDispatcher,
  ) : CoroutineDispatcher() {
    @Volatile
    var threadName: String? = null

    override fun dispatch(
      context: CoroutineContext,
      block: Runnable,
    ) {
      delegate.dispatch(
        context,
        Runnable {
          threadName = Thread.currentThread().name
          block.run()
        },
      )
    }
  }
}
