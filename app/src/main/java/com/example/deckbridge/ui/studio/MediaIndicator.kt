package com.example.deckbridge.ui.studio

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.deckbridge.R

internal enum class MediaIndicator(@StringRes val label: Int, val icon: ImageVector, val tint: Color) {
    MUTED(R.string.studio_muted, Icons.Filled.VolumeOff, Color(0xFFFFA1A8)),
    AUDIBLE(R.string.studio_audible, Icons.Filled.VolumeUp, Color(0xFF8CD8FF)),
    PLAYING(R.string.studio_playing, Icons.Filled.PlayArrow, Color(0xFF70E9BD)),
    PAUSED(R.string.studio_paused, Icons.Filled.Pause, Color(0xFFFFD27B)),
    STOPPED(R.string.studio_stopped, Icons.Filled.Stop, Color(0xFFD1DAE8));

    companion object {
        val background = Color(0xFF101722)

        fun playback(value: String?) = when (value) {
            "playing" -> PLAYING
            "paused" -> PAUSED
            "stopped" -> STOPPED
            else -> null
        }

        fun sound(muted: Boolean?) = when (muted) {
            true -> MUTED
            false -> AUDIBLE
            null -> null
        }
    }
}
