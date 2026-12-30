package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import com.example.crash.CrashCatcher
import com.example.perf.LowRamPerformanceGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CineSyncApplication : Application() {

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @Volatile
  var onMemoryTrimListener: ((Int) -> Unit)? = null

  override fun onCreate() {
    super.onCreate()
    CrashCatcher.install(this)
    // Sweep orphaned voice/temp/stale files strictly on Dispatchers.IO at startup
    appScope.launch {
      LowRamPerformanceGuard.sweepOrphanedCache(cacheDir)
    }
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
      level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
    ) {
      onMemoryTrimListener?.invoke(level)
      appScope.launch {
        LowRamPerformanceGuard.sweepOrphanedCache(cacheDir)
      }
    }
  }

  @Deprecated("Deprecated in Java")
  override fun onLowMemory() {
    super.onLowMemory()
    onMemoryTrimListener?.invoke(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
  }
}
