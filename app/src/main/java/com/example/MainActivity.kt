package com.example

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import com.example.ui.CineSyncApp
import com.example.ui.CineSyncViewModel

class MainActivity : ComponentActivity() {

  private val viewModel: CineSyncViewModel by viewModels()

  private val pipActionReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      when (intent?.action) {
        ACTION_PIP_PLAY_PAUSE -> viewModel.togglePlayPause()
        ACTION_PIP_REWIND_10 -> viewModel.seekDelta(-10_000L)
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode) {
        runCatching { setPictureInPictureParams(buildPipParams(viewModel.isPlaying.value)) }
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Edge-to-edge OLED dark bars; FLAG_SECURE stays strictly OFF so screenshots work normally.
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
      navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
    )

    val filter = IntentFilter().apply {
      addAction(ACTION_PIP_PLAY_PAUSE)
      addAction(ACTION_PIP_REWIND_10)
    }
    ContextCompat.registerReceiver(this, pipActionReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

    handleIncomingDeepLink(intent)

    setContent {
      CineSyncApp(viewModel = viewModel)
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIncomingDeepLink(intent)
  }

  override fun onUserLeaveHint() {
    super.onUserLeaveHint()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && viewModel.shouldEnterPipOnLeave()) {
      try {
        enterPictureInPictureMode(buildPipParams(viewModel.isPlaying.value))
      } catch (_: Throwable) {
      }
    }
  }

  override fun onPictureInPictureModeChanged(
    isInPictureInPictureMode: Boolean,
    newConfig: Configuration,
  ) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    viewModel.setInPipMode(isInPictureInPictureMode)
  }

  override fun onDestroy() {
    runCatching { unregisterReceiver(pipActionReceiver) }
    if (isFinishing) {
      viewModel.sendLeaveByeOnDestroy()
    }
    super.onDestroy()
  }

  private fun handleIncomingDeepLink(intent: Intent?) {
    if (intent == null) return
    if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
      intent.data = null
      return
    }
    val data = intent.data ?: return
    val raw = data.toString()
    // Consume immediately so activity recreation / resume never re-opens a stale link
    intent.data = null
    setIntent(Intent(intent).apply { this.data = null })
    if (com.example.sync.RoomCrypto.parseDeepLink(raw) != null) {
      viewModel.handleDeepLinkUri(raw)
    }
  }

  @RequiresApi(Build.VERSION_CODES.O)
  private fun buildPipParams(isPlaying: Boolean): PictureInPictureParams {
    val rewindIntent = PendingIntent.getBroadcast(
      this,
      201,
      Intent(ACTION_PIP_REWIND_10).setPackage(packageName),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val playPauseIntent = PendingIntent.getBroadcast(
      this,
      202,
      Intent(ACTION_PIP_PLAY_PAUSE).setPackage(packageName),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val rewindAction = RemoteAction(
      Icon.createWithResource(this, android.R.drawable.ic_media_rew),
      "Rewind 10s",
      "Rewind 10 seconds",
      rewindIntent,
    )
    val playPauseAction = RemoteAction(
      Icon.createWithResource(
        this,
        if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
      ),
      if (isPlaying) "Pause" else "Play",
      if (isPlaying) "Pause playback" else "Play video",
      playPauseIntent,
    )
    val builder = PictureInPictureParams.Builder()
      .setAspectRatio(Rational(16, 9))
      .setActions(listOf(rewindAction, playPauseAction))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      builder.setAutoEnterEnabled(viewModel.shouldEnterPipOnLeave())
    }
    return builder.build()
  }

  companion object {
    const val ACTION_PIP_PLAY_PAUSE = "com.example.action.PIP_PLAY_PAUSE"
    const val ACTION_PIP_REWIND_10 = "com.example.action.PIP_REWIND_10"
  }
}
