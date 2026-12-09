package com.example.multispace.di

import android.app.admin.DevicePolicyManager
import android.content.Context
import com.example.BuildConfig
import com.example.multispace.data.android.AndroidDiagnosticsGateway
import com.example.multispace.data.android.AndroidPackageGateway
import com.example.multispace.data.android.AndroidProfileGateway
import com.example.multispace.data.android.AndroidSecurityInspector
import com.example.multispace.data.android.SystemClock
import com.example.multispace.data.bridge.ActivityHost
import com.example.multispace.data.bridge.MessengerProfileBridge
import com.example.multispace.data.security.KeystoreAdminAuthGateway
import com.example.multispace.data.security.KeystoreTokenGateway
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.ProvisioningRepository
import com.example.multispace.domain.repository.TokenRepository

class AppContainer(context: Context) {
  val appContext: Context = context.applicationContext
  val clock = SystemClock()
  val activityHost = ActivityHost(appContext)
  val securityInspector = AndroidSecurityInspector(appContext)
  val diagnosticsGateway = AndroidDiagnosticsGateway(securityInspector)
  val profileGateway = AndroidProfileGateway(appContext)
  val packageGateway = AndroidPackageGateway(appContext, profileGateway)
  val profileBridge = MessengerProfileBridge(appContext, activityHost)
  val adminAuthGateway = KeystoreAdminAuthGateway(appContext, clock)
  val tokenGateway = KeystoreTokenGateway(appContext)

  val provisioningRepository =
    ProvisioningRepository(
      profileGateway = profileGateway,
      bridge = profileBridge,
      diagnostics = diagnosticsGateway,
    )

  val cloneRepository =
    CloneRepository(
      profileGateway = profileGateway,
      packageGateway = packageGateway,
      bridge = profileBridge,
      tokenGateway = tokenGateway,
      clock = clock,
      diagnostics = diagnosticsGateway,
      apkFallbackEnabled = BuildConfig.ENABLE_APK_CLONE_FALLBACK,
    )

  val tokenRepository =
    TokenRepository(
      profileGateway = profileGateway,
      packageGateway = packageGateway,
      bridge = profileBridge,
      tokenGateway = tokenGateway,
      clock = clock,
      diagnostics = diagnosticsGateway,
    )

  fun isRunningAsWorkProfileAgent(): Boolean {
    val dpm = appContext.getSystemService(DevicePolicyManager::class.java) ?: return false
    return try {
      dpm.isProfileOwnerApp(appContext.packageName)
    } catch (_: RuntimeException) {
      false
    }
  }
}
