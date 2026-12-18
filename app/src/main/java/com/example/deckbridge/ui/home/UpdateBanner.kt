package com.example.deckbridge.ui.home

import com.example.deckbridge.ui.touchClick
import com.example.deckbridge.R
import androidx.compose.ui.res.stringResource

import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.deckbridge.update.UpdateState
import com.example.deckbridge.update.UpdateProblem

private val BannerBackground = Color(0xFF13131F)
private val BannerBorder = Color.White.copy(alpha = 0.08f)
private val BannerShape = RoundedCornerShape(16.dp)

private val ColorBlue   = Color(0xFF3D62FF)
private val ColorGreen  = Color(0xFF2EE6A0)
private val ColorAmber  = Color(0xFFFFB020)

@Composable
fun UpdateBanner(
    updateState: UpdateState,
    onUpdate: () -> Unit,
    onPermission: () -> Unit,
    onInstall: (Uri) -> Unit,
    onDismiss: (UpdateState) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Resolve per-state visuals
    val dotColor: Color
    val title: String
    val subtitle: String
    val ctaLabel: String
    val ctaColor: Color
    val ctaAction: () -> Unit
    val progress: Float?  // null = no bar, -1f = indeterminate, 0..1 = determinate

    when (updateState) {
        is UpdateState.Available -> {
            dotColor   = ColorBlue
            title      = stringResource(when (updateState.problem) {
                UpdateProblem.DOWNLOAD -> R.string.update_download_failed
                UpdateProblem.NETWORK -> R.string.update_network
                UpdateProblem.STALLED -> R.string.update_stalled
                UpdateProblem.CANCELLED -> R.string.update_cancelled
                UpdateProblem.INTEGRITY -> R.string.update_integrity
                null -> R.string.update_available
            })
            subtitle   = "v${updateState.info.latestVersion}"
            ctaLabel   = stringResource(if (updateState.problem == null) R.string.update_button else R.string.update_retry)
            ctaColor   = ColorBlue
            ctaAction  = onUpdate
            progress   = null
        }
        is UpdateState.NeedsPermission -> {
            dotColor   = ColorAmber
            title      = stringResource(if (updateState.settingsFailed) R.string.update_settings_failed else R.string.update_permission_title)
            subtitle   = stringResource(R.string.update_permission_hint)
            ctaLabel   = stringResource(R.string.update_allow)
            ctaColor   = ColorAmber
            ctaAction  = onPermission
            progress   = null
        }
        is UpdateState.Downloading -> {
            dotColor   = ColorBlue
            title      = stringResource(R.string.update_downloading, updateState.info.latestVersion)
            subtitle   = if (updateState.progress >= 0f)
                "${(updateState.progress * 100).toInt()} %"
            else
                stringResource(R.string.update_preparing)
            ctaLabel   = stringResource(R.string.update_cancel)
            ctaColor   = ColorAmber
            ctaAction  = { onDismiss(updateState) }
            progress   = updateState.progress
        }
        is UpdateState.ReadyToInstall -> {
            dotColor   = ColorGreen
            title      = stringResource(if (updateState.installFailed) R.string.update_install_failed else R.string.update_ready)
            subtitle   = "v${updateState.info.latestVersion}"
            ctaLabel   = stringResource(R.string.update_install)
            ctaColor   = ColorGreen
            ctaAction  = { onInstall(updateState.apkUri) }
            progress   = null
        }
        else -> return   // Idle / Dismissed — render nothing
    }

    // Pulsing dot for indeterminate download
    val dotAlpha = if (updateState is UpdateState.Downloading && (progress ?: 0f) < 0f) {
        val pulse by rememberInfiniteTransition(label = "update_dot_pulse").animateFloat(
            initialValue = 0.4f,
            targetValue  = 1.0f,
            animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing)),
            label = "update_dot_alpha",
        )
        pulse
    } else 1f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(BannerShape)
            .background(BannerBackground.copy(alpha = 0.97f))
            .border(1.dp, BannerBorder, BannerShape),
    ) {
        // ── Main row ─────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start  = 14.dp,
                    end    = 4.dp,
                    top    = 10.dp,
                    bottom = if (progress != null && progress >= 0f) 4.dp else 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Status dot
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = dotAlpha)),
            )
            Spacer(Modifier.width(10.dp))

            // Text block
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text     = title,
                    style    = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color    = Color.White.copy(alpha = 0.90f),
                )
                Text(
                    text     = subtitle,
                    style    = MaterialTheme.typography.bodySmall,
                    color    = Color.White.copy(alpha = 0.50f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            TextButton(
                onClick        = touchClick(ctaAction),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(
                    text       = ctaLabel,
                    color      = ctaColor,
                    style      = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Dismiss
            if (updateState !is UpdateState.Downloading) IconButton(
                onClick  = touchClick { onDismiss(updateState) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.update_dismiss),
                    tint     = Color.White.copy(alpha = 0.38f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // ── Progress bar (determinate only) ──────────────────────────────────
        if (progress != null && progress >= 0f) {
            LinearProgressIndicator(
                progress    = { progress },
                modifier    = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 10.dp),
                color       = ColorBlue,
                trackColor  = Color.White.copy(alpha = 0.10f),
                strokeCap   = StrokeCap.Round,
            )
        }
    }
}
