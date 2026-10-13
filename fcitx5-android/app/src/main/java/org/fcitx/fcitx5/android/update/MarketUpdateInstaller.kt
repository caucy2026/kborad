/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Direct self-update: download from a validated HTTPS URL, verify exact size, SHA-256, and the
 * trusted platform signature, then install through a PackageInstaller session. The default path
 * surfaces the system confirmation when the installer requests one; if that path fails, a silent
 * re-install is attempted (which works for a privileged/system-signed package). Failures never
 * touch the currently installed keyboard.
 */
object MarketUpdateInstaller {
    /** KBoard platform/formal signing key fingerprint. See AGENTS.md and repository-root debug.keystore. */
    private const val TRUSTED_SIGNER_SHA256 = "c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8"

    private const val INSTALL_TIMEOUT_MS = 5L * 60L * 1000L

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
            val part = File(context.cacheDir, "${target.name}.part")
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
            } catch (t: Throwable) {
                Timber.w(t, "KBoard update download/verify failed: url=%s target=%s", update.downloadUrl, target.name)
                throw t
            } finally {
                // Any leftover .part file means the download/verification failed or was cancelled.
                if (part.exists()) part.delete()
            }
        }

    /** Default install: PackageInstaller session, surfacing the system confirmation when asked. */
    suspend fun install(context: Context, apk: File): Unit =
        doInstall(context, apk, showConfirmation = true)

    /** Silent install: PackageInstaller session that ignores the confirmation request. */
    suspend fun silentInstall(context: Context, apk: File): Unit =
        doInstall(context, apk, showConfirmation = false)

    private suspend fun doInstall(context: Context, apk: File, showConfirmation: Boolean) {
        val installer = context.packageManager.packageInstaller
        val sessionId = installer.createSession(buildSessionParams(context))
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite(apk.name, 0, apk.length()).use { out ->
                    apk.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val status = commitAndAwait(context, session, sessionId, showConfirmation)
                when (status) {
                    PackageInstaller.STATUS_SUCCESS ->
                        Timber.i("KBoard update install committed: session=%d silent=%b", sessionId, !showConfirmation)
                    PackageInstaller.STATUS_PENDING_USER_ACTION ->
                        Timber.i("KBoard update install left pending: session=%d", sessionId)
                    else -> throw IllegalStateException("install_failed status=$status")
                }
            }
        } catch (timeout: TimeoutCancellationException) {
            runCatching { installer.abandonSession(sessionId) }
            Timber.w(timeout, "KBoard update install timed out: session=%d", sessionId)
            throw IllegalStateException("install_timeout")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            Timber.w(ex, "KBoard update install failed via PackageInstaller: session=%d", sessionId)
            throw ex
        }
    }

    private fun buildSessionParams(context: Context): PackageInstaller.SessionParams =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setInstallerPackageName(context.packageName)
            }
        }

    private suspend fun commitAndAwait(
        context: Context,
        session: PackageInstaller.Session,
        sessionId: Int,
        showConfirmation: Boolean
    ): Int = withTimeout(INSTALL_TIMEOUT_MS) {
        suspendCancellableCoroutine { cont ->
            val action = context.packageName + ".UPDATE_RESULT." + SystemClock.elapsedRealtimeNanos()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val status = intent?.getIntExtra(
                        PackageInstaller.EXTRA_STATUS,
                        PackageInstaller.STATUS_FAILURE
                    ) ?: PackageInstaller.STATUS_FAILURE
                    val statusMessage = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        if (showConfirmation) {
                            // Default path: surface the system confirmation and keep listening for
                            // the final SUCCESS/FAILURE.
                            Timber.i("KBoard update install pending user action: session=%d", sessionId)
                            if (!launchSystemConfirmation(context, sessionId)) {
                                runCatching { context.unregisterReceiver(this) }
                                if (cont.isActive) cont.resume(PackageInstaller.STATUS_FAILURE)
                            }
                        } else {
                            // Silent path: never surface a dialog; keep waiting for the final result.
                            Timber.i("KBoard update silent install awaiting final result: session=%d", sessionId)
                        }
                        return
                    }
                    Timber.i("KBoard update install result: session=%d status=%d message=%s", sessionId, status, statusMessage)
                    runCatching { context.unregisterReceiver(this) }
                    if (cont.isActive) cont.resume(status)
                }
            }
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            cont.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
            val pending = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching { session.commit(pending.intentSender) }
                .onFailure { ex ->
                    runCatching { context.unregisterReceiver(receiver) }
                    if (cont.isActive) cont.resume(PackageInstaller.STATUS_FAILURE)
                    Timber.w(ex, "KBoard update install commit failed to start: session=%d", sessionId)
                }
        }
    }

    /** Show the system install confirmation for a prepared session. */
    private fun launchSystemConfirmation(context: Context, sessionId: Int): Boolean {
        val confirm = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            putExtra("android.content.pm.extra.SESSION_ID", sessionId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return try {
            context.startActivity(confirm)
            Timber.i("KBoard update confirmation shown: session=%d", sessionId)
            true
        } catch (ex: Exception) {
            Timber.w(ex, "KBoard update confirmation activity unavailable: session=%d", sessionId)
            false
        }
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
