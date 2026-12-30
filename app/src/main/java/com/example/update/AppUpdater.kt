package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.model.UpdateManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed class UpdateCheckResult {
  data object NoRepoConfigured : UpdateCheckResult()
  data class UpToDate(val currentVersion: String) : UpdateCheckResult()
  data class UpdateAvailable(val manifest: UpdateManifest) : UpdateCheckResult()
  data class Error(val message: String) : UpdateCheckResult()
}

sealed class UpdateDownloadResult {
  data class ReadyToInstall(val apkFile: File) : UpdateDownloadResult()
  data class Error(val message: String) : UpdateDownloadResult()
}

class AppUpdater(private val context: Context) {

  private val client = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

  suspend fun checkForUpdates(repoOverride: String = ""): UpdateCheckResult = withContext(Dispatchers.IO) {
    val repo = repoOverride.trim().ifBlank { BuildConfig.GITHUB_REPO.trim() }
    if (repo.isEmpty() || !repo.contains('/')) {
      return@withContext UpdateCheckResult.NoRepoConfigured
    }
    val url = "https://github.com/$repo/releases/download/latest/version.json"
    if (!AppUpdateVerifier.isValidGitHubReleaseUrl(url)) {
      return@withContext UpdateCheckResult.Error("Invalid GitHub repository path.")
    }
    return@withContext try {
      val req = Request.Builder().url(url).header("Accept", "application/json").build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          return@use UpdateCheckResult.Error("Release check failed (HTTP ${resp.code}).")
        }
        val body = resp.body?.string().orEmpty()
        val manifest = AppUpdateVerifier.parseVersionJson(body)
          ?: return@use UpdateCheckResult.Error("Invalid version.json manifest or untrusted URL.")
        if (AppUpdateVerifier.isNewerVersion(BuildConfig.VERSION_CODE, manifest.versionCode)) {
          UpdateCheckResult.UpdateAvailable(manifest)
        } else {
          UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
        }
      }
    } catch (t: Throwable) {
      UpdateCheckResult.Error(t.message ?: "Unable to reach GitHub Releases.")
    }
  }

  suspend fun downloadAndVerify(
    manifest: UpdateManifest,
    onProgress: (Float) -> Unit,
  ): UpdateDownloadResult = withContext(Dispatchers.IO) {
    if (!AppUpdateVerifier.isValidGitHubReleaseUrl(manifest.apkUrl)) {
      return@withContext UpdateDownloadResult.Error("Blocked non-GitHub download URL.")
    }
    val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
    val targetFile = File(updatesDir, "CineSync-update.apk")
    if (targetFile.exists()) targetFile.delete()

    try {
      val req = Request.Builder().url(manifest.apkUrl).build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
          return@use UpdateDownloadResult.Error("Download failed (HTTP ${resp.code}).")
        }
        val finalUrl = resp.request.url.toString()
        if (!AppUpdateVerifier.isValidGitHubReleaseUrl(finalUrl)) {
          return@use UpdateDownloadResult.Error("Redirect left trusted GitHub release hosts.")
        }
        val body = resp.body ?: return@use UpdateDownloadResult.Error("Empty download body.")
        val total = body.contentLength()
        var written = 0L
        FileOutputStream(targetFile).use { out ->
          body.byteStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              out.write(buf, 0, read)
              written += read
              if (total > 0L) onProgress((written.toFloat() / total.toFloat()).coerceIn(0f, 1f))
            }
          }
        }
      }

      val actualSha = AppUpdateVerifier.computeSha256(targetFile)
      if (!AppUpdateVerifier.isSha256Match(manifest.sha256, actualSha)) {
        targetFile.delete()
        return@withContext UpdateDownloadResult.Error("SHA-256 checksum mismatch! Update blocked.")
      }

      val installedFp = getInstalledSigningSha256()
      val apkFp = getApkSigningSha256(targetFile)
      if (installedFp == null || apkFp == null ||
        !AppUpdateVerifier.isCertificateFingerprintMatch(installedFp, apkFp)
      ) {
        targetFile.delete()
        return@withContext UpdateDownloadResult.Error("Signing certificate mismatch! Update blocked.")
      }

      UpdateDownloadResult.ReadyToInstall(targetFile)
    } catch (t: Throwable) {
      if (targetFile.exists()) targetFile.delete()
      UpdateDownloadResult.Error(t.message ?: "Update verification failed.")
    }
  }

  fun launchInstaller(apkFile: File): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
      ) {
        val settingsIntent = Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(settingsIntent)
        return false
      }
      val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        apkFile,
      )
      val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(installIntent)
      true
    } catch (_: Throwable) {
      false
    }
  }

  private fun getInstalledSigningSha256(): String? = try {
    val pm = context.packageManager
    val sig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
      info.signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
      @Suppress("DEPRECATION")
      val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
      @Suppress("DEPRECATION")
      info.signatures?.firstOrNull()
    }
    sig?.let { signatureSha256(it) }
  } catch (_: Throwable) {
    null
  }

  private fun getApkSigningSha256(apkFile: File): String? = try {
    val pm = context.packageManager
    val sig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val info = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
      info?.signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
      @Suppress("DEPRECATION")
      val info = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
      @Suppress("DEPRECATION")
      info?.signatures?.firstOrNull()
    }
    sig?.let { signatureSha256(it) }
  } catch (_: Throwable) {
    null
  }

  private fun signatureSha256(signature: Signature): String =
    AppUpdateVerifier.computeSha256(signature.toByteArray())
}
