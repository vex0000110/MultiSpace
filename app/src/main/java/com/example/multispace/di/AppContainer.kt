package com.example.multispace.di

import android.app.admin.DevicePolicyManager
import android.content.Context
import com.example.multispace.data.android.AndroidPackageGateway
import com.example.multispace.data.android.AndroidSpaceGateway
import com.example.multispace.data.bridge.ActivityHost
import com.example.multispace.data.bridge.MessengerProfileBridge
import com.example.multispace.domain.repository.CloneRepository
import com.example.multispace.domain.repository.SpaceCreationRepository
import com.example.multispace.domain.repository.SpaceRepository

class AppContainer(context: Context) {
  val appContext: Context = context.applicationContext
  val activityHost = ActivityHost(appContext)
  val spaceGateway = AndroidSpaceGateway(appContext)
  val packageGateway = AndroidPackageGateway(appContext, spaceGateway)
  val profileBridge = MessengerProfileBridge(appContext, activityHost)

  val spaceRepository =
    SpaceRepository(
      spaceGateway = spaceGateway,
      packageGateway = packageGateway,
      bridge = profileBridge,
    )

  val spaceCreationRepository =
    SpaceCreationRepository(
      spaceGateway = spaceGateway,
      bridge = profileBridge,
    )

  val cloneRepository =
    CloneRepository(
      spaceGateway = spaceGateway,
      packageGateway = packageGateway,
      bridge = profileBridge,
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
