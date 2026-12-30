package com.example.cinema

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.MovieMemory
import com.example.ui.components.formatShortTime
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure Android Canvas -> PNG cinema-ticket Memory Card exporter (zero external image libraries).
 * Bitmap is allocated ONLY during export and recycled immediately in finally.
 */
object MemoryCardRenderer {

  fun saveToGallery(context: Context, memory: MovieMemory): Uri? {
    val bitmap = renderBitmap(memory)
    return try {
      val fileName = "CineSync_Memory_${System.currentTimeMillis()}.png"
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
          put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
          put(MediaStore.Images.Media.MIME_TYPE, "image/png")
          put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CineSync")
          put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
          ?: return null
        context.contentResolver.openOutputStream(uri)?.use { out ->
          bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        uri
      } else {
        exportShareUri(context, bitmap)
      }
    } catch (_: Throwable) {
      null
    } finally {
      bitmap.recycle()
    }
  }

  fun shareMemoryCard(context: Context, memory: MovieMemory): Boolean {
    val bitmap = renderBitmap(memory)
    return try {
      val uri = exportShareUri(context, bitmap) ?: return false
      val share = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "Our CineSync Movie Night: ${memory.title}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      context.startActivity(Intent.createChooser(share, "Share Movie Night Memory"))
      true
    } catch (_: Throwable) {
      false
    } finally {
      bitmap.recycle()
    }
  }

  private fun exportShareUri(context: Context, bitmap: Bitmap): Uri? {
    val dir = File(context.cacheDir, "memories").apply { mkdirs() }
    val outFile = File(dir, "cinesync_memory.png")
    FileOutputStream(outFile).use { out ->
      bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
    }
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
  }

  private fun renderBitmap(memory: MovieMemory): Bitmap {
    val w = 1080
    val h = 1350
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)

    // Deep OLED obsidian background
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(
        0f, 0f, w.toFloat(), h.toFloat(),
        Color.parseColor("#06070B"),
        Color.parseColor("#131726"),
        Shader.TileMode.CLAMP,
      )
    }
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

    // Cinema ticket card frame
    val ticketRect = RectF(68f, 92f, w - 68f, h - 92f)
    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#0E121E")
    }
    c.drawRoundRect(ticketRect, 48f, 48f, cardPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 4f
      color = Color.parseColor("#F5B942")
    }
    c.drawRoundRect(ticketRect, 48f, 48f, borderPaint)

    // Perforated ticket notches
    val notchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#090B12") }
    c.drawCircle(68f, 920f, 34f, notchPaint)
    c.drawCircle(w - 68f, 920f, 34f, notchPaint)
    val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#2A324B")
      strokeWidth = 3f
    }
    var x = 128f
    while (x < w - 128f) {
      c.drawLine(x, 920f, x + 22f, 920f, dashPaint)
      x += 40f
    }

    val goldText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#F5B942")
      textSize = 34f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      letterSpacing = 0.14f
    }
    val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#F4F6FB")
      textSize = 62f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val cyanSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#38BDF8")
      textSize = 32f
      typeface = Typeface.MONOSPACE
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#C7D0E4")
      textSize = 34f
    }
    val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#7C88A6")
      textSize = 28f
    }

    c.drawText("CINESYNC • ADMIT TWO", 128f, 198f, goldText)
    c.drawText(memory.title.take(26), 128f, 310f, whiteTitle)

    val dateStr = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.US).format(Date(memory.dateMs))
    c.drawText(dateStr, 128f, 382f, cyanSub)
    c.drawText("Duration: ${formatShortTime(memory.durationMs)}", 128f, 444f, bodyPaint)

    val myStars = "★".repeat(memory.myRating.coerceIn(0, 5)) + "☆".repeat((5 - memory.myRating).coerceIn(0, 5))
    c.drawText("Your Rating", 128f, 558f, mutedPaint)
    c.drawText("$myStars  ${memory.myMood.emoji} ${memory.myMood.label}", 128f, 616f, whiteTitle.apply { textSize = 42f })

    if (memory.partnerRating > 0) {
      val pStars = "★".repeat(memory.partnerRating.coerceIn(0, 5)) + "☆".repeat((5 - memory.partnerRating).coerceIn(0, 5))
      c.drawText("Partner Rating", 128f, 706f, mutedPaint)
      val pMood = memory.partnerMood?.let { "  ${it.emoji} ${it.label}" }.orEmpty()
      c.drawText("$pStars$pMood", 128f, 764f, whiteTitle)
    }

    if (memory.note.isNotBlank()) {
      c.drawText("“${memory.note.take(42)}”", 128f, 862f, bodyPaint)
    }

    c.drawText("Reactions Shared: ${memory.reactionsCount}", 128f, 1020f, cyanSub)
    if (memory.topBookmarkLabel.isNotBlank()) {
      c.drawText(
        "Top Moment: ${formatShortTime(memory.topBookmarkMs)} — ${memory.topBookmarkLabel.take(28)}",
        128f,
        1088f,
        bodyPaint,
      )
    }
    c.drawText("End-to-End Encrypted Watch Together", 128f, 1188f, mutedPaint)

    return bmp
  }
}
