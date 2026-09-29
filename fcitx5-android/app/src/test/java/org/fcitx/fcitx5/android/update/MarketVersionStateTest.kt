package org.fcitx.fcitx5.android.update

import org.junit.Assert.*
import org.junit.Test

class MarketVersionStateTest {
    private val update = MarketUpdate(
        versionCode = 163,
        versionName = "1.4.3",
        downloadUrl = "https://cdn.newlinksz.com/kboard/a.apk",
        apkSha256 = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
        fileSizeBytes = 10,
        notes = "",
    )
    @Test fun onlyAvailableShowsBadge() {
        assertFalse(MarketVersionState.Unknown.showBadge)
        assertFalse(MarketVersionState.Checking.showBadge)
        assertFalse(MarketVersionState.Latest.showBadge)
        assertFalse(MarketVersionState.Failed.showBadge)
        assertTrue(MarketVersionState.Available(update).showBadge)
    }
    @Test fun failureAndUnknownNeverMeanLatest() {
        assertFalse(MarketVersionState.Failed.isLatest)
        assertFalse(MarketVersionState.Unknown.isLatest)
        assertFalse(MarketVersionState.Checking.isLatest)
        assertTrue(MarketVersionState.Latest.isLatest)
    }
}
