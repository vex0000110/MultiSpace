package com.example.multispace.data.android

import com.example.multispace.domain.gateway.Clock

class SystemClock : Clock {
  override fun nowMillis(): Long = System.currentTimeMillis()
}
