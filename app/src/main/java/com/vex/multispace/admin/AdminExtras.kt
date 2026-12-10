package com.vex.multispace.admin

import android.content.Intent
import android.os.PersistableBundle

/**
 * The bundle the device owner hands to the admin of a space when it creates it.
 *
 * `createAndManageUser` is the only moment the personal side can tell the new space anything:
 * after that the two live in different Android users and cannot read each other's storage. So the
 * space learns its own name and the affiliation id here, in `DeviceAdminReceiver.onEnabled`.
 */
object AdminExtras {
  const val KEY_AFFILIATION_ID = "multispace.affiliation_id"
  const val KEY_SPACE_NAME = "multispace.space_name"

  fun build(
    affiliationId: String,
    spaceName: String,
  ): PersistableBundle =
    PersistableBundle().apply {
      putString(KEY_AFFILIATION_ID, affiliationId)
      putString(KEY_SPACE_NAME, spaceName)
    }

  fun affiliationId(intent: Intent?): String? = intent?.getStringExtra(KEY_AFFILIATION_ID)?.takeIf { it.isNotBlank() }

  fun spaceName(intent: Intent?): String? = intent?.getStringExtra(KEY_SPACE_NAME)?.takeIf { it.isNotBlank() }
}
