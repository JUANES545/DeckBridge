package com.example.deckbridge.data.deck

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Read a flat archive in memory. Never extract paths, read embedded archives or trust ZIP sizes. */
internal fun readIconPack(input: InputStream, normalize: (ByteArray) -> String): Map<String, String> {
    val zip = DeckPackage.read(input, 4 * DeckPackage.LIMIT)
    val icons = linkedMapOf<String, String>()
    val valid = Regex("[A-Za-z0-9 _-]{1,64}\\.(png|svg)", RegexOption.IGNORE_CASE)
    val buffer = ByteArray(8192)
    var total = 0
    var encoded = 0
    ZipInputStream(zip.inputStream()).use { stream ->
        while (true) {
            val entry = stream.nextEntry ?: break
            require(icons.size < 32 && valid.matches(entry.name))
            val name = entry.name.substringBeforeLast('.').lowercase()
            require(name !in icons && name.isNotBlank())
            val bytes = ByteArrayOutputStream()
            while (true) {
                val count = stream.read(buffer)
                if (count == -1) break
                total += count
                if (bytes.size() + count > DeckPackage.LIMIT / 2 || total > 4 * DeckPackage.LIMIT) throw DeckPackage.Oversized()
                bytes.write(buffer, 0, count)
            }
            val icon = normalize(bytes.toByteArray())
            encoded += icon.length
            if (encoded > 2 * DeckPackage.LIMIT) throw DeckPackage.Oversized()
            icons[name] = icon
        }
    }
    require(icons.isNotEmpty())
    return icons
}
