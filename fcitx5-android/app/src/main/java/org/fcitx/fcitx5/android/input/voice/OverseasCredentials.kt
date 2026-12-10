package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.fcitx.fcitx5.android.BuildConfig
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal class OverseasAccount(val appId: String, val apiKey: String, val apiSecret: String, val uid: String)

private fun JSONObject.required(name: String): String =
    (opt(name) as? String)?.takeIf { it.isNotBlank() } ?: error("Invalid ASR credential field: $name")

internal object OverseasCredentials {
    private const val ENDPOINT = "https://www.newlinksz.cn/chat/voice/xunfei/overseas/apply"
    private const val PROJECT = "etoe_kboard"
    private val random = SecureRandom()
    private val macPattern = Regex("([0-9a-f]{2}:){5}[0-9a-f]{2}")
    private val http = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build()

    @Synchronized
    fun load(context: Context): OverseasAccount {
        if (BuildConfig.DEBUG) {
            val testConfig = try {
                context.assets.open("msft-asr-test.json").bufferedReader().use { it.readText() }
            } catch (_: FileNotFoundException) { null }
            if (testConfig != null) {
                val j = JSONObject(testConfig)
                return OverseasAccount(j.required("appId"), j.required("apiKey"), j.required("apiSecret"), j.required("uid"))
            }
        }
        val raw = Settings.Global.getString(context.contentResolver, "iflytek_params")
        val mac = raw?.let { JSONObject(it).optString("wifi_mac") }?.lowercase(Locale.ROOT).orEmpty()
        check(macPattern.matches(mac) && mac !in setOf("02:00:00:00:00:00", "00:00:00:00:00:00", "ff:ff:ff:ff:ff:ff")) {
            "ASR device MAC unavailable"
        }
        val prefs = context.getSharedPreferences("msft_asr_credentials", Context.MODE_PRIVATE)
        val cacheKey = "${context.packageName}.asr.cache"
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val stored = prefs.getString(mac, null)
        if (stored != null && keyStore.containsAlias(cacheKey)) {
            try {
                val bytes = Base64.decode(stored, Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, keyStore.getKey(cacheKey, null), GCMParameterSpec(128, bytes, 0, 12))
                cipher.updateAAD("$PROJECT/$mac".toByteArray())
                return productionAccount(JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)))
            } catch (_: GeneralSecurityException) {
                prefs.edit().remove(mac).apply()
            } catch (_: IllegalArgumentException) {
                prefs.edit().remove(mac).apply()
            }
        }
        // 已配置的设备沿用 Keystore，本批内部正式包可携带专用的领码配置。
        val signingKey = keyStore.getKey("${context.packageName}.asr.wf", null) as? SecretKey
            ?: readBatchSigningKey(context)
            ?: error("ASR provisioning not configured")
        val requestBody = JSONObject().put("project_id", PROJECT).put("macaddr", mac)
            .put("wf", signWf(signingKey)).toString().toRequestBody("application/json".toMediaType())
        // 防止 HTTP 客户端在 503 等响应后重发已经使用过的 wf。
        val singleUse = object : RequestBody() {
            override fun contentType() = requestBody.contentType()
            override fun contentLength() = requestBody.contentLength()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) = requestBody.writeTo(sink)
        }
        val req = Request.Builder().url(ENDPOINT).post(singleUse).build()
        val payload = http.newCall(req).execute().use { response ->
            readResponse(response.code, response.body?.string().orEmpty(), mac)
        }
        val account = productionAccount(payload)
        val key = keyStore.getKey(cacheKey, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(cacheKey, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD("$PROJECT/$mac".toByteArray())
        val sealed = cipher.iv + cipher.doFinal(payload.toString().toByteArray())
        check(prefs.edit().putString(mac, Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()) { "ASR credential cache failed" }
        return account
    }

    private fun readBatchSigningKey(context: Context): SecretKey? {
        if (BuildConfig.DEBUG) return null
        val bytes = try {
            context.assets.open("internal-asr/wf.key").use { it.readBytes() }
        } catch (_: FileNotFoundException) {
            return null
        }
        try {
            check(bytes.isNotEmpty() && bytes.none { it == 0.toByte() || it == 10.toByte() || it == 13.toByte() }) {
                "ASR invalid batch provisioning configuration"
            }
            return SecretKeySpec(bytes, "HmacSHA256")
        } finally {
            bytes.fill(0)
        }
    }

    // 生产 token 暂按 SDK uid 使用，服务方确认后只在此处调整。
    internal fun productionAccount(j: JSONObject) =
        OverseasAccount(j.required("sdk_app_id"), j.required("sdk_api_key"), j.required("sdk_api_secret"), j.required("token"))

    internal fun readResponse(httpStatus: Int, body: String, mac: String): JSONObject {
        val j = try { JSONObject(body) } catch (_: org.json.JSONException) { JSONObject() }
        val code = j.optInt("code", Int.MIN_VALUE)
        if (httpStatus != 200 || code != 0) {
            throw IOException("ASR provisioning HTTP $httpStatus / ${if (code == Int.MIN_VALUE) "invalid" else code}")
        }
        check(j.required("project_id") == PROJECT && j.required("macaddr").equals(mac, true)) {
            "ASR provisioning identity mismatch"
        }
        return j.getJSONObject("xunfei")
    }

    internal fun signWf(key: SecretKey, timestamp: Long = System.currentTimeMillis(),
                        randomBytes: ByteArray = ByteArray(8).also(random::nextBytes)): String {
        val nonce = randomBytes.joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
        val raw = "$timestamp:$nonce".toByteArray(Charsets.UTF_8)
        val signature = Mac.getInstance("HmacSHA256").run { init(key); doFinal(raw) }
        return Base64.encodeToString(raw + byteArrayOf(58) + signature, Base64.NO_WRAP)
    }
}
