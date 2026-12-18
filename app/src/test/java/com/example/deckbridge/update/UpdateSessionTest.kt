package com.example.deckbridge.update

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateSessionTest {
    @get:Rule val temporary = TemporaryFolder()
    private val url = "https://github.com/JUANES545/DeckBridge/releases/download/v3.0.0/DeckBridge-3.0.0.apk"
    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val release = """{"tag_name":"v3.0.0","assets":[{"browser_download_url":"$url","id":123,"size":3,"digest":"sha256:$digest"}]}"""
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
        flow.downloadChanged(flow.state.value as UpdateState.Downloading, UpdateState.Available(info, UpdateProblem.DOWNLOAD))
        assertEquals(info, flow.requestDownload(true))
    }

    @Test fun recreationRetainsPermissionOrDownloadAndDoesNotStartAnother() {
        val flow = UpdateSession()
        flow.restore(info, false)
        assertEquals(UpdateState.NeedsPermission(info), flow.state.value)
        flow.resume(true)
        assertEquals(UpdateState.Available(info), flow.state.value)
        assertEquals(info, flow.requestDownload(true))
        assertNull(flow.requestDownload(true))
        assertFalse(flow.beginCheck(true))
        val progress = (flow.state.value as UpdateState.Downloading).copy(progress = 0.7f)
        flow.downloadChanged(progress, progress)
        flow.resume(false)
        assertEquals(progress, flow.state.value)
    }

    @Test fun stalledLegacyDownloadCanBeCancelledAndRetriedOnce() {
        val flow = UpdateSession()
        flow.restore(info, true, UpdateProblem.STALLED)
        assertEquals(UpdateState.Available(info, UpdateProblem.STALLED), flow.state.value)
        assertEquals(info, flow.requestDownload(true))
        val first = flow.state.value as UpdateState.Downloading
        assertTrue(flow.cancelDownload(first))
        assertFalse(flow.cancelDownload(first))
        flow.downloadChanged(first, first.copy(progress = 0.9f))
        assertEquals(UpdateState.Available(info, UpdateProblem.CANCELLED), flow.state.value)
        assertEquals(info, flow.requestDownload(true))
        assertNull(flow.requestDownload(true))
        assertFalse(flow.cancelDownload(first))
        val second = flow.state.value as UpdateState.Downloading
        flow.downloadChanged(first, UpdateState.Available(info, UpdateProblem.DOWNLOAD))
        assertEquals(second, flow.state.value)
        flow.downloadChanged(second, second.copy(progress = 0.2f))
        assertTrue(flow.cancelDownload(second))
    }

    @Test fun cacheCleanupOnlyRemovesTheKnownObsoleteApk() {
        val root = temporary.root
        val cache = UpdateCache(root)
        val old = cache.apk(info)
        old.parentFile!!.mkdirs()
        old.writeText("abc")
        val newer = cache.apk(info.copy(sha256 = "1".repeat(64))).apply { writeText("new") }
        val profile = File(root, "shared-profiles").apply { mkdir() }.resolve(old.name).apply { writeText("profile") }
        val partial = File(root, "deckbridge-update.part").apply { writeText("new transfer") }
        cache.removeObsolete("../shared-profiles/$digest", null)
        cache.removeObsolete(digest, digest)
        assertTrue(old.exists())
        cache.removeObsolete(digest, newer.nameWithoutExtension)
        assertFalse(old.exists())
        assertTrue(listOf(newer, profile, partial).all { it.exists() })
        cache.removeObsolete(newer.nameWithoutExtension, null)
        assertFalse(newer.exists())
    }

    @Test fun corruptCacheIsDiscardedAndReverificationAcceptsAReplacement() {
        val cache = UpdateCache(temporary.root)
        val file = cache.apk(info)
        file.parentFile!!.mkdirs()
        file.writeText("bad")
        assertThrows(InvalidApk::class.java) { cache.verify(info) {} }
        assertFalse(file.exists())
        file.writeText("abc")
        cache.verify(info) {}
        assertTrue(file.exists())
    }

    @Test fun onlyCompleteMatchingBytesCanReachInstaller() {
        assertEquals("https://api.github.com/repos/JUANES545/DeckBridge/releases/assets/123", info.assetUrl)
        val out = java.io.ByteArrayOutputStream()
        info.copyVerified("abc".byteInputStream(), out) {}
        assertEquals("abc", out.toString())
        for (bad in listOf("ab", "abd", "abcd")) {
            assertThrows(InvalidApk::class.java) { info.copyVerified(bad.byteInputStream(), out) {} }
        }
        for (bad in listOf(release.replace(digest, ""), release.replace("sha256:", "md5:"), release.replace("\"size\":3", "\"size\":0"))) {
            assertThrows(IllegalArgumentException::class.java) { AppUpdateManager.releaseInfo(bad, "2.0.1") }
        }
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
        flow.downloadChanged(UpdateState.Downloading(info, 0f, 1), UpdateState.Available(info))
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
