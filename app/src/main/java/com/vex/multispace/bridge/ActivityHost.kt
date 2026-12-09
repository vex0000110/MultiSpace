package com.vex.multispace.bridge

import android.app.Activity
import android.content.Context
import android.content.Intent
import java.lang.ref.WeakReference

/** Starts the bridge activity from the current screen, or from the application context. */
class ActivityHost(
  private val appContext: Context,
) {
  private var current: WeakReference<Activity>? = null

  fun attach(activity: Activity) {
    current = WeakReference(activity)
  }

  fun detach(activity: Activity) {
    if (current?.get() === activity) current = null
  }

  fun currentActivity(): Activity? = current?.get()

  fun startActivity(intent: Intent) {
    val activity = current?.get()
    if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
      activity.startActivity(intent)
    } else {
      appContext.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }
}
