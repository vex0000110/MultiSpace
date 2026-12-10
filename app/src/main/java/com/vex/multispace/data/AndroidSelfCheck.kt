package com.vex.multispace.data

import android.os.UserManager
import com.vex.multispace.domain.gateway.BridgeResult
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.gateway.ProfileBridge
import com.vex.multispace.domain.gateway.SelfCheckGateway
import com.vex.multispace.domain.model.SpaceItem
import com.vex.multispace.domain.model.SpaceType

/**
 * The self-check's hands: every call here goes to the phone, through the same gateways the rest of
 * the app uses, so a step that passes proves the real path and not a copy of it.
 */
class AndroidSelfCheck(
  private val spaces: AndroidSpaceGateway,
  private val packageGateway: PackageGateway,
  private val bridge: ProfileBridge,
) : SelfCheckGateway {
  override fun isDeviceOwner(): Boolean = spaces.isDeviceOwner()

  override fun supportsMultipleUsers(): Boolean =
    try {
      UserManager.supportsMultipleUsers()
    } catch (_: RuntimeException) {
      false
    }

  override suspend fun createTestSpace(name: String): Result<SpaceItem> = spaces.createExtraUser(name)

  override suspend fun extraSpaceSerials(): Result<List<Long>> =
    spaces.listSpaces(bridge, packageGateway).map { items ->
      items.filter { it.type == SpaceType.EXTRA_USER }.map { it.userSerial }
    }

  override suspend fun removeSpace(userSerial: Long): Result<Unit> = spaces.removeExtraUser(userSerial)

  override fun hasManagedProfile(): Boolean = spaces.isManagedProfilePresent()

  override suspend fun pingProfile(): BridgeResult<Boolean> = bridge.ping()
}
