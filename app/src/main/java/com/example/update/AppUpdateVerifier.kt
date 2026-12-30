package com.example.update

import com.example.model.UpdateManifest
import com.example.sync.SyncJson
import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.security.MessageDigest

/**
 * Pure-Kotlin tamper-proof verification logic for CineSync GitHub Release auto-updates:
 * 1) Strict HTTPS URL allowlist restricted to official GitHub release hosts
 * 2) Exact SHA-256 hex digest match (constant-time comparison)
 * 3) Exact signing certificate SHA-256 fingerprint match
 */
object AppUpdateVerifier {

  private val ALLOWED_HOSTS = setOf(
    "github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
    "github-releases.githubusercontent.com",
  )

  private val SHA256_REGEX = Regex("^[a-fA-F0-9]{64}$")

  fun isValidGitHubReleaseUrl(url: String): Boolean {
    return try {
      val trimmed = url.trim()
      if (trimmed.isEmpty()) return false
      val uri = URI(trimmed)
      val scheme = uri.scheme?.lowercase() ?: return false
      val host = uri.host?.lowercase() ?: return false
      val path = uri.path.orEmpty()
      scheme == "https" &&
        host in ALLOWED_HOSTS &&
        !path.contains("..") &&
        uri.userInfo == null
    } catch (_: Throwable) {
      false
    }
  }

  fun parseVersionJson(rawJson: String): UpdateManifest? {
    val map = SyncJson.parseFlatObject(rawJson) ?: return null
    val code = when (val v = map["versionCode"]) {
      is Long -> v.toInt()
      is Int -> v
      is Double -> v.toInt()
      else -> return null
    }
    val name = map["versionName"] as? String ?: return null
    val apkUrl = map["apkUrl"] as? String ?: return null
    val sha = (map["sha256"] as? String)?.trim()?.lowercase() ?: return null
    val notes = map["notes"] as? String ?: ""

    if (code <= 0 || name.isBlank() || !SHA256_REGEX.matches(sha)) return null
    if (!isValidGitHubReleaseUrl(apkUrl)) return null
    return UpdateManifest(
      versionCode = code,
      versionName = name,
      apkUrl = apkUrl,
      sha256 = sha,
      notes = notes,
    )
  }

  fun isSha256Match(expectedHex: String, actualHex: String): Boolean {
    val e = expectedHex.trim().lowercase()
    val a = actualHex.trim().lowercase()
    if (!SHA256_REGEX.matches(e) || !SHA256_REGEX.matches(a)) return false
    return MessageDigest.isEqual(e.toByteArray(Charsets.US_ASCII), a.toByteArray(Charsets.US_ASCII))
  }

  fun isCertificateFingerprintMatch(installedHex: String, apkHex: String): Boolean {
    val normInstalled = installedHex.replace(":", "").trim().lowercase()
    val normApk = apkHex.replace(":", "").trim().lowercase()
    if (!SHA256_REGEX.matches(normInstalled) || !SHA256_REGEX.matches(normApk)) return false
    return MessageDigest.isEqual(
      normInstalled.toByteArray(Charsets.US_ASCII),
      normApk.toByteArray(Charsets.US_ASCII),
    )
  }

  fun computeSha256(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }

  fun computeSha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { input ->
      val buffer = ByteArray(16 * 1024)
      while (true) {
        val read = input.read(buffer)
        if (read <= 0) break
        md.update(buffer, 0, read)
      }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
  }

  fun isNewerVersion(installedCode: Int, candidateCode: Int): Boolean = candidateCode > installedCode
}
