package com.vex.multispace.di

import android.app.admin.DevicePolicyManager
import android.content.Context
import com.vex.multispace.bridge.ActivityHost
import com.vex.multispace.bridge.MessengerProfileBridge
import com.vex.multispace.data.AndroidFileShuttle
import com.vex.multispace.data.AndroidPackageGateway
import com.vex.multispace.data.AndroidPermissionGateway
import com.vex.multispace.data.AndroidSelfCheck
import com.vex.multispace.data.AndroidSetupInspector
import com.vex.multispace.data.AndroidSpaceConsole
import com.vex.multispace.data.AndroidSpaceGateway
import com.vex.multispace.data.DiagnosticLog
import com.vex.multispace.data.SpaceShortcuts
import com.vex.multispace.domain.OperationRecord
import com.vex.multispace.domain.OperationRunner
import com.vex.multispace.domain.SelfCheckRunner
import com.vex.multispace.domain.model.AppInstallState
import com.vex.multispace.domain.model.CloneState
import com.vex.multispace.domain.model.CreationState
import com.vex.multispace.domain.model.SpaceRole
import com.vex.multispace.domain.model.SpaceRolePolicy
import com.vex.multispace.domain.repository.PermissionsRepository
import com.vex.multispace.domain.repository.SetupRepository
import com.vex.multispace.domain.repository.SpaceCreationRepository
import com.vex.multispace.domain.repository.SpaceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(
  context: Context,
) {
  val appContext: Context = context.applicationContext

  val activityHost = ActivityHost(appContext)
  val spaceGateway = AndroidSpaceGateway(appContext)
  val packageGateway = AndroidPackageGateway(appContext, spaceGateway)
  val bridge = MessengerProfileBridge(appContext, activityHost)

  val diagnosticLog = DiagnosticLog(appContext)

  /**
   * Where the operations that outlive a screen run. It belongs to the process, so leaving a screen
   * does not cancel a creation, a clone or a wait for the store, and the next screen reads the
   * outcome instead of showing nothing. A process kill still ends the work; the end of every
   * operation is written to the log so the outcome survives the process.
   */
  private val operationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val createSpaceOperations =
    OperationRunner<CreationState>(operationScope) { key, record ->
      diagnosticLog.record("operation", "$key ${describe(record)}")
    }

  val cloneOperations =
    OperationRunner<CloneState>(operationScope) { key, record ->
      diagnosticLog.record("operation", "$key ${describe(record)}")
    }

  val installOperations =
    OperationRunner<AppInstallState>(operationScope) { key, record ->
      diagnosticLog.record("operation", "$key ${describe(record)}")
    }

  val spaceConsole = AndroidSpaceConsole(appContext)

  val permissionGateway = AndroidPermissionGateway(appContext, activityHost)
  val permissionsRepository = PermissionsRepository(permissionGateway)

  val setupInspector = AndroidSetupInspector(appContext, spaceGateway)
  val setupRepository = SetupRepository(setupInspector)

  val selfCheckGateway = AndroidSelfCheck(appContext, spaceGateway, packageGateway, bridge)
  val selfCheckRunner = SelfCheckRunner(selfCheckGateway)

  val spaceRepository = SpaceRepository(spaceGateway, packageGateway, bridge)
  val spaceCreationRepository = SpaceCreationRepository(spaceGateway, bridge)

  val spaceShortcuts = SpaceShortcuts(appContext, packageGateway)

  val fileShuttle = AndroidFileShuttle(appContext, bridge)

  /** True when this copy runs inside the managed profile. Resolved once: it cannot change. */
  val isProfileOwnerCopy: Boolean by lazy {
    val policy = appContext.getSystemService(DevicePolicyManager::class.java)
    if (policy == null) {
      false
    } else {
      try {
        policy.isProfileOwnerApp(appContext.packageName)
      } catch (_: RuntimeException) {
        false
      }
    }
  }

  private fun describe(record: OperationRecord<*>): String =
    if (record.error == null) record.state.toString() else "${record.state} failed: ${record.error}"

  /**
   * Which copy this is. A profile owner that is not the device owner is a copy inside a space, and
   * it shows that space's console instead of the personal list of spaces.
   */
  val spaceRole: SpaceRole by lazy {
    SpaceRolePolicy.of(isDeviceOwner = spaceGateway.isDeviceOwner(), isProfileOwner = isProfileOwnerCopy)
  }
}
