package com.example.deckbridge.update

import com.example.deckbridge.logging.DeckBridgeLog
import java.io.File

internal class UpdateCache(root: File) {
    private val directory = File(root, "verified-updates")

    fun apk(info: UpdateInfo) = File(directory, "${info.sha256}.apk")

    fun verify(info: UpdateInfo, progress: (Float) -> Unit) {
        try {
            apk(info).inputStream().use { info.copyVerified(it, null, progress) }
        } catch (e: InvalidApk) {
            removeObsolete(info.sha256, null)
            throw e
        }
    }

    fun removeObsolete(digest: String?, keep: String?) {
        if (digest == null || digest == keep || !digest.matches(Regex("[a-f0-9]{64}"))) return
        val file = File(directory, "$digest.apk")
        if (file.isFile && !file.delete()) DeckBridgeLog.state("update: cannot remove obsolete APK")
    }
}
