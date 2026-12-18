package com.example.deckbridge.update

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

data class UpdateInfo(
    val latestVersion: String,
    val apkDownloadUrl: String,
    val releaseUrl: String,
    val assetId: Long,
    val size: Long,
    val sha256: String,
) {
    init {
        require(assetId > 0 && size in 1..256L * 1024 * 1024 && sha256.matches(Regex("[a-f0-9]{64}")))
    }

    val assetUrl get() = "https://api.github.com/repos/JUANES545/DeckBridge/releases/assets/$assetId"

    internal fun copyVerified(input: InputStream, output: OutputStream?, progress: (Float) -> Unit) {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        var percent = -1L
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            total += count
            if (total > size) throw InvalidApk()
            hash.update(buffer, 0, count)
            output?.write(buffer, 0, count)
            if (total * 100 / size != percent) {
                percent = total * 100 / size
                progress(total.toFloat() / size)
            }
        }
        if (total != size || hash.digest().joinToString("") { "%02x".format(it) } != sha256) throw InvalidApk()
    }
}

internal class InvalidApk : IOException()
