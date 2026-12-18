package com.example.deckbridge.data.deck

import com.example.deckbridge.domain.deck.DeckBackdrop
import com.example.deckbridge.domain.deck.DeckGridActionKind
import com.example.deckbridge.domain.deck.DeckGridButtonPersisted
import com.example.deckbridge.domain.deck.DeckGridLayoutPersisted
import com.example.deckbridge.domain.deck.DeckMultiPageSurface
import com.example.deckbridge.domain.deck.DeckStep
import com.example.deckbridge.domain.model.DeckButtonIntent
import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.StreamReadConstraints
import okio.buffer
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID

/** Portable data is an allowlisted projection, never a dump of Android preferences. */
object DeckPackage {
    class UnsupportedVersion : IllegalArgumentException()
    class InvalidGrid : IllegalArgumentException()
    class Oversized : IllegalArgumentException()
    const val LIMIT = 1024 * 1024
    private val id = Regex("[a-zA-Z0-9_-]{1,64}")
    private val color = Regex("#[a-fA-F0-9]{6}")
    private val parser = JsonFactory().apply {
        enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(16).maxNumberLength(10).build())
    }

    fun read(input: InputStream, limit: Int = LIMIT): ByteArray = input.source().buffer().use {
        if (it.request(limit.toLong() + 1)) throw Oversized()
        it.readByteArray()
    }

    fun encode(surface: DeckMultiPageSurface): ByteArray {
        val json = JSONObject().put("format", "deckbridge").put("version", 1)
            .put("name", surface.profileName).put("deck", JSONObject(DeckGridLayoutJson.encodeMultiPage(surface)))
        return json.toString().toByteArray().also { require(it.size <= LIMIT) }
    }

    fun decode(bytes: ByteArray): DeckMultiPageSurface {
        require(bytes.size in 1..LIMIT)
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        parser.createParser(text).use {
            require(it.nextToken() == com.fasterxml.jackson.core.JsonToken.START_OBJECT)
            it.skipChildren()
            require(it.nextToken() == null)
        }
        val root = JSONObject(text)
        require(root.get("format") == "deckbridge")
        if (root.get("version") != 1) throw UnsupportedVersion()
        val name = root.get("name") as? String ?: error("Missing name")
        require(name.isNotBlank() && name.length <= 64)
        val deck = root.getJSONObject("deck")
        if (deck.get("schemaVersion") != 4) throw UnsupportedVersion()
        if (!deck.has("profileName")) deck.put("profileName", name)
        if (!deck.has("style")) deck.put("style", JSONObject()
            .put("theme", "OBSIDIAN").put("textSize", 14).put("backdrop", "GRID").put("immersive", false))
        val pages = deck.getJSONArray("pages")
        require(pages.length() in 1..10)
        repeat(pages.length()) {
            val page = pages.getJSONObject(it)
            if (!page.has("columns")) page.put("columns", 3)
            if (!page.has("rows")) page.put("rows", 3)
            val columns = page.optInt("columns")
            val rows = page.optInt("rows")
            if (columns !in 1..6 || rows !in 1..6 || page.optJSONArray("buttons")?.length() != columns * rows) {
                throw InvalidGrid()
            }
            val cells = page.getJSONArray("buttons")
            repeat(cells.length()) { i ->
                val cell = cells.getJSONObject(i)
                if (cell.opt("toggle") == false) cell.remove("toggle")
                cell.optJSONObject("gestures")?.let { gestures ->
                    gestures.keys().forEach { key ->
                        val steps = gestures.getJSONArray(key)
                        require(steps.length() in 1..8)
                        repeat(steps.length()) { n ->
                            val step = steps.getJSONObject(n)
                            if (step.opt("repeat") == 1) step.remove("repeat")
                        }
                    }
                }
            }
        }
        val surface = DeckGridLayoutJson.decodeProfile(deck)
        require(surface.profileName == name && surface.style.textSize in 10..24)
        require(surface.style.backdrop != DeckBackdrop.IMAGE || surface.style.image != null)
        surface.style.image?.let { StudioImage.validate(it, 1280) }
        val ids = mutableSetOf<String>()
        for (grid in surface.pages.pages) {
            require(grid.name.orEmpty().length <= 64)
            for (button in grid.buttons) {
                require(id.matches(button.id) && !button.id.startsWith("audio_") && ids.add(button.id))
                require(button.label.length <= 100 && button.subtitle.length <= 200)
                require(button.color == null || color.matches(button.color))
                require(button.activeColor == null || color.matches(button.activeColor))
                button.folderPageId?.let { anchor ->
                    require(button.gestures.isEmpty() && !button.toggle && surface.pages.pages.any { other ->
                        other !== grid && other.buttons.any { it.id == anchor }
                    })
                }
                val keys = button.gestures.keys
                require(button.toggle == ("alternate" in keys) && (!button.toggle || "tap" in keys))
                if ("press" in keys || "release" in keys) require(keys.all { it == "press" || it == "release" })
                button.iconToken?.let {
                    if (!id.matches(it)) StudioImage.validate(it, 256)
                }
                validatePayload(button.kind, button.payload)
                val checked = if (button.kind == DeckGridActionKind.NOOP) button.copy(label = "_") else button
                require(DeckGridEditValidator.validate(checked) == null)
                button.gestures.forEach { (gesture, steps) ->
                    require(gesture in setOf("tap", "double", "long", "alternate", "press", "release"))
                    validateSteps(steps)
                }
            }
        }
        val knobIds = listOf("knob_top", "knob_middle", "knob_bottom")
        surface.knobs.sortedKnobs().forEachIndexed { index, knob ->
            require(knob.id == knobIds[index] && knob.label.length <= 100 && knob.subtitle.length <= 200)
            require(knob.iconToken == null || id.matches(knob.iconToken))
            require(DeckKnobEditValidator.validate(knob) == null)
            listOf(knob.rotateCcw, knob.rotateCw, knob.press).forEach { validatePayload(it.kind, it.payload) }
        }
        // The legacy decoder is deliberately lenient. Reject coercions, dropped keys and repairs on import.
        require(sameJson(root, JSONObject(encode(surface).toString(Charsets.UTF_8))))
        return surface
    }

    fun decodeForAndroid(bytes: ByteArray): DeckMultiPageSurface = decode(bytes).also { deck ->
        deck.style.image?.let { StudioImage.bitmap(it).recycle() }
        deck.pages.pages.forEach { grid ->
            grid.buttons.forEach { button ->
                button.iconToken?.takeIf { it.startsWith(StudioImage.PREFIX) }?.let { StudioImage.bitmap(it).recycle() }
            }
        }
    }

    private fun sameJson(a: Any, b: Any): Boolean = when {
        a is JSONObject && b is JSONObject -> a.length() == b.length() &&
            a.keys().asSequence().all { b.has(it) && sameJson(a.get(it), b.get(it)) }
        a is JSONArray && b is JSONArray -> a.length() == b.length() &&
            (0 until a.length()).all { sameJson(a.get(it), b.get(it)) }
        else -> a == b
    }

    private fun validatePayload(kind: DeckGridActionKind, payload: Map<String, String>) {
        if (kind == DeckGridActionKind.TEXT) {
            require(payload.keys == setOf("literal") && payload.getValue("literal").length <= 2000)
        } else require(payload.isEmpty())
    }

    fun validateSteps(steps: List<DeckStep>) {
        require(steps.size in 1..8 && steps.all { it.waitMs in 0..5000 && it.repeat in 1..4 })
        require(steps.sumOf { it.repeat } <= 8 && steps.sumOf { it.waitMs * it.repeat } <= 15000)
        steps.forEach { step ->
            require(step.condition == null || step.condition in setOf("muted", "unmuted", "playing", "paused"))
            require(listOfNotNull(step.appId, step.hotkeyId, step.volume).size == if (step.external) 1 else 0)
            when (step.intentId) {
                "studio.app_launch" -> require(id.matches(step.appId.orEmpty()))
                "studio.obs_hotkey" -> require(id.matches(step.hotkeyId.orEmpty()))
                "studio.volume_set" -> require(step.volume in 0..100)
                else -> when (DeckGridIntentCodec.intentFromId(step.intentId, emptyMap())) {
                    is DeckButtonIntent.KeyboardChord, is DeckButtonIntent.SystemMedia, is DeckButtonIntent.SingleKey -> Unit
                    else -> error("Unsupported sequence action")
                }
            }
        }
    }
}

