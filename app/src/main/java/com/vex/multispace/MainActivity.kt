package com.vex.multispace

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vex.multispace.admin.ProfilePostProvisioner
import com.vex.multispace.admin.ProvisioningIntents
import com.vex.multispace.data.SpaceShortcuts
import com.vex.multispace.di.AppContainer
import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceRole
import com.vex.multispace.domain.model.UiState
import com.vex.multispace.ui.VmFactory
import com.vex.multispace.ui.components.errorCopyOf
import com.vex.multispace.ui.screens.CreateSpaceScreen
import com.vex.multispace.ui.screens.CreateSpaceViewModel
import com.vex.multispace.ui.screens.IsolationScreen
import com.vex.multispace.ui.screens.LimitsScreen
import com.vex.multispace.ui.screens.LogsScreen
import com.vex.multispace.ui.screens.LogsViewModel
import com.vex.multispace.ui.screens.PermissionsScreen
import com.vex.multispace.ui.screens.PermissionsViewModel
import com.vex.multispace.ui.screens.SelfCheckScreen
import com.vex.multispace.ui.screens.SelfCheckViewModel
import com.vex.multispace.ui.screens.SetupActions
import com.vex.multispace.ui.screens.SetupScreen
import com.vex.multispace.ui.screens.SetupViewModel
import com.vex.multispace.ui.screens.SpaceConsoleScreen
import com.vex.multispace.ui.screens.SpaceConsoleViewModel
import com.vex.multispace.ui.screens.SpaceDetailActions
import com.vex.multispace.ui.screens.SpaceDetailScreen
import com.vex.multispace.ui.screens.SpaceDetailViewModel
import com.vex.multispace.ui.screens.SpacesScreen
import com.vex.multispace.ui.screens.SpacesViewModel
import com.vex.multispace.ui.theme.MultiSpaceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
  private lateinit var container: AppContainer

  /** Shortcut work outlives the tap that started it, and dies with the screen that owns it. */
  private val scope = MainScope()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Android 15 draws every app edge to edge whether it asks or not. Asking makes the app set the
    // system bar icons for its own light theme, so the clock and battery stay readable instead of
    // white on the app's near-white background.
    enableEdgeToEdge()
    container = AppContainer(this)
    container.activityHost.attach(this)
    // The primary copy must never answer a bridge call or offer itself as a launcher.
    ProfilePostProvisioner.ensurePersonalCopyHasNoSpaceEntryPoints(this)

    recordCrashes()
    openSpaceAppFromShortcut(intent)
    publishSpaceShortcuts()

    setContent {
      MultiSpaceTheme {
        // The same APK runs twice on a phone with a space. Inside a space it is the profile owner
        // of that space and shows that space's console; on the personal side it manages spaces.
        if (container.spaceRole == SpaceRole.SPACE) {
          SpaceConsole(container)
        } else {
          MultiSpaceApp(container)
        }
      }
    }
  }

  /** A shortcut started this activity again while it was already open. */
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    openSpaceAppFromShortcut(intent)
  }

  /**
   * A launcher shortcut names the app it wants opened inside the space. Only the copy running in
   * there can start an activity there, so the request goes over the bridge; a refusal is said out
   * loud and written to the log, instead of leaving a tap that did nothing.
   */
  private fun openSpaceAppFromShortcut(intent: Intent?) {
    val packageName = intent?.getStringExtra(SpaceShortcuts.EXTRA_OPEN_IN_SPACE) ?: return
    if (container.spaceRole == SpaceRole.SPACE) return
    scope.launch {
      // The bridge answers asynchronously, but the call is made off the main thread anyway: this
      // runs while the activity is starting, and nothing here belongs on that thread.
      val outcome = withContext(Dispatchers.IO) { container.spaceRepository.openInProfile(packageName) }
      // Back on the main thread before anything is shown: a Toast needs a looper.
      outcome.onFailure { throwable ->
        val error = (throwable as? DomainException)?.error ?: DomainError.Unexpected("OPEN_FROM_SHORTCUT")
        container.diagnosticLog.record("SHORTCUT", "open $packageName in the space failed: $error")
        Toast.makeText(this@MainActivity, getString(errorCopyOf(error).bodyRes), Toast.LENGTH_LONG).show()
      }
    }
  }

  /** Keeps the launcher's shortcuts matching what the space holds, so none of them is stale. */
  private fun publishSpaceShortcuts() {
    if (container.spaceRole == SpaceRole.SPACE) return
    scope.launch { container.spaceShortcuts.publish() }
  }

  /** A crash is written to the in-app log first, so the user can read and send the reason. */
  private fun recordCrashes() {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      // The stack trace, not just the message: "IllegalStateException: no message" on its own says
      // nothing about where it happened, and this is the only evidence a crash on his phone leaves.
      val trace = android.util.Log.getStackTraceString(throwable)
      val bounded = trace.take(MAX_CRASH_CHARS)
      container.diagnosticLog.record(
        "CRASH",
        "${throwable.javaClass.simpleName}: ${throwable.message ?: "no message"} $bounded",
      )
      previous?.uncaughtException(thread, throwable)
    }
  }

  override fun onDestroy() {
    if (::container.isInitialized) container.activityHost.detach(this)
    scope.cancel()
    super.onDestroy()
  }
}

