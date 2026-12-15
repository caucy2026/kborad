package org.fcitx.fcitx5.android.input.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import org.fcitx.fcitx5.android.BuildConfig
import timber.log.Timber
import java.io.InputStream
import java.io.IOException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

// SDK、录音和识别回调统一串行；UI 由调用方切回主线程并校验会话编号。
internal class MsftSession(
    private val context: Context,
    private val locale: String,
    private val listening: () -> Unit,
    private val preview: (String) -> Unit,
    private val complete: (String) -> Unit,
    private val error: (String) -> Unit,
    private val pcm: InputStream? = null
) {
    companion object {
        private val worker = ScheduledThreadPoolExecutor(1) { task -> Thread(task, "KBoard-MSFT-ASR") }
            .apply { removeOnCancelPolicy = true }
        private var initialized = false
        private var owner: MsftSession? = null
        private const val FRAME = 1280
    }

    @Volatile private var cancelled = false
    @Volatile private var stopRequested = false
    private var ended = false
    private var finishing = false
    private var sdk: MsftAsr? = null
    private var mic: AudioRecord? = null
    private var sid = ""
    private val sentences = StringBuilder()
    private val frame = ByteArray(FRAME)
    private var recordedBytes = 0L
    private var peak = 0
    private var nextFrameAt = 0L
    private var timeout: java.util.concurrent.ScheduledFuture<*>? = null

    private val listener = object : MsftAsr.Listener {
        override fun result(status: Int, text: String, sid: String?) {
            worker.execute {
                if (ended || cancelled) return@execute
                if (!sid.isNullOrBlank()) this@MsftSession.sid = sid
                when (status) {
                    1 -> preview(sentences.toString() + text)
                    0, 2 -> {
                        sentences.append(text)
                        preview(sentences.toString())
                    }
                    3 -> {
                        val result = sentences.toString()
                        release(abort = false)
                        if (result.isBlank()) error("no speech detected") else complete(result)
                    }
                }
            }
        }
        override fun error(code: Int, sid: String?) {
            worker.execute {
                if (!sid.isNullOrBlank()) this@MsftSession.sid = sid
                fail("MSFT onError code=$code")
            }
        }
    }

    fun start() = worker.execute {
        if (cancelled) { release(true); return@execute }
        try {
            require(VoiceInputLanguage.entries.any { it.localeTag == locale }) { "MSFT unsupported language" }
            check(owner == null) { "MSFT busy" }
            owner = this
            if (!initialized) {
                val account = OverseasCredentials.load(context)
                if (cancelled) { release(true); return@execute }
                checkCode("init", MsftAsr.init(context, account))
                initialized = true
            }
            if (cancelled) { release(true); return@execute }
            val recognizer = MsftAsr()
            sdk = recognizer
            checkCode("start", recognizer.start(locale, listener))
            if (cancelled) { release(true); return@execute }
            if (pcm == null) startMicrophone()
            Timber.i("MSFT listening locale=%s", locale)
            listening()
            nextFrameAt = SystemClock.elapsedRealtime()
            worker.execute(::pump)
        } catch (e: Exception) {
            val detail = e.message.orEmpty()
            val safe = if (detail.startsWith("ASR ") || detail.startsWith("MSFT ")) detail else e.javaClass.simpleName
            fail("MSFT startup: $safe")
        } catch (_: LinkageError) {
            fail("MSFT SDK unavailable for this ABI")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicrophone() {
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val min = AudioRecord.getMinBufferSize(16000, channel, encoding)
        check(min > 0) { "MSFT microphone buffer=$min" }
        val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, channel, encoding, maxOf(min, FRAME * 4))
        mic = recorder
        check(recorder.state == AudioRecord.STATE_INITIALIZED) { "MSFT microphone init failed" }
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "MSFT microphone start failed" }
    }

    private fun pump() {
        if (ended || cancelled || stopRequested || finishing) return
        try {
            val n = pcm?.read(frame) ?: mic!!.read(frame, 0, FRAME)
            if (n == -1 && pcm != null) { finishInput(); return }
            check(n > 0 && n % 2 == 0) { "MSFT audio read=$n" }
            if (cancelled) return
            if (BuildConfig.DEBUG && mic != null) {
                recordedBytes += n
                for (i in 0 until n step 2) {
                    val sample = (frame[i].toInt() and 255) or (frame[i + 1].toInt() shl 8)
                    peak = maxOf(peak, kotlin.math.abs(sample))
                }
            }
            checkCode("write", sdk!!.write(if (n == FRAME) frame else frame.copyOf(n)))
            if (pcm == null) worker.execute(::pump)
            else {
                nextFrameAt += n * 1000L / 32000
                worker.schedule(::pump, maxOf(0L, nextFrameAt - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS)
            }
        } catch (e: Exception) {
            fail(e.message?.takeIf { it.startsWith("MSFT ") } ?: "MSFT audio ${e.javaClass.simpleName}")
        }
    }

    fun stop() {
        stopRequested = true
        worker.execute(::finishInput)
    }

    private fun finishInput() {
        if (ended || cancelled || finishing) return
        finishing = true
        releaseMic()
        try {
            sdk?.finish()
            timeout = worker.schedule({ fail("MSFT final timeout") }, if (pcm == null) 20L else 25L, TimeUnit.SECONDS)
        } catch (e: Exception) { fail("MSFT stop ${e.javaClass.simpleName}") }
    }

    fun cancel() {
        cancelled = true
        worker.execute { release(true) }
    }

    private fun checkCode(stage: String, code: Int) {
        if (code != 0) throw IOException("MSFT $stage code=$code")
    }

    private fun fail(detail: String) {
        if (ended) return
        release(true)
        if (cancelled) return
        val message = if (sid.isEmpty()) detail else "$detail sid=$sid"
        Timber.w("%s", message)
        error(message)
    }

    private fun releaseMic() {
        mic?.let {
            if (BuildConfig.DEBUG) Timber.i("MSFT microphone locale=%s bytes=%d peak=%d", locale, recordedBytes, peak)
            runCatching { it.stop() }
            it.release()
        }
        mic = null
    }

    private fun release(abort: Boolean) {
        if (ended) return
        ended = true
        timeout?.cancel(false)
        releaseMic()
        runCatching { pcm?.close() }
        if (abort) runCatching { sdk?.cancel() }
        sdk = null
        if (owner === this) owner = null
    }
}
