package com.example.deckbridge.data.deck

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Xml
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.toColorInt
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.util.zip.CRC32

/** Store only scaled pixels. SVG support is deliberately limited to solid, filled paths. */
object StudioImage {
    const val PREFIX = "data:image/png;base64,"

    fun normalize(input: ByteArray, maxSide: Int): String {
        val bitmap = if (input.isPng()) {
            val info = bounds(input, 4096)
            var sample = 1
            while (maxOf(info.outWidth, info.outHeight) / sample > maxSide * 2) sample *= 2
            val image = requireNotNull(BitmapFactory.decodeByteArray(input, 0, input.size,
                BitmapFactory.Options().apply { inSampleSize = sample }))
            val ratio = minOf(1f, maxSide.toFloat() / maxOf(image.width, image.height))
            image.scale((image.width * ratio).toInt().coerceAtLeast(1),
                (image.height * ratio).toInt().coerceAtLeast(1), true)
        } else renderPaths(input, maxSide.coerceAtMost(512))
        val stream = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        require(stream.size() <= DeckPackage.LIMIT / 2)
        return PREFIX + stream.toByteArray().toByteString().base64()
    }

    private fun ByteArray.isPng() = size >= 8 && copyOfRange(0, 8).contentEquals(
        byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10),
    )

    private fun bounds(input: ByteArray, maxSide: Int): BitmapFactory.Options {
        require(input.isPng())
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(input, 0, input.size, info)
        require(info.outWidth in 1..maxSide && info.outHeight in 1..maxSide && info.outMimeType == "image/png")
        return info
    }

    fun validate(value: String, maxSide: Int) {
        require(value.startsWith(PREFIX))
        val bytes = requireNotNull(value.removePrefix(PREFIX).decodeBase64()).toByteArray()
        require(bytes.size <= DeckPackage.LIMIT / 2)
        require(bytes.isPng())
        val buffer = ByteBuffer.wrap(bytes)
        buffer.position(8)
        var data = false
        var end = false
        while (buffer.remaining() >= 12 && !end) {
            val length = buffer.int
            require(length in 0..buffer.remaining() - 8)
            val start = buffer.position()
            val type = String(bytes, start, 4, Charsets.US_ASCII)
            if (start == 12) {
                require(type == "IHDR" && length == 13)
                require(buffer.getInt(start + 4) in 1..maxSide && buffer.getInt(start + 8) in 1..maxSide)
            } else when (type) {
                "IDAT" -> data = true
                "IEND" -> end = length == 0
                "PLTE", "tRNS", "sRGB", "gAMA", "cHRM", "pHYs", "sBIT" -> Unit
                else -> error("Unsupported PNG metadata")
            }
            buffer.position(start + length + 4)
            require(CRC32().apply { update(bytes, start, length + 4) }.value.toInt() == buffer.int)
        }
        require(data && end && !buffer.hasRemaining())
    }

    fun bitmap(value: String): Bitmap {
        val bytes = requireNotNull(value.removePrefix(PREFIX).decodeBase64()).toByteArray()
        bounds(bytes, 1280)
        return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    }

    private fun renderPaths(bytes: ByteArray, side: Int): Bitmap {
        require(bytes.size <= 65536)
        val svg = bytes.toString(Charsets.UTF_8)
        require("<!" !in svg && "&" !in svg && "<?" !in svg)
        val parser = Xml.newPullParser().apply { setInput(StringReader(svg)) }
        val result = createBitmap(side, side)
        val canvas = Canvas(result)
        var paths = 0
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            require(parser.namespace in setOf("", "http://www.w3.org/2000/svg"))
            val root = parser.depth == 1
            val allowed = if (root) setOf("viewBox", "width", "height") else setOf("d", "fill")
            require((0 until parser.attributeCount).all { parser.getAttributeName(it) in allowed })
            if (root) {
                require(parser.name == "svg")
                val box = requireNotNull(parser.getAttributeValue(null, "viewBox")).trim()
                    .split(Regex("[ ,]+")).map { it.toFloat() }
                require(box.size == 4 && box.all { it in -8192f..8192f } && box[2] >= 1 && box[3] >= 1)
                val scale = side / maxOf(box[2], box[3])
                canvas.translate((side - box[2] * scale) / 2, (side - box[3] * scale) / 2)
                canvas.scale(scale, scale)
                canvas.translate(-box[0], -box[1])
            } else {
                require(parser.name == "path" && parser.depth == 2 && ++paths <= 64)
                val data = requireNotNull(parser.getAttributeValue(null, "d"))
                require(data.length <= 8192 && data.matches(Regex("[MmLlHhVvCcSsQqTtZz0-9., +\\-\\s]+")))
                require(Regex("[0-9]+").findAll(data).all { it.value.length <= 9 })
                val fill = parser.getAttributeValue(null, "fill") ?: "#FFFFFF"
                require(fill.matches(Regex("#[0-9A-Fa-f]{6}")))
                canvas.drawPath(requireNotNull(PathParser.createPathFromPathData(data)),
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill.toColorInt() })
            }
        }
        require(paths > 0)
        return result
    }
}
