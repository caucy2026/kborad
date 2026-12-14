/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import timber.log.Timber
import java.net.URLEncoder
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import kotlin.math.max

class IflytekAsrClient(
    private val context: Context,
    private val onStateChanged: (State) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onPartial: (String) -> Unit = {},
    private val onAudioLevel: ((Float) -> Unit)? = null
) {

    enum class State { Idle, Starting, Listening, Finishing }

    private data class Params(
        val token: String,
        val appId: String,
        val apiKey: String,
        val authId: String,
        val wifiMac: String,
        val sn: String,
        val systemVersion: String
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var state = State.Idle
        private set

    @Volatile
    private var generation = 0
    private class Segment(val number: Int) {
        val transcript = AsrTranscript()
        var socket: WebSocket? = null
        var ready = false
        var endSent = false
        var serverFinished = false
        var clauseEnded = false
        var done = false
        var firstVoiceAt = 0L
        var firstPreview = true
    }

    private var authCall: AsrAuthRequest? = null
    private var startupTimeout: Runnable? = null
    @Volatile private var startedAt = 0L
    private var audioRecord: AudioRecord? = null
    private var bufferStartupAudio = false
    private val segments = mutableListOf<Segment>()
    private val pause = AsrSpeechPause()
    private val pendingAudio = ArrayDeque<ByteString>()
    private var pendingBytes = 0
    private var replaying = false
    private var retrySplitAfter = 0L
    private var holdParams: Params? = null

    @Synchronized
    fun start(bufferWhileStarting: Boolean = false) {
        if (state != State.Idle) return
        val params = runCatching { readParams() }.getOrElse {
            fail("missing or invalid iflytek_params")
            return
        }
        val session = ++generation
        holdParams = params
        bufferStartupAudio = bufferWhileStarting
        startedAt = SystemClock.elapsedRealtime()
        updateState(State.Starting)
        if (bufferWhileStarting && !startMic(session)) return
        openSegment(params, session)
    }

    private fun openSegment(params: Params, session: Int) {
        val segment = Segment(segments.size + 1)
        segments.add(segment)
        pause.reset()
        trace(session, "segment_open n=${segment.number}")
        clearStartupTimeout()
        startupTimeout = Runnable {
            synchronized(this) {
                if (isCurrent(session) && !segment.ready && !segment.done) {
                    segmentFailed(segment, session, "speech startup timeout")
                }
            }
        }.also { mainHandler.postDelayed(it, STARTUP_TIMEOUT_MS) }
        authenticate(params, session, segment)
    }

    @Synchronized
    fun stop() {
        if (state == State.Idle || state == State.Finishing) return
        if (state == State.Starting && !bufferStartupAudio) {
            cancel()
            return
        }
        updateState(State.Finishing)
        stopAudio()
        val session = generation
        val segment = segments.lastOrNull() ?: return
        if (segments.all { it.done }) {
            finish(combinedText())
            return
        }
        if (segment.ready && !replaying) sendEnd(segment, session)
        mainHandler.postDelayed({
            synchronized(this) {
                if (isCurrent(session) && state == State.Finishing) finish(combinedText())
            }
        }, FINAL_TIMEOUT_MS + if (segment.ready) 0L else STARTUP_TIMEOUT_MS)
    }

    @Synchronized
    fun cancel() {
        generation++
        clearSession()
        updateState(State.Idle)
    }

    private fun readParams(): Params {
        val raw = Settings.Global.getString(context.contentResolver, SETTINGS_KEY)
            ?: error("iflytek_params is unavailable")
        val json = JSONObject(raw)
        fun required(name: String) = json.optString(name).takeIf { it.isNotBlank() }
            ?: error("iflytek_params.$name is missing")
        return Params(
            required("token"),
            required("app_id"),
            required("api_key"),
            required("auth_id"),
            required("wifi_mac").uppercase(),
            json.optString("sn").ifBlank { "QUALMETA-${required("wifi_mac").uppercase()}" },
            json.optString("system_version").ifBlank { "V1.0.1.2:2026-06-02:V1.4.4" }
        )
    }

    private fun authenticate(params: Params, session: Int, segment: Segment) {
        authCall = AsrAuthRequest(AUTH_CLIENT, request = {
            val body = JSONObject()
                .put("xiriSn", params.wifiMac)
                .put("license", params.token)
                .put("channel", "NEWLINK01")
                .put("devicewifiMac", params.wifiMac)
                .put("deviceMac", params.wifiMac)
                .put("sn", params.sn)
                .put("clientVersion", params.systemVersion)
                .put("timestamp", System.currentTimeMillis().toString())
                .toString()
                .toRequestBody(JSON_MEDIA_TYPE)
            Request.Builder().url(AUTH_URL).post(body)
                .tag(NetworkTrace::class.java, NetworkTrace { trace(session, it) }).build()
        }, complete = { result ->
            synchronized(this) {
                if (isCurrent(session) && segment === segments.lastOrNull() && !segment.done) {
                    authCall = null
                    result.fold(onSuccess = { response ->
                        val json = runCatching { JSONObject(response.body) }.getOrNull()
                        when {
                            response.code !in 200..299 -> segmentFailed(segment, session, "authentication HTTP ${response.code}")
                            json == null -> segmentFailed(segment, session, "invalid authentication response")
                            json.optString("code") != "00000" ||
                                json.optJSONObject("data")?.optInt("status", -1) != 0 ->
                                segmentFailed(segment, session, "authentication rejected")
                            else -> {
                                trace(session, "authentication_succeeded")
                                connectWebSocket(params, session, segment)
                            }
                        }
                    }, onFailure = {
                        // Do not log exception messages/URLs: they can contain credentials.
                        segmentFailed(segment, session, when (it) {
                            is java.net.UnknownServiceException -> "network security policy"
                            is SecurityException -> "INTERNET permission denied"
                            else -> "authentication network timeout or connection failure"
                        })
                    })
                }
            }
        }, trace = { trace(session, it) }).also { it.start() }
    }

    @Synchronized
    private fun connectWebSocket(params: Params, session: Int, segment: Segment) {
        if (!isCurrent(session) || segment.done) return
        val curTime = (System.currentTimeMillis() / 1000).toString()
        val param = JSONObject()
            .put("result_level", "complete")
            .put("interact_mode", "continuous")
            .put("auth_id", params.authId)
            .put("data_type", "audio")
            .put("aue", "raw")
            .put("scene", "main")
            .put("sample_rate", "16000")
            .put("dwa", "wpgs")
            .put("cloud_vad_eos", "60000")
            .toString()
        val encodedParam = Base64.encodeToString(param.toByteArray(), Base64.NO_WRAP)
        val checksum = sha256(params.apiKey + curTime + encodedParam)
        val url = "$WS_URL?appid=${params.appId}&checksum=$checksum&curtime=$curTime" +
            "&param=${URLEncoder.encode(encodedParam, Charsets.UTF_8.name())}&signtype=sha256"
        val request = Request.Builder()
            .url(url)
            .header("Origin", WS_ORIGIN)
            .build()
        trace(session, "websocket_connecting")
        segment.socket = WS_CLIENT.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trace(session, "websocket_open")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                synchronized(this@IflytekAsrClient) {
                    if (!isCurrent(session) || segment.done) return
                    val json = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrElse {
                        segmentFailed(segment, session, "invalid recognition response")
                        return
                    }
                    val code = (json["code"] as? JsonPrimitive)?.intOrNull ?: 0
                    if (code != 0) {
                        val reason = (json["desc"] as? JsonPrimitive)?.content ?: "recognition error $code"
                        segmentFailed(segment, session, reason)
                        return
                    }
                    when ((json["action"] as? JsonPrimitive)?.content) {
                        "started" -> segmentReady(segment, session)
                        "result" -> {
                            val data = json["data"] as? JsonObject ?: return
                            val sub = (data["sub"] as? JsonPrimitive)?.content
                            if (sub == null || sub == "iat") {
                                segment.clauseEnded = data.flag("is_last") || data.flag("is_finish") ||
                                    (data["text"] as? JsonObject)?.flag("ls") == true
                            }
                            if (segment.transcript.accept(data) != null) {
                                val receivedAt = SystemClock.elapsedRealtime()
                                val first = segment.firstPreview
                                segment.firstPreview = false
                                if (first && segment.firstVoiceAt != 0L) {
                                    trace(session, "first_partial n=${segment.number} voiceToResultMs=${receivedAt - segment.firstVoiceAt}")
                                }
                                publishPartial(combinedText(), if (first) receivedAt else null, segment.number)
                            }
                            if (data.flag("is_finish")) {
                                segment.serverFinished = true
                                if (segment.endSent) completeSegment(segment)
                            }
                        }
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                synchronized(this@IflytekAsrClient) {
                    if (isCurrent(session) && !segment.done) {
                        segmentFailed(segment, session, when (t) {
                            is java.net.UnknownServiceException -> "network security policy"
                            is SecurityException -> "INTERNET permission denied"
                            else -> "failed to connect WebSocket"
                        })
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                synchronized(this@IflytekAsrClient) {
                    if (!isCurrent(session) || segment.done) return
                    webSocket.close(code, null)
                    if (segment.endSent || segment !== segments.lastOrNull() ||
                        (code == 1000 && segment.serverFinished)) completeSegment(segment)
                    else segmentFailed(segment, session, "WebSocket closed before recognition completed")
                }
            }
        })
    }

    private fun segmentReady(segment: Segment, session: Int) {
        if (segment.ready || segment !== segments.lastOrNull()) return
        segment.ready = true
        clearStartupTimeout()
        trace(session, "websocket_started n=${segment.number}")
        // The old stream stays available until its replacement has really started.
        segments.getOrNull(segments.lastIndex - 1)?.let { sendEnd(it, session) }
        if (state == State.Starting) {
            if (audioRecord == null && !startMic(session)) return
            updateState(State.Listening)
        }
        drainAudio(segment, session)
    }

    private fun sendEnd(segment: Segment, session: Int) {
        if (segment.endSent || segment.done) return
        segment.endSent = true
        if (segment.socket?.send(END_FLAG) != true) {
            segmentFailed(segment, session, "recognition end send failed")
            return
        }
        mainHandler.postDelayed({
            synchronized(this) {
                if (isCurrent(session) && !segment.done) completeSegment(segment)
            }
        }, FINAL_TIMEOUT_MS)
    }

    private fun completeSegment(segment: Segment) {
        segment.done = true
        segment.socket?.close(1000, null)
        segment.socket = null
        if (state == State.Finishing && segments.all { it.done }) finish(combinedText())
    }

    private fun segmentFailed(segment: Segment, session: Int, message: String) {
        if (segment !== segments.lastOrNull()) {
            completeSegment(segment)
            return
        }
        val previous = segments.getOrNull(segments.lastIndex - 1)
        if (!segment.ready && previous?.ready == true && !previous.endSent && !previous.done) {
            // A speculative handshake failed. All audio since the cut is still in pendingAudio.
            clearStartupTimeout()
            authCall?.cancel()
            authCall = null
            segment.done = true
            segment.socket?.cancel()
            segments.removeAt(segments.lastIndex)
            pause.reset()
            retrySplitAfter = SystemClock.elapsedRealtime() + STARTUP_TIMEOUT_MS
            trace(session, "segment_fallback n=${segment.number}")
            drainAudio(previous, session)
        } else if (isEmptyVoiceResult(message) && (segment.endSent ||
            (segment.ready && segment.number > 1 && segment.transcript.text.isEmpty()))) {
            // A warm stream may time out in silence. Keep earlier words and the live recorder.
            completeSegment(segment)
        } else {
            fail(message)
        }
    }

    private fun combinedText() = segments.joinToString("") { it.transcript.text }

    private fun bufferAudio(frame: ByteString) {
        pendingAudio.addLast(frame)
        pendingBytes += frame.size
        if (pendingBytes > MAX_STARTUP_AUDIO_BYTES) fail("recognition audio buffer full")
    }

    private fun drainAudio(segment: Segment, session: Int) {
        if (!isCurrent(session) || segment !== segments.lastOrNull() || segment.done) return
        val frame = pendingAudio.pollFirst()
        if (frame == null) {
            replaying = false
            if (state == State.Finishing) sendEnd(segment, session)
            return
        }
        replaying = true
        pendingBytes -= frame.size
        if (segment.socket?.send(frame) != true) {
            segmentFailed(segment, session, "recognition audio send failed")
            return
        }
        // Catch up at twice real time, preserving frame order and a bounded send cadence.
        mainHandler.postDelayed({ synchronized(this) { drainAudio(segment, session) } },
            (frame.size * 1000L / (SAMPLE_RATE * 4)).coerceAtLeast(1L))
    }

    @SuppressLint("MissingPermission")
    private fun startMic(session: Int): Boolean {
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT)
        val recorder = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, max(AUDIO_CHUNK_BYTES, minBuffer))
        } catch (_: RuntimeException) {
            fail("microphone unavailable")
            return false
        }
        audioRecord = recorder
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            fail("microphone initialization failed")
            return false
        }
        try {
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        } catch (_: RuntimeException) {
            fail("microphone start failed")
            return false
        }
        trace(session, "microphone_started")
        Thread({
            val pcm = ByteArray(AUDIO_CHUNK_BYTES)
            while (true) {
                val count = runCatching { recorder.read(pcm, 0, pcm.size) }.getOrDefault(-1)
                synchronized(this) {
                    if (!isCurrent(session) || audioRecord !== recorder) return@Thread
                    if (count < 0) {
                        fail("audio stream failed")
                        return@Thread
                    }
                    if (count > 0) audioFrame(pcm, count, session)
                }
            }
        }, "iflytek-asr-audio").start()
        return true
    }

    private fun audioFrame(pcm: ByteArray, count: Int, session: Int) {
        val segment = segments.lastOrNull() ?: return
        val level = voiceAudioLevel(pcm, count)
        val now = SystemClock.elapsedRealtime()
        val frame = pcm.toByteString(0, count)
        publishAudioLevel(session, level)
        if (segment.done) {
            // A normal server end during a hold can leave the mic waiting for another phrase.
            // Retain the lead-in so the local onset estimate cannot clip a quiet first syllable.
            bufferAudio(frame)
            if (level >= 0.16f) holdParams?.let { openSegment(it, session) }
            else while (pendingBytes > SAMPLE_RATE * 2 / 4) pendingBytes -= pendingAudio.removeFirst().size
            return
        }
        if (level >= 0.30f && segment.firstVoiceAt == 0L) segment.firstVoiceAt = now
        if (!segment.ready || replaying) {
            bufferAudio(frame)
            return
        }
        if (segment.socket?.send(frame) != true) {
            segmentFailed(segment, session, "recognition audio send failed")
            return
        }
        if (state == State.Listening && now >= retrySplitAfter &&
            pause.afterFrame(level, count, segment.transcript.text.isNotBlank(), segment.clauseEnded)) {
            holdParams?.let { openSegment(it, session) }
        }
    }

    @Synchronized
    private fun finish(text: String) {
        generation++
        val callbackGeneration = generation
        clearSession()
        updateState(State.Idle)
        mainHandler.post {
            if (generation == callbackGeneration) {
                if (text.isNotBlank()) onFinal(text) else onError("no speech detected")
            }
        }
    }

    @Synchronized
    private fun fail(message: String) {
        Timber.w("iFlytek ASR: $message")
        generation++
        val callbackGeneration = generation
        clearSession()
        updateState(State.Idle)
        mainHandler.post { if (generation == callbackGeneration) onError(message) }
    }

    private fun clearSession() {
        clearStartupTimeout()
        authCall?.cancel()
        authCall = null
        stopAudio()
        segments.forEach { it.socket?.cancel() }
        segments.clear()
        pendingAudio.clear()
        pendingBytes = 0
        replaying = false
        retrySplitAfter = 0L
        pause.reset()
        holdParams = null
    }

    private fun stopAudio() {
        val recorder = audioRecord
        audioRecord = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
    }

    @Synchronized
    private fun isCurrent(session: Int) = session == generation && state != State.Idle

    private fun clearStartupTimeout() {
        startupTimeout?.let { mainHandler.removeCallbacks(it) }
        startupTimeout = null
    }

    private fun trace(session: Int, stage: String) {
        // Network EventListener callbacks must not wait for the session lock: cancel()
        // holds it while cancelling the underlying socket. Timing logs are observational.
        if (session == generation && state != State.Idle) {
            Timber.i("iFlytek ASR session=$session stage=$stage elapsedMs=${SystemClock.elapsedRealtime() - startedAt}")
        }
    }

    private fun updateState(newState: State) {
        state = newState
        val callbackGeneration = generation
        mainHandler.post {
            if (generation == callbackGeneration && state == newState) {
                onStateChanged(newState)
            }
        }
    }

    private fun publishPartial(text: String, receivedAt: Long?, segment: Int) {
        val callbackGeneration = generation
        mainHandler.post {
            if (isCurrent(callbackGeneration)) {
                onPartial(text)
                if (receivedAt != null) trace(callbackGeneration,
                    "partial_delivered n=$segment mainQueueMs=${SystemClock.elapsedRealtime() - receivedAt}")
            }
        }
    }

    private fun publishAudioLevel(session: Int, level: Float) {
        val callback = onAudioLevel ?: return
        val sampledAt = SystemClock.uptimeMillis()
        mainHandler.post {
            if (isCurrent(session) && state == State.Listening &&
                SystemClock.uptimeMillis() - sampledAt < 150L
            ) {
                callback(level)
            }
        }
    }

    private fun sha256(input: String) = MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private companion object {
        const val SETTINGS_KEY = "iflytek_params"
        const val AUTH_URL = "http://api.voice.gskiot.com/voice-api/voice/auth"
        const val WS_URL = "ws://wsapi.xfyun.cn/v1/aiui"
        const val WS_ORIGIN = "http://wsapi.xfyun.cn"
        const val SAMPLE_RATE = 16000
        // v1 latency tune: 1600B @16k/16bit/mono ~= 50ms per packet.
        const val AUDIO_CHUNK_BYTES = 1600
        const val MAX_STARTUP_AUDIO_BYTES = SAMPLE_RATE * 2 * 10
        const val FINAL_TIMEOUT_MS = 5000L
        const val STARTUP_TIMEOUT_MS = 8000L
        val END_FLAG = "--end--".encodeUtf8()
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        // Reusable but independent transports, as in the desktop assistant. A short,
        // whole-call deadline covers response-body stalls as well as connection stalls.
        val AUTH_CLIENT = newAsrAuthHttpClient(2500)
            .newBuilder()
            .eventListenerFactory { call -> AuthEvents(call.request().tag(NetworkTrace::class.java)) }
            .build()
        val WS_CLIENT = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private class NetworkTrace(val report: (String) -> Unit)

    private class AuthEvents(private val trace: NetworkTrace?) : EventListener() {
        override fun dnsStart(call: Call, domainName: String) { trace?.report?.invoke("auth_dns_start") }
        override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
            trace?.report?.invoke("auth_dns_end")
        }
        override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
            trace?.report?.invoke("auth_connect_start")
        }
        override fun requestHeadersStart(call: Call) { trace?.report?.invoke("auth_request_start") }
        override fun responseHeadersStart(call: Call) { trace?.report?.invoke("auth_response_start") }
        override fun responseHeadersEnd(call: Call, response: Response) {
            trace?.report?.invoke("auth_response_headers=${response.code}")
        }
        override fun responseBodyEnd(call: Call, byteCount: Long) { trace?.report?.invoke("auth_body_end") }
    }
}