/** A crash handler writes to disk before the process dies; it must not write without a bound. */
private const val MAX_CRASH_CHARS = 4000

/**
 * The screen the copy inside a space shows. It reports that space's own state and offers the two
 * steps only the inside can take: bring the store in, and become the space's home screen.
 */
@Composable
private fun SpaceConsole(container: AppContainer) {
  val factory = remember(container) { VmFactory { SpaceConsoleViewModel(container.spaceConsole) } }
  val consoleVm: SpaceConsoleViewModel = viewModel(key = "space_console", factory = factory)
  val consoleState by consoleVm.state.collectAsStateWithLifecycle()
  val consoleBusy by consoleVm.busy.collectAsStateWithLifecycle()
  val consoleError by consoleVm.error.collectAsStateWithLifecycle()
  RecordError(container.diagnosticLog, consoleError)

  SpaceConsoleScreen(
    state = consoleState,
    busy = consoleBusy,
    error = consoleError,
    onUseSpaceHome = { consoleVm.useSpaceHome() },
    onBringIn = consoleVm::bringIn,
    onSetFrozen = consoleVm::setFrozen,
    onRefresh = { consoleVm.refresh() },
    onDismissError = { consoleVm.clearError() },
  )
}

private const val ROUTE_SPACES = "spaces"
private const val ROUTE_CREATE = "create"
private const val ROUTE_DETAIL = "detail"
private const val ROUTE_LIMITS = "limits"
private const val ROUTE_ISOLATION = "isolation"
private const val ROUTE_SETUP = "setup"
private const val ROUTE_PERMISSIONS = "permissions"
private const val ROUTE_LOGS = "logs"
private const val ROUTE_SELF_CHECK = "self_check"

/** The screen system back returns to, matching the on-screen back arrow on every screen. */
private fun parentRoute(route: String): String =
  when (route) {
    ROUTE_PERMISSIONS, ROUTE_LOGS, ROUTE_SELF_CHECK -> ROUTE_SETUP
    // The isolation screen's own back arrow returns to the space it belongs to.
    ROUTE_ISOLATION -> ROUTE_DETAIL
    else -> ROUTE_SPACES
  }

