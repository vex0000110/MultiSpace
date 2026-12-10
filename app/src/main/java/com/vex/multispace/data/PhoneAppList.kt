package com.vex.multispace.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process

/**
 * The apps the phone's own user shows in its launcher, as package and label.
 *
 * This is read on the personal side because there is no second chance: the extras of a space's
 * creation are the only moment the two users can exchange a value.
 */
object PhoneAppList {
  fun read(context: Context): List<Pair<String, String>> {
    val launcher =
      try {
        context.getSystemService(LauncherApps::class.java)
      } catch (_: RuntimeException) {
        null
      }
    if (launcher == null) return emptyList()

    val apps = LinkedHashMap<String, String>()
    try {
      for (activity in launcher.getActivityList(null, Process.myUserHandle())) {
        val info = activity.applicationInfo
        val packageName = info.packageName
        if (packageName == context.packageName || apps.containsKey(packageName)) continue
        val label = info.loadLabel(context.packageManager).toString()
        apps[packageName] = label.ifBlank { packageName }
      }
    } catch (_: RuntimeException) {
      // A phone that will not list its apps simply sends none, and the space starts empty.
    }
    return apps.map { (packageName, label) -> packageName to label }.sortedBy { it.second.lowercase() }
  }
}
