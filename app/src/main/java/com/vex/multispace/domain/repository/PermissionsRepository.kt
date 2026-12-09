package com.vex.multispace.domain.repository

import com.vex.multispace.domain.gateway.PermissionGateway
import com.vex.multispace.domain.model.PermissionCatalog
import com.vex.multispace.domain.model.PermissionPolicy
import com.vex.multispace.domain.model.PermissionRow
import com.vex.multispace.domain.model.PermissionSpec
import com.vex.multispace.domain.model.PermissionState

/** Reads the whole permission picture for this phone. Nothing here asks for anything. */
class PermissionsRepository(
  private val gateway: PermissionGateway,
) {
  fun load(): List<PermissionRow> =
    PermissionCatalog.all(gateway.appPackage, gateway.sdkInt).map { spec ->
      PermissionRow(spec = spec, state = PermissionPolicy.state(spec.kind, gateway.probe(spec)))
    }

  fun rowFor(permission: String): PermissionRow? = load().firstOrNull { it.spec.permission == permission }

  fun markAsked(permission: String) = gateway.markAsked(permission)

  fun openSpecial(spec: PermissionSpec): Result<Unit> = gateway.openSpecialAccess(spec)

  /** True when the permission really is in the manifest, so the console never claims otherwise. */
  fun isDeclared(spec: PermissionSpec): Boolean = gateway.declaredPermissions().contains(spec.permission)

  fun stateOf(permission: String): PermissionState? = rowFor(permission)?.state
}