@Composable
private fun MultiSpaceApp(container: AppContainer) {
  val context = LocalContext.current

  val spacesFactory = remember(container) { VmFactory { SpacesViewModel(container.spaceRepository) } }
  val spacesVm: SpacesViewModel = viewModel(factory = spacesFactory)
  val spacesState by spacesVm.state.collectAsStateWithLifecycle()
  val spacesError by spacesVm.error.collectAsStateWithLifecycle()
  RecordError(container.diagnosticLog, spacesError)

  FollowThePhone(spacesVm)

  var route by rememberSaveable { mutableStateOf(ROUTE_SPACES) }
  var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
  var spaceName by rememberSaveable { mutableStateOf("") }

  val selectedSpace = (spacesState as? UiState.Success)?.data?.firstOrNull { it.id == selectedId }

  LaunchedEffect(route, selectedSpace) {
    if (route == ROUTE_DETAIL && selectedSpace == null) {
      route = ROUTE_SPACES
      spacesVm.refresh()
    }
  }

  // System back follows the same route the on-screen back arrow takes, instead of closing the
  // app. The manifest opts into predictive back, so the gesture is animated rather than a kill.
  BackHandler(enabled = route != ROUTE_SPACES) {
    val parent = parentRoute(route)
    if (parent == ROUTE_SPACES) {
      selectedId = null
      spacesVm.refresh()
    }
    route = parent
  }

  when (route) {
    ROUTE_CREATE -> {
      val factory =
        remember(container) {
          VmFactory {
            CreateSpaceViewModel(container.spaceCreationRepository, container.createSpaceOperations)
          }
        }
      val createVm: CreateSpaceViewModel = viewModel(factory = factory)
      val createState by createVm.state.collectAsStateWithLifecycle()
      val createError by createVm.error.collectAsStateWithLifecycle()
      RecordError(container.diagnosticLog, createError)

      // Provisioning hands control back here: re-read the device instead of assuming success.
      val provisionLauncher =
        rememberLauncherForActivityResult(
          ActivityResultContracts.StartActivityForResult(),
        ) {
          createVm.check()
          spacesVm.refresh()
        }

      CreateSpaceScreen(
        state = createState,
        error = createError,
        spaceName = spaceName,
        onSpaceNameChange = { spaceName = it },
        onProvisionProfile = {
          runCatching { provisionLauncher.launch(ProvisioningIntents.managedProfile(context)) }
        },
        onCreateUser = { createVm.createExtraUser(spaceName) },
        onRetry = {
          createVm.clearError()
          createVm.check()
        },
        onBack = {
          createVm.clearError()
          createVm.acknowledgeOutcome()
          route = ROUTE_SPACES
          spacesVm.refresh()
        },
      )
    }

    ROUTE_LIMITS -> LimitsScreen(onBack = { route = ROUTE_SPACES })

    ROUTE_LOGS -> {
      val factory = remember { VmFactory { LogsViewModel(container.diagnosticLog) } }
      val logsVm: LogsViewModel = viewModel(key = "logs", factory = factory)
      val entries by logsVm.entries.collectAsStateWithLifecycle()
      LogsScreen(
        entries = entries,
        onRefresh = { logsVm.refresh() },
        onClear = { logsVm.clear() },
        onCopy = { logsVm.asText() },
        onShare = { logsVm.asText() },
        onBack = { route = ROUTE_SETUP },
      )
    }

    ROUTE_PERMISSIONS -> {
      val factory =
        remember {
          VmFactory { PermissionsViewModel(container.permissionsRepository) }
        }
      val permsVm: PermissionsViewModel = viewModel(key = "permissions", factory = factory)
      val rows by permsVm.rows.collectAsStateWithLifecycle()
      val permsLoaded by permsVm.loaded.collectAsStateWithLifecycle()
      val answer by permsVm.lastAnswer.collectAsStateWithLifecycle()
      val permsError by permsVm.error.collectAsStateWithLifecycle()
      RecordError(container.diagnosticLog, permsError)

      var pendingPermission by remember { mutableStateOf<String?>(null) }
      val permissionLauncher =
        rememberLauncherForActivityResult(
          ActivityResultContracts.RequestPermission(),
        ) { granted ->
          val asked = pendingPermission
          pendingPermission = null
          if (asked != null) permsVm.onRequestResult(asked, granted)
        }

      // Coming back from a Settings screen must re-read the state; nothing is assumed.
      val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
      DisposableEffect(lifecycleOwner) {
        val observer =
          androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) permsVm.onReturnedFromSettings()
          }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
      }

      PermissionsScreen(
        rows = rows,
        loading = !permsLoaded,
        answer = answer,
        error = permsError,
        onRequest = { spec ->
          pendingPermission = spec.permission
          permissionLauncher.launch(spec.permission)
        },
        onOpenSettings = { spec -> permsVm.openSpecial(spec) },
        onDismissAnswer = { permsVm.clearAnswer() },
        onDismissError = { permsVm.clearError() },
        onBack = { route = ROUTE_SETUP },
      )
    }

    ROUTE_SETUP -> {
      val factory =
        remember {
          VmFactory { SetupViewModel(container.setupRepository) }
        }
      val setupVm: SetupViewModel = viewModel(key = "setup", factory = factory)
      val setup by setupVm.setup.collectAsStateWithLifecycle()
      val verdicts by setupVm.verdicts.collectAsStateWithLifecycle()
      val apkUrl by setupVm.apkUrl.collectAsStateWithLifecycle()
      val qrPayload by setupVm.qrPayload.collectAsStateWithLifecycle()
      val setupError by setupVm.error.collectAsStateWithLifecycle()
      RecordError(container.diagnosticLog, setupError)

      SetupScreen(
        setup = setup,
        verdicts = verdicts,
        adbCommand = if (setup == null) null else setupVm.adbCommand(),
        apkUrl = apkUrl,
        qrPayload = qrPayload,
        error = setupError,
        actions =
          SetupActions(
            onApkUrlChange = { setupVm.setApkUrl(it) },
            onRefresh = { setupVm.refresh() },
            onDismissError = { setupVm.clearError() },
            onOpenPermissions = { route = ROUTE_PERMISSIONS },
            onOpenLogs = { route = ROUTE_LOGS },
            onOpenSelfCheck = { route = ROUTE_SELF_CHECK },
            onBack = { route = ROUTE_SPACES },
          ),
      )
    }

    ROUTE_SELF_CHECK -> {
      val factory = remember(container) { VmFactory { SelfCheckViewModel(container.selfCheckRunner) } }
      val checkVm: SelfCheckViewModel = viewModel(key = "self_check", factory = factory)
      val checkLines by checkVm.lines.collectAsStateWithLifecycle()
      val checkRunning by checkVm.running.collectAsStateWithLifecycle()
      val checkReport by checkVm.report.collectAsStateWithLifecycle()

      SelfCheckScreen(
        lines = checkLines,
        running = checkRunning,
        report = checkReport,
        onRun = { checkVm.run() },
        onShare = { text -> shareText(context, text) },
        onBack = { route = ROUTE_SETUP },
      )
    }

    ROUTE_ISOLATION -> {
      val space = selectedSpace
      if (space != null) {
        val detailVm = rememberDetailViewModel(container, space)
        val applied by detailVm.isolation.collectAsStateWithLifecycle()
        val isolationError by detailVm.isolationError.collectAsStateWithLifecycle()
        RecordError(container.diagnosticLog, isolationError)
        val sdkInt = android.os.Build.VERSION.SDK_INT
        val deviceOwner = container.spaceGateway.isDeviceOwner()

        IsolationScreen(
          support = { control ->
            com.vex.multispace.domain.model.IsolationPolicy.support(
              control = control,
              spaceType = space.type,
              sdkInt = sdkInt,
              isDeviceOwner = deviceOwner,
            )
          },
          applied = applied,
          error = isolationError,
          onToggle = { control, enabled -> detailVm.setIsolation(control, enabled) },
          onUseSpaceHome = { detailVm.useSpaceHome() },
          onApplyTimeZone = {
            detailVm.applySpaceTimeZone(
              java.util.TimeZone
                .getDefault()
                .id,
            )
          },
          onSuspendPersonal = { suspended -> detailVm.setPersonalAppsSuspended(suspended) },
          onDismissError = { detailVm.clearIsolationError() },
          onBack = { route = ROUTE_DETAIL },
        )
      }
    }

    ROUTE_DETAIL -> {
      val space = selectedSpace
      if (space != null) {
        val detailVm = rememberDetailViewModel(container, space)
        val currentSpace by detailVm.space.collectAsStateWithLifecycle()
        val apps by detailVm.apps.collectAsStateWithLifecycle()
        val primaryApps by detailVm.primaryApps.collectAsStateWithLifecycle()
        val install by detailVm.install.collectAsStateWithLifecycle()
        val clone by detailVm.clone.collectAsStateWithLifecycle()
        val google by detailVm.google.collectAsStateWithLifecycle()
        val detailError by detailVm.error.collectAsStateWithLifecycle()
        RecordError(container.diagnosticLog, detailError)
        val deleted by detailVm.deleted.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
          detailVm.shuttleSent.collect { path ->
            Toast.makeText(context, context.getString(R.string.shuttle_sent, path), Toast.LENGTH_LONG).show()
          }
        }

        LaunchedEffect(deleted) {
          if (deleted) {
            detailVm.consumeDeleted()
            selectedId = null
            route = ROUTE_SPACES
            spacesVm.refresh()
          }
        }

        SpaceDetailScreen(
          space = currentSpace,
          apps = apps,
          primaryApps = primaryApps,
          install = install,
          clone = clone,
          google = google,
          error = detailError,
          actions =
            SpaceDetailActions(
              onLoadPrimaryApps = { detailVm.loadPrimaryApps(context.packageName) },
              onCheckGoogle = { detailVm.checkGoogle() },
              onOpenApp = { detailVm.openApp(it) },
              onAddApp = { detailVm.addApp(it) },
              onCloneApp = { detailVm.cloneApp(it) },
              onOpenIsolation = { route = ROUTE_ISOLATION },
              onSetUpGoogle = { detailVm.setUpGoogle() },
              onOpenGoogleAccount = { detailVm.openGoogleAccount() },
              onRename = { detailVm.rename(it) { } },
              onDelete = { detailVm.delete() },
              onSwitchTo = { detailVm.switchTo() },
              onPauseToggle = { detailVm.setPaused(it) },
              onSendFile = { detailVm.sendFile(it) },
              onBack = {
                detailVm.clearError()
                selectedId = null
                route = ROUTE_SPACES
                spacesVm.refresh()
              },
              onDismissError = { detailVm.clearError() },
            ),
        )
      }
    }

    else ->
      SpacesScreen(
        state = spacesState,
        error = spacesError,
        insideProfileCopy = container.isProfileOwnerCopy,
        onCreate = { route = ROUTE_CREATE },
        onOpen = { space ->
          selectedId = space.id
          route = ROUTE_DETAIL
        },
        onRefresh = { spacesVm.refresh() },
        onPauseToggle = { space, paused -> spacesVm.setManagedProfilePaused(space, paused) },
        onSwitchTo = { spacesVm.switchTo(it) },
        onDelete = { spacesVm.delete(it) },
        onSetup = { route = ROUTE_SETUP },
        onLimits = { route = ROUTE_LIMITS },
        onDismissError = { spacesVm.clearError() },
      )
  }
}

