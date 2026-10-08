/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.update

import org.junit.Assert.*
import org.junit.Test

class MarketUpdatePolicyTest {
    private val pkg = "com.newlink.etoe.eboard"
    private val sha = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    private val valid = """{"status":200,"data":{"package_name":"$pkg","has_update":true,
        "version_name":"1.4.3","version_code":172,"local_version_code":162,
        "download_url":"https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk",
        "apk_sha256":"$sha","file_size_bytes":48213120,"release_notes":"Fix input"}}"""

    private fun rejected(body: String) {
        assertThrows(Exception::class.java) { MarketUpdatePolicy.parse(body, pkg, 162) }
    }

    private fun noUrl() = """{"status":200,"data":{"package_name":"$pkg","has_update":true,
        "version_name":"1.4.3","version_code":172,"local_version_code":162,
        "apk_sha256":"$sha","file_size_bytes":48213120,"release_notes":"Fix input"}}"""
    private fun noSha() = """{"status":200,"data":{"package_name":"$pkg","has_update":true,
        "version_name":"1.4.3","version_code":172,"local_version_code":162,
        "download_url":"https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk",
        "file_size_bytes":48213120,"release_notes":"Fix input"}}"""
    private fun noSize() = """{"status":200,"data":{"package_name":"$pkg","has_update":true,
        "version_name":"1.4.3","version_code":172,"local_version_code":162,
        "download_url":"https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk",
        "apk_sha256":"$sha","release_notes":"Fix input"}}"""

    @Test fun higherVersionParsedToDirectDownload() {
        val update = MarketUpdatePolicy.parse(valid, pkg, 162)!!
        assertEquals(172L, update.versionCode)
        assertEquals("https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk", update.downloadUrl)
        assertEquals(sha, update.apkSha256)
        assertEquals(48213120L, update.fileSizeBytes)
        assertEquals("Fix input", update.notes)
    }
    @Test fun newlinkSzCdnDownloadUrlAccepted() {
        val body = valid.replace(
            "https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk",
            "https://cdn.newlink-sz.com/kboard/kboard-1.4.3-172.apk"
        )
        val update = MarketUpdatePolicy.parse(body, pkg, 162)!!
        assertEquals("https://cdn.newlink-sz.com/kboard/kboard-1.4.3-172.apk", update.downloadUrl)
    }
    @Test fun newlinkSzLookalikeSuffixRejected() {
        rejected(valid.replace("https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk", "https://newlink-sz.com.evil.example/kboard/a.apk"))
    }

    @Test fun noUpdateReturnsNull() {
        assertNull(MarketUpdatePolicy.parse("""{"status":200,"data":{"package_name":"$pkg","has_update":false}}""", pkg, 162))
    }
    @Test fun businessErrorIsNotNoUpdate() = rejected(valid.replace("\"status\":200", "\"status\":400"))
    @Test fun malformedEnvelopeRejected() {
        for (body in listOf("not-json", "[]", "{}", "{\"status\":200,\"data\":null}")) rejected(body)
    }
    @Test fun wrongPackageOrPlatformRejected() {
        rejected(valid.replace(pkg, "com.other.app"))
        rejected(valid.replace("\"has_update\":true", "\"has_update\":true,\"os_type\":\"windows\""))
    }
    @Test fun sameOrLowerVersionRejectedEvenIfServerSaysUpdate() {
        rejected(valid.replace("\"version_code\":172", "\"version_code\":162"))
        rejected(valid.replace("\"version_code\":172", "\"version_code\":152"))
    }
    @Test fun unsafeDownloadUrlRejected() {
        rejected(valid.replace("https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk", "http://cdn.newlinksz.com/kboard/a.apk"))
        rejected(valid.replace("https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk", "https://evil.example/kboard/a.apk"))
        rejected(valid.replace("https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk", "https://cdn.newlinksz.com/kboard/a.zip"))
        rejected(valid.replace("https://cdn.newlinksz.com/kboard/kboard-1.4.3-172.apk", "https://cdn.newlinksz.com/kboard/a.apk#frag"))
    }
    @Test fun invalidShaOrOversizedFileRejected() {
        rejected(valid.replace(sha, "short"))
        rejected(valid.replace(sha, "zz".repeat(32)))
        rejected(valid.replace("\"file_size_bytes\":48213120", "\"file_size_bytes\":0"))
        rejected(valid.replace("\"file_size_bytes\":48213120", "\"file_size_bytes\":-1"))
    }
    @Test fun differentButPositiveFileSizeAccepted() {
        val update = MarketUpdatePolicy.parse(
            valid.replace("\"file_size_bytes\":48213120", "\"file_size_bytes\":48213119"),
            pkg, 162
        )!!
        assertEquals(48213119L, update.fileSizeBytes)
    }
    @Test fun missingDownloadFieldsRejected() {
        rejected(noUrl())
        rejected(noSha())
        rejected(noSize())
    }
    @Test fun unknownFieldsAndDecimalStringNumbersAccepted() {
        assertNotNull(MarketUpdatePolicy.parse(
            valid.replace("\"has_update\":true", "\"has_update\":true,\"app_id\":\"12\",\"future_field\":true"),
            pkg, 162
        ))
    }
    @Test fun storeFieldsNoLongerRequired() {
        val body = """{"status":200,"data":{"package_name":"$pkg","has_update":true,"version_name":"1.4.3",
            "version_code":172,"download_url":"https://cdn.newlinksz.com/kboard/a.apk","apk_sha256":"$sha",
            "file_size_bytes":100,"list_in_store":false,"deeplink":"whatever"}}"""
        assertNotNull(MarketUpdatePolicy.parse(body, pkg, 162))
    }
    @Test fun ignoredVersionStaysQuietButNextVersionPrompts() {
        assertFalse(MarketUpdatePolicy.shouldPrompt(172, 162, 172))
        assertFalse(MarketUpdatePolicy.shouldPrompt(162, 162, 0))
        assertTrue(MarketUpdatePolicy.shouldPrompt(182, 162, 172))
    }
    @Test fun failureBackoffIsBoundedAndIncreasing() {
        assertEquals(15 * 60 * 1000L, MarketUpdatePolicy.failureIntervalMs(0))
        assertTrue(MarketUpdatePolicy.failureIntervalMs(1) > MarketUpdatePolicy.failureIntervalMs(0))
        assertEquals(MarketUpdatePolicy.SUCCESS_INTERVAL_MS, MarketUpdatePolicy.failureIntervalMs(100))
    }
}
