package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Universal Android 7–17+ safe Foreground Service keeping encrypted sync rooms alive
 * when briefly switching apps or turning off screen.
 * Calls ServiceCompat.startForeground synchronously in BOTH onCreate() and onStartCommand(),
 * wrapped in try/catch (Throwable) to survive strict Android 12–17+ FGS limits.
 */
class PlaybackSyncService : Service() {

  override fun onCreate() {
    super.onCreate()
    ensureChannel()
    promoteToForeground(buildNotification("Encrypted watch room active"))
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      try {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
      } catch (_: Throwable) {
      }
      stopSelf()
      return START_NOT_STICKY
    }
    val roomLabel = intent?.getStringExtra(EXTRA_ROOM_LABEL).orEmpty()
    val text = if (roomLabel.isNotBlank()) {
      "Room $roomLabel • Encrypted live sync"
    } else {
      getString(R.string.notification_playback_text)
    }
    promoteToForeground(buildNotification(text))
    return START_NOT_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    try {
      ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    } catch (_: Throwable) {
    }
    super.onDestroy()
  }

  private fun promoteToForeground(notification: Notification) {
    try {
      val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      } else {
        0
      }
      ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    } catch (t: Throwable) {
      Log.w(TAG, "Unable to promote playback sync service to foreground: ${t.message}")
    }
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      try {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_playback),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          setShowBadge(false)
          description = "Shows while a CineSync Watch Together room is active."
        }
        manager?.createNotificationChannel(channel)
      } catch (_: Throwable) {
      }
    }
  }

  private fun buildNotification(contentText: String): Notification {
    val openIntent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openPending = PendingIntent.getActivity(
      this,
      100,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val stopIntent = Intent(this, PlaybackSyncService::class.java).apply {
      action = ACTION_STOP
    }
    val stopPending = PendingIntent.getService(
      this,
      101,
      stopIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(getString(R.string.notification_playback_title))
      .setContentText(contentText)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openPending)
      .addAction(0, getString(R.string.notification_action_stop), stopPending)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .build()
  }

  companion object {
    private const val TAG = "PlaybackSyncService"
    private const val CHANNEL_ID = "cinesync_playback_channel"
    private const val NOTIFICATION_ID = 4201
    const val ACTION_START = "com.example.action.START_SYNC"
    const val ACTION_STOP = "com.example.action.STOP_SYNC"
    const val EXTRA_ROOM_LABEL = "extra_room_label"

    fun start(context: Context, roomLabel: String) {
      try {
        val intent = Intent(context, PlaybackSyncService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_ROOM_LABEL, roomLabel)
        }
        ContextCompat.startForegroundService(context, intent)
      } catch (t: Throwable) {
        Log.w(TAG, "Safe FGS start skipped: ${t.message}")
      }
    }

    fun stop(context: Context) {
      try {
        context.stopService(Intent(context, PlaybackSyncService::class.java))
      } catch (_: Throwable) {
      }
    }
  }
}
