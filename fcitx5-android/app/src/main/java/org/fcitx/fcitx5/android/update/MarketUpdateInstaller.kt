/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Direct self-update: download from a validated HTTPS URL, verify exact size, SHA-256, and the
 * trusted platform signature, then hand the verified APK to the system installer. Failures never
 * touch the currently installed keyboard.
 */
object MarketUpdateInstaller {
    /** KBoard platform/formal signing key fingerprint. See AGENTS.md and repository-root debug.keystore. */
    private const val TRUSTED_SIGNER_SHA256 = "c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun download(context: Context, update: MarketUpdate, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val target = File(context.cacheDir, "kboard-update-${update.versionCode}.apk")
            val part = File(context.cacheDir, "$target.name.part")
            part.delete()
            try {
                val request = Request.Builder().url(update.downloadUrl).get().build()
                client.newCall(request).execute().use { response ->
                    require(response.isSuccessful) { "http_error" }
                    val body = response.body ?: error("empty_body")
                    require(body.contentLength() <= update.fileSizeBytes) { "size_mismatch" }
                    part.outputStream().buffered().use { out ->
                        body.byteStream().use { input ->
                            val bytes = ByteArray(DEFAULT_BUFFER_SIZE)
                            var downloaded = 0L
                            while (true) {
                                val read = input.read(bytes)
                                if (read == -1) break
                                out.write(bytes, 0, read)
                                downloaded += read
                                require(downloaded <= update.fileSizeBytes) { "size_mismatch" }
                                val known = body.contentLength()
                                if (known > 0) {
                                    onProgress(((downloaded * 100L) / known).toInt().coerceIn(0, 100))
                                }
                            }
                        }
                    }
                }
                require(part.length() == update.fileSizeBytes) { "size_mismatch" }
                require(sha256(part) == update.apkSha256) { "sha256_mismatch" }
                verifyApkSignature(context, part)
                target.delete()
                check(part.renameTo(target)) { "rename_failed" }
                Timber.i("KBoard update APK verified and staged: %s", target.name)
                target
            } finally {
                // Any leftover .part file means the download/verification failed or was cancelled.
                if (part.exists()) part.delete()
            }
        }

    /** Launch the system package installer; before that, make sure installation is allowed. */
    fun launchSystemInstall(context: Context, apk: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settings)
            throw IllegalStateException("install_permission_required")
        }
        val uri = try {
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", apk)
        } catch (unavailable: IllegalArgumentException) {
            Timber.w(unavailable, "KBoard FileProvider unavailable")
            throw IllegalStateException("fileprovider_unavailable")
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = uri
            type = "application/vnd.android.package-archive"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        Timber.i("KBoard update handed to system installer: %s", apk.name)
    }

    @Suppress("DEPRECATION")
    private fun verifyApkSignature(context: Context, apk: File) {
        val pm = context.packageManager
        val digest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageArchiveInfo(
                apk.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES
            ) ?: error("signature_invalid")
            val signature = info.signingInfo?.apkContentsSigners?.firstOrNull()
                ?: info.signatures?.firstOrNull()
                ?: error("signature_invalid")
            sha256(signature.toByteArray())
        } else {
            val info = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
                ?: error("signature_invalid")
            val signature = info.signatures?.firstOrNull() ?: error("signature_invalid")
            sha256(signature.toByteArray())
        }
        require(digest == TRUSTED_SIGNER_SHA256) { "signature_invalid" }
    }

    private fun sha256(file: File): String =
        file.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