/**
 * Every error a screen shows is also written to the activity log, so the user can copy the exact
 * reason later instead of remembering what the banner said.
 */
@Composable
private fun RecordError(
  log: com.vex.multispace.data.DiagnosticLog,
  error: DomainError?,
) {
  LaunchedEffect(error) {
    if (error != null) {
      // The log is a file: writing it happens off the main thread so a banner never costs a frame.
      withContext(Dispatchers.IO) { log.record("error", error.toString()) }
    }
  }
}

/** One detail view model per space, shared by the detail and isolation screens that open it. */
@Composable
private fun rememberDetailViewModel(
  container: AppContainer,
  space: SpaceItem,
): SpaceDetailViewModel {
  val factory =
    remember(space.id) {
      VmFactory {
        SpaceDetailViewModel(
          initialSpace = space,
          repository = container.spaceRepository,
          bridge = container.bridge,
          packageGateway = container.packageGateway,
          cloneOperations = container.cloneOperations,
          installOperations = container.installOperations,
          fileShuttle = container.fileShuttle,
        )
      }
    }
  return viewModel(key = "detail-${space.id}", factory = factory)
}

/**
 * Keeps the list following the phone instead of waiting for the next screen: the profile
 * broadcasts are protected system broadcasts, and anything else is picked up when the app comes
 * back to the front.
 */
@Composable
private fun FollowThePhone(spacesVm: SpacesViewModel) {
  val context = LocalContext.current
  val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  DisposableEffect(context, spacesVm, owner) {
    val receiver =
      object : BroadcastReceiver() {
        override fun onReceive(
          broadcastContext: Context?,
          broadcastIntent: Intent?,
        ) {
          spacesVm.refresh()
        }
      }
    val filter =
      IntentFilter().apply {
        addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
        addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
        addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
        addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
      }
    // Every one of these is a protected system broadcast, so nothing but the system can send it.
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    val observer =
      androidx.lifecycle.LifecycleEventObserver { _, event ->
        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) spacesVm.refresh()
      }
    owner.lifecycle.addObserver(observer)
    onDispose {
      context.unregisterReceiver(receiver)
      owner.lifecycle.removeObserver(observer)
    }
  }
}

/** Hands a block of text to whatever app the user picks, the same way the log screen does. */
private fun shareText(
  context: Context,
  text: String,
) {
  val send =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, text)
    }
  context.startActivity(Intent.createChooser(send, context.getString(R.string.self_check_action_share)))
}
