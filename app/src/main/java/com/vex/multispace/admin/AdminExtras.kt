package com.vex.multispace.admin

import android.content.Intent
import android.os.PersistableBundle

/**
 * The only channel the personal side has into a space it creates: the extras of the creation
 * itself. After the user exists, the two users cannot read each other's storage, so anything the
 * space needs to know about the phone has to travel here or not at all.
 */
object AdminExtras {
  const val KEY_AFFILIATION_ID = "multispace.affiliation_id"
  const val KEY_SPACE_NAME = "multispace.space_name"
  const val KEY_PHONE_PACKAGES = "multispace.phone_packages"
  const val KEY_PHONE_LABELS = "multispace.phone_labels"

  fun build(
    affiliationId: String,
    spaceName: String,
    phoneApps: List<Pair<String, String>>,
  ): PersistableBundle =
    PersistableBundle().apply {
      putString(KEY_AFFILIATION_ID, affiliationId)
      putString(KEY_SPACE_NAME, spaceName)
      // Two parallel arrays rather than one joined string: an app label may contain any
      // character at all, so there is no safe separator to split on later.
      putStringArray(KEY_PHONE_PACKAGES, phoneApps.map { it.first }.toTypedArray())
      putStringArray(KEY_PHONE_LABELS, phoneApps.map { it.second }.toTypedArray())
    }

  fun affiliationId(intent: Intent?): String? =
    intent?.getStringExtra(KEY_AFFILIATION_ID)?.takeIf { it.isNotBlank() }

  fun spaceName(intent: Intent?): String? =
    intent?.getStringExtra(KEY_SPACE_NAME)?.takeIf { it.isNotBlank() }

  /** The apps the phone had when this space was created, so the space can offer to bring them in. */
  fun phoneApps(intent: Intent?): List<Pair<String, String>> {
    val packages = intent?.getStringArrayExtra(KEY_PHONE_PACKAGES)?.toList().orEmpty()
    val labels = intent?.getStringArrayExtra(KEY_PHONE_LABELS)?.toList().orEmpty()
    return packages.mapIndexed { index, packageName ->
      packageName to labels.getOrNull(index).orEmpty().ifBlank { packageName }
    }
  }
}
