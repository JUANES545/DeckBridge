package com.example.deckbridge.domain.model

import com.example.deckbridge.R

/** Named chords, never arbitrary key lists supplied by a profile. */
enum class StudioShortcut(val label: Int, private val letter: String, private val shift: Boolean = false) {
    VSCODE_PALETTE(R.string.studio_palette, "p", true),
    VSCODE_QUICK_OPEN(R.string.studio_quick_open, "p"),
    VSCODE_SIDEBAR(R.string.studio_sidebar, "b"),
    DISCORD_MUTE(R.string.studio_mic, "m", true),
    DISCORD_DEAFEN(R.string.studio_deafen, "d", true),
    DISCORD_SWITCH(R.string.studio_switch, "k"),
    PREMIERE_CUT(R.string.studio_cut, "k"),
    PREMIERE_EXPORT(R.string.studio_export_media, "m"),
    PREMIERE_SAVE(R.string.studio_save_project, "s");

    val intentId = "deck.intent.${name.lowercase()}"

    fun keys(platform: HostPlatform) = buildList {
        add(if (platform == HostPlatform.MAC) "cmd" else "ctrl")
        if (shift) add("shift")
        add(letter)
    }

    companion object {
        private val catalog = entries.associateBy { it.intentId }
        fun find(id: String) = catalog[id]
    }
}
