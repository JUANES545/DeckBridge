package com.example.deckbridge.update

import org.junit.Assert.*
import org.junit.Test

class UpdateSessionTest {
    private val url = "https://github.com/JUANES545/DeckBridge/releases/download/v3.0.0/DeckBridge-3.0.0.apk"
    private val release = """{"tag_name":"v3.0.0","assets":[{"browser_download_url":"$url"}]}"""
    private val info = requireNotNull(AppUpdateManager.releaseInfo(release, "2.0.1"))

    @Test fun grantingPermissionRestoresUpdateAndOnlyOneClickCanEnqueue() {
        val flow = UpdateSession()
        flow.beginCheck(false)
        flow.finishCheck(info, "")
        assertNull(flow.requestDownload(false))
        val permission = UpdateState.NeedsPermission(info)
        assertTrue(flow.launchOnce(permission))
        assertFalse(flow.launchOnce(permission))
        flow.resume(false)
        assertEquals(permission, flow.state.value)
        assertTrue(flow.launchOnce(permission))
        flow.resume(true)
        flow.resume(true)
        assertEquals(UpdateState.Available(info), flow.state.value)
        assertFalse(flow.launchOnce(permission))
        assertEquals(info, flow.requestDownload(true))
        assertNull(flow.requestDownload(true))
        flow.resume(true)
        assertTrue(flow.state.value is UpdateState.Downloading)
        flow.downloadChanged(UpdateState.Available(info, UpdateProblem.DOWNLOAD))
        assertEquals(info, flow.requestDownload(true))
    }

    @Test fun recreationRetainsPermissionOrDownloadAndDoesNotStartAnother() {
        val flow = UpdateSession()
        flow.restore(info, null, false)
        assertEquals(UpdateState.NeedsPermission(info), flow.state.value)
        flow.resume(true)
        assertEquals(UpdateState.Available(info), flow.state.value)
        flow.restore(info, 12L, true)
        assertNull(flow.requestDownload(true))
        assertFalse(flow.beginCheck(true))
        flow.downloadChanged(UpdateState.Downloading(info, 0.7f))
        flow.resume(false)
        assertEquals(UpdateState.Downloading(info, 0.7f), flow.state.value)
    }

    @Test fun manualCheckCanRecoverDismissedVersionAndReportsFailuresSeparately() {
        val flow = UpdateSession()
        flow.beginCheck(false)
        flow.finishCheck(info, "3.0.0")
        flow.resume(true)
        assertEquals(UpdateState.Dismissed, flow.state.value)
        assertTrue(flow.beginCheck(true))
        flow.checkFailed()
        assertEquals(UpdateState.CheckFailed, flow.state.value)
        assertTrue(flow.beginCheck(true))
        assertFalse(flow.beginCheck(true))
        flow.finishCheck(info, "3.0.0")
        assertEquals(UpdateState.Available(info), flow.state.value)
        flow.dismiss()
        flow.downloadChanged(UpdateState.Available(info))
        assertEquals(UpdateState.Dismissed, flow.state.value)
    }

    @Test fun invalidOrMissingApkDoesNotReportUpToDate() {
        assertNull(AppUpdateManager.releaseInfo(release, "3.0.0"))
        assertEquals(url, info.apkDownloadUrl)
        for (bad in listOf("", "http://example.org/other.apk", url.replace("v3.0.0/", "v3.0.0/../"))) {
            assertThrows(NoSuchElementException::class.java) {
                AppUpdateManager.releaseInfo(release.replace(url, bad), "2.0.1")
            }
        }
    }
}