private fun emptyButton(index: Int) = DeckGridButtonPersisted(
    "btn_${UUID.randomUUID()}", index, "", "", DeckGridActionKind.NOOP, DeckButtonIntent.Noop.intentId,
)

internal fun emptyPage() = DeckGridLayoutPersisted(List(DeckGridLayoutPersisted.GRID_SLOT_COUNT, ::emptyButton))

fun DeckGridLayoutPersisted.resizeGrid(width: Int, height: Int): DeckGridLayoutPersisted {
    require(width in 1..DeckGridLayoutPersisted.MAX_SIDE && height in 1..DeckGridLayoutPersisted.MAX_SIDE)
    val ordered = sortedButtons()
    return copy(columns = width, rows = height, buttons = List(width * height) { index ->
        ordered.getOrNull(index) ?: emptyButton(index)
    })
}

fun DeckGridLayoutPersisted.swapButtons(from: Int, to: Int): DeckGridLayoutPersisted {
    val cells = sortedButtons().toMutableList()
    val moved = cells[from]
    cells[from] = cells[to].copy(sortIndex = from)
    cells[to] = moved.copy(sortIndex = to)
    return copy(buttons = cells)
}

fun DeckGridLayoutPersisted.pasteButton(index: Int, source: DeckGridButtonPersisted): DeckGridLayoutPersisted =
    copy(buttons = sortedButtons().mapIndexed { i, target ->
        if (i == index) source.copy(id = target.id, sortIndex = i) else target
    })
