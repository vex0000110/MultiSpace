package com.vex.multispace.data

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.vex.multispace.MainActivity
import com.vex.multispace.R
import com.vex.multispace.domain.gateway.PackageGateway
import com.vex.multispace.domain.model.SpaceApp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Launcher shortcuts that open one app inside the managed profile straight from the phone's own
 * launcher, which is the reach this category of app is judged on.
 *
 * Only the managed profile gets them. Android has no public way to start an activity in a
 * secondary user from outside it, so a shortcut that promised that would be a tap that fails.
 */
class SpaceShortcuts(
  private val context: Context,
  private val packages: PackageGateway,
  private val io: CoroutineDispatcher = Dispatchers.IO,
) {
  /**
   * Republishes the shortcuts from what the space holds right now. Safe to call on every open.
   *
   * Reading the launcher's app list is disk work, and the caller here is an activity starting up,
   * so the switch to the IO dispatcher lives in this class: a caller cannot get it wrong.
   */
  suspend fun publish() {
    if (Build.VERSION.SDK_INT < MIN_SDK) return
    withContext(io) { publishNow() }
  }

  private suspend fun publishNow() {
    val apps = packages.listManagedApps().getOrNull().orEmpty()
    val limit = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
    val chosen = choose(apps, limit)
    val shortcuts =
      chosen.map { app ->
        ShortcutInfoCompat
          .Builder(context, idOf(app.packageName))
          .setShortLabel(app.label)
          .setLongLabel(context.getString(R.string.shortcut_open_in_space, app.label))
          .setIcon(IconCompat.createWithResource(context, R.drawable.ic_launcher))
          .setIntent(intentFor(app.packageName))
          .build()
      }
    try {
      // Replaces the whole set, so a shortcut for an app that left the space does not linger.
      ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    } catch (_: RuntimeException) {
      // A launcher that refuses dynamic shortcuts is not a failure of anything this app did.
    }
  }

  private fun intentFor(packageName: String): Intent =
    Intent(context, MainActivity::class.java)
      .setAction(Intent.ACTION_VIEW)
      .putExtra(EXTRA_OPEN_IN_SPACE, packageName)

  companion object {
    /** The package a shortcut wants opened inside the space. */
    const val EXTRA_OPEN_IN_SPACE = "multispace.extra.OPEN_IN_SPACE"

    /** Dynamic shortcuts arrived in Android 7.1. */
    const val MIN_SDK = 25

    /**
     * Which apps get a shortcut, in the order the launcher shows them: by name, and never more
     * than the launcher will keep, because the extras are dropped silently otherwise.
     */
    fun choose(
      apps: List<SpaceApp>,
      max: Int,
    ): List<SpaceApp> = apps.sortedBy { it.label.lowercase() }.take(max.coerceAtLeast(0))

    fun idOf(packageName: String): String = "space-app:$packageName"
  }
}
