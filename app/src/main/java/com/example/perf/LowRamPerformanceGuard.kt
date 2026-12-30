package com.example.perf

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.util.Locale

enum class TurboLiteMode(val label: String, val subtitle: String) {
  AUTO("Auto", "Enable on ≤ 4.5GB RAM phones"),
  ALWAYS_ON("Always On", "Maximum smoothness & cool battery"),
  OFF("Off", "Full effects & extra animations"),
}

/**
 * Pure-Kotlin 4GB RAM / 64GB Storage performance guard & cache hygiene helper.
 * Safely scoped to [cacheDir] canonical root so cleanup can never escape app cache.
 */
object LowRamPerformanceGuard {
  /** 4.5 GiB threshold (covers 4GB phones reporting ~3.6–4.1 GiB usable RAM). */
  const val LOW_RAM_THRESHOLD_BYTES: Long = (4.5 * 1024 * 1024 * 1024).toLong()

  const val TURBO_MAX_REACTIONS = 5
  const val NORMAL_MAX_REACTIONS = 8
  const val TURBO_MAX_POINTER_RIPPLES = 2
  const val NORMAL_MAX_POINTER_RIPPLES = 3
  const val TURBO_CHAT_TRIM_LIMIT = 60
  const val NORMAL_CHAT_TRIM_LIMIT = 150
  const val HUD_TICK_MS = 500L

  val ORPHAN_CACHE_PREFIXES = listOf("voice_", "cinesync_tmp_", "sub_tmp_")
  val ORPHAN_CACHE_DIRS = listOf("voice_notes", "memories", "updates")

  fun shouldEnableTurboLite(
    mode: TurboLiteMode,
    isLowRamDevice: Boolean,
    totalRamBytes: Long,
  ): Boolean = when (mode) {
    TurboLiteMode.ALWAYS_ON -> true
    TurboLiteMode.OFF -> false
    TurboLiteMode.AUTO -> isLowRamDevice || (totalRamBytes in 1L..LOW_RAM_THRESHOLD_BYTES)
  }

  fun maxReactions(turboLite: Boolean): Int =
    if (turboLite) TURBO_MAX_REACTIONS else NORMAL_MAX_REACTIONS

  fun maxPointerRipples(turboLite: Boolean): Int =
    if (turboLite) TURBO_MAX_POINTER_RIPPLES else NORMAL_MAX_POINTER_RIPPLES

  fun detectDeviceRam(context: Context): Pair<Boolean, Long> {
    return try {
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val isLow = am?.isLowRamDevice ?: false
      val memInfo = ActivityManager.MemoryInfo()
      am?.getMemoryInfo(memInfo)
      isLow to memInfo.totalMem
    } catch (_: Throwable) {
      false to 0L
    }
  }

  fun formatRamGb(totalBytes: Long): String {
    if (totalBytes <= 0L) return "Unknown"
    val gb = totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f GB RAM", gb)
  }

  fun formatCacheMb(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val mb = safe.toDouble() / (1024.0 * 1024.0)
    return if (mb < 0.1 && safe > 0L) {
      "< 0.1 MB"
    } else {
      String.format(Locale.US, "%.1f MB", mb)
    }
  }

  fun computeCacheBytes(cacheDir: File?): Long {
    if (cacheDir == null || !cacheDir.exists()) return 0L
    return try {
      var total = 0L
      cacheDir.walkTopDown().maxDepth(4).forEach { file ->
        if (file.isFile) total += file.length().coerceAtLeast(0L)
      }
      total
    } catch (_: Throwable) {
      0L
    }
  }

  /**
   * Sweeps orphaned CineSync temp files strictly inside [cacheDir].
   * When [deleteAllSubCaches] is true (user tapped Clean Cache), removes all files inside
   * CineSync's safe cache subdirectories (updates, memories, voice_notes) and orphaned temp files.
   * Returns total bytes reclaimed.
   */
  fun sweepOrphanedCache(
    cacheDir: File?,
    deleteAllSubCaches: Boolean = false,
    staleUpdateAgeMs: Long = 24L * 60L * 60L * 1000L,
    nowMs: Long = System.currentTimeMillis(),
  ): Long {
    if (cacheDir == null || !cacheDir.exists()) return 0L
    val rootCanonical = try {
      cacheDir.canonicalFile
    } catch (_: Throwable) {
      return 0L
    }

    var freed = 0L

    // 1. Orphan temp files at cache root
    cacheDir.listFiles()?.forEach { entry ->
      if (!isStrictlyInside(rootCanonical, entry)) return@forEach
      val matchesPrefix = ORPHAN_CACHE_PREFIXES.any { entry.name.startsWith(it) }
      val isTempExt = entry.name.endsWith(".tmp") || entry.name.endsWith(".aac") || entry.name.endsWith(".m4a")
      if (entry.isFile && (matchesPrefix || isTempExt || (deleteAllSubCaches && entry.name.endsWith(".apk")))) {
        val len = entry.length().coerceAtLeast(0L)
        if (runCatching { entry.delete() }.getOrDefault(false)) freed += len
      }
    }

    // 2. Known CineSync cache subdirectories
    ORPHAN_CACHE_DIRS.forEach { dirName ->
      val sub = File(cacheDir, dirName)
      if (!sub.exists() || !sub.isDirectory || !isStrictlyInside(rootCanonical, sub)) return@forEach
      sub.listFiles()?.forEach { file ->
        if (!isStrictlyInside(rootCanonical, file) || !file.isFile) return@forEach
        val isStale = (nowMs - file.lastModified()) >= staleUpdateAgeMs
        val shouldDelete = deleteAllSubCaches ||
          dirName == "voice_notes" ||
          (dirName == "updates" && isStale) ||
          (dirName == "memories" && isStale)
        if (shouldDelete) {
          val len = file.length().coerceAtLeast(0L)
          if (runCatching { file.delete() }.getOrDefault(false)) freed += len
        }
      }
    }

    return freed
  }

  private fun isStrictlyInside(rootCanonical: File, target: File): Boolean {
    return try {
      val targetCanonical = target.canonicalFile
      val rootPath = rootCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
      targetCanonical.path.startsWith(rootPath)
    } catch (_: Throwable) {
      false
    }
  }
}
