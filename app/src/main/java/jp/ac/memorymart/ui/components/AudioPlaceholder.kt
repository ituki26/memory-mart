package jp.ac.memorymart.ui.components

import android.media.MediaPlayer
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import jp.ac.memorymart.R
import jp.ac.memorymart.ui.theme.MartDimens

/**
 * [audioUri]（端末内のファイルのパス）があれば、実際に再生する。
 * 無ければ音は出さず、ボタンは再生中の見た目に切り替わるだけ。
 */
@Composable
fun AudioPlaceholder(
    caption: String?,
    enabled: Boolean,
    showDemoLabel: Boolean,
    modifier: Modifier = Modifier,
    audioUri: String? = null,
) {
    var playing by remember { mutableStateOf(false) }
    val active = enabled && playing
    if (audioUri != null) {
        DisposableEffect(audioUri, active) {
            val player = if (active) {
                try {
                    MediaPlayer().apply {
                        setDataSource(audioUri)
                        setOnCompletionListener { playing = false }
                        prepare()
                        start()
                    }
                } catch (_: Exception) {
                    playing = false
                    null
                }
            } else {
                null
            }
            onDispose { player?.release() }
        }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!caption.isNullOrBlank()) {
            Text(
                text = caption,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Waveform(
                active = active,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp),
            )
            OutlinedButton(
                onClick = { playing = !playing },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(MartDimens.corner),
            ) {
                Text(text = stringResource(if (active) R.string.audio_stop else R.string.audio_play))
            }
        }
        if (showDemoLabel) {
            Text(
                text = stringResource(R.string.audio_demo),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Waveform(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "waveformPhase",
    )
    val accent = MaterialTheme.colorScheme.secondary
    val idle = MaterialTheme.colorScheme.outline
    val bases = floatArrayOf(
        0.35f, 0.72f, 0.46f, 0.92f, 0.55f, 0.8f,
        0.4f, 0.76f, 0.5f, 0.88f, 0.42f, 0.64f,
    )
    Canvas(modifier = modifier) {
        val bars = bases.size
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1f)
        for (index in bases.indices) {
            val wobble = if (active) {
                (phase - 0.5f) * 0.28f * if (index % 2 == 0) 1f else -1f
            } else {
                0f
            }
            val fraction = (bases[index] + wobble).coerceIn(0.18f, 1f)
            val barHeight = size.height * fraction
            drawRoundRect(
                color = if (active) accent else idle,
                topLeft = Offset(
                    x = index * (barWidth + gap),
                    y = (size.height - barHeight) / 2f,
                ),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}
