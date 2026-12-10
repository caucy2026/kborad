package org.fcitx.fcitx5.android.input.voice

import androidx.test.platform.app.InstrumentationRegistry
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.spec.SecretKeySpec

class MsftAsrTest {
    @Test fun provisioningContract() {
        val key = SecretKeySpec("public-wf-test-secret-2026".toByteArray(), "HmacSHA256")
        val nonce = byteArrayOf(1, 35, 69, 103, -119, -85, -51, -17)
        assertEquals("MTc5Mjc0MjQwMDAwMDowMTIzNDU2Nzg5YWJjZGVmOgIHMBM9bfOoW6ogx+49jMQCmkxzR/gM4TPBdQOZ1pm/",
            OverseasCredentials.signWf(key, 1792742400000, nonce))
        assertNotEquals(OverseasCredentials.signWf(key), OverseasCredentials.signWf(key))
        val mac = "02:00:00:00:10:0a"
        val payload = JSONObject().put("token", "test-uid").put("sdk_app_id", "app")
            .put("sdk_api_key", "key").put("sdk_api_secret", "secret")
        val response = JSONObject().put("macaddr", mac).put("project_id", "etoe_kboard")
            .put("code", 0).put("xunfei", payload)
        val result = OverseasCredentials.readResponse(200, response.toString(), mac)
        assertEquals("test-uid", OverseasCredentials.productionAccount(result).uid)
        assertTrue(runCatching { OverseasCredentials.readResponse(200, response.toString(), "different") }.isFailure)
        for ((status, code) in listOf(400 to -1, 401 to -2, 403 to -4, 409 to -6, 503 to -3, 503 to -5)) {
            val error = runCatching { OverseasCredentials.readResponse(status, """{"code":$code}""", mac) }.exceptionOrNull()
            assertTrue(error?.message.orEmpty().contains("$status / $code"))
        }
    }

    @Test fun fourLanguageRecordings() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val samples = instrumentation.context.assets
        val target = instrumentation.targetContext
        assumeTrue(target.assets.list("").orEmpty().contains("msft-asr-test.json"))
        assumeTrue(samples.list("audio").orEmpty().toSet().containsAll(listOf("zh.pcm", "en.pcm", "ja.pcm", "ko.pcm")))
        val expected = listOf("zh-CN" to "告别", "en-US" to "communication", "ja-JP" to "インターネット", "ko-KR" to "홍콩")
        for ((locale, word) in expected) {
            val done = CountDownLatch(1)
            var previews = 0
            var final = ""
            var error: String? = null
            val session = MsftSession(target, locale, {}, { previews++ },
                { final = it; done.countDown() }, { error = it; done.countDown() },
                samples.open("audio/${locale.substringBefore('-')}.pcm"))
            try {
                session.start()
                assertTrue("$locale timeout", done.await(50, TimeUnit.SECONDS))
                assertNull("$locale error", error)
                assertTrue("$locale partials", previews > 1)
                assertTrue("$locale final", final.contains(word, ignoreCase = true))
                if (locale == "zh-CN") {
                    assertTrue(final.contains("开始"))
                    assertEquals(final.indexOf(word), final.lastIndexOf(word))
                }
            } finally { session.cancel() }
        }
    }

    // 从扬声器播放验证音频，数据经设备真实麦克风进入录音链路。
    @Test fun microphoneLoopback() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("acoustic") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        for ((locale, word) in listOf("zh-CN" to "告别", "en-US" to "communication",
                "ja-JP" to "インターネット", "ko-KR" to "홍콩")) {
            val pcm = instrumentation.context.assets.open("audio/${locale.substringBefore('-')}.pcm").use { it.readBytes() }
            val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size).build()
            val ready = CountDownLatch(1)
            val done = CountDownLatch(1)
            var result = ""
            var failure: String? = null
            val session = MsftSession(target, locale, { ready.countDown() }, {},
                { result = it; done.countDown() }, { failure = it; ready.countDown(); done.countDown() })
            try {
                assertEquals(pcm.size, track.write(pcm, 0, pcm.size))
                session.start()
                assertTrue(ready.await(20, TimeUnit.SECONDS))
                assertNull(failure)
                track.play()
                SystemClock.sleep(pcm.size * 1000L / 32000 + 350)
                session.stop()
                assertTrue(done.await(22, TimeUnit.SECONDS))
                assertNull(failure)
                assertTrue("$locale microphone", result.contains(word, ignoreCase = true))
            } finally {
                session.cancel()
                track.release()
            }
        }
    }
}
