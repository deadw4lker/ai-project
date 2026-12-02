package com.voiceguard.app.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient

/**
 * Security & network utilities for salted identifier hashing, HTTPS validation,
 * connectivity checks, and optional OkHttp TLS certificate pinning.
 */
object SecurityUtils {

  fun hashIdentifier(rawValue: String, salt: String): String {
    val normalized = rawValue.trim().lowercase()
    val digest = MessageDigest.getInstance("SHA-256")
      .digest("$salt:$normalized".toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  fun isValidBackendUrl(url: String, requireHttpsOnly: Boolean): Boolean {
    val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val scheme = parsed.scheme?.lowercase() ?: return false
    val host = parsed.host?.lowercase() ?: return false
    if (host.isBlank()) return false
    if (requireHttpsOnly) return scheme == "https"
    return scheme == "https" || scheme == "http"
  }

  fun isLocalDevHost(url: String): Boolean {
    val host = runCatching { URI(url.trim()).host?.lowercase() }.getOrNull() ?: return false
    return host == "10.0.2.2" ||
      host == "localhost" ||
      host == "127.0.0.1" ||
      host.startsWith("192.168.") ||
      host.startsWith("10.")
  }

  fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  fun buildOkHttpClient(
    baseUrl: String,
    certPinSha256: String?
  ): OkHttpClient {
    val builder = OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .writeTimeout(25, TimeUnit.SECONDS)

    val pin = certPinSha256?.trim().orEmpty()
    val host = runCatching { URI(baseUrl.trim()).host }.getOrNull()
    if (pin.startsWith("sha256/") && !host.isNullOrBlank()) {
      builder.certificatePinner(
        CertificatePinner.Builder()
          .add(host, pin)
          .build()
      )
    }
    return builder.build()
  }
}
