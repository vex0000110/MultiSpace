package com.example.multispace.data.bridge

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import java.lang.ref.WeakReference

class ActivityHost(private val appContext: Context) {
  private var currentActivity: WeakReference<ComponentActivity>? = null

  fun attach(activity: ComponentActivity) {
    currentActivity = WeakReference(activity)
  }

  fun detach(activity: ComponentActivity) {
    if (currentActivity?.get() === activity) {
      currentActivity = null
    }
  }

  fun startActivity(intent: Intent) {
    val activity = currentActivity?.get()
    if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
      activity.startActivity(intent)
    } else {
      val launchIntent = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      appContext.startActivity(launchIntent)
    }
  }
}
