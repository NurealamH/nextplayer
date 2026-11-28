package dev.anilbeesetti.nextplayer.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayerButton
import dev.anilbeesetti.nextplayer.feature.player.state.LockedTapEvent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val KIDS_BURST_COLORS = listOf(
    Color(0xFF2196F3),
    Color(0xFFFFCA28),
    Color(0xFFEC407A),
    Color(0xFF26A69A),
    Color(0xFFAB47BC),
    Color(0xFF66BB6A),
)

@Composable
fun PlayerLockedControls(
    onUnlockControls: () -> Unit,
    modifier: Modifier = Modifier,
    unlockButtonModifier: Modifier = Modifier,
    lastLockedTap: LockedTapEvent? = null,
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (lastLockedTap != null) {
            KidsLockTapFeedback(tapEvent = lastLockedTap)
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(
                    top = 24.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlayerButton(
                modifier = unlockButtonModifier,
                containerColor = Color.Black.copy(alpha = 0.65f),
                onClick = onUnlockControls,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lock),
                    contentDescription = stringResource(R.string.controls_unlock),
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.55f),
            ) {
                Text(
                    text = stringResource(R.string.kids_lock_tap_to_unlock),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(
                        horizontal = 12.dp,
                        vertical = 6.dp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun KidsLockTapFeedback(tapEvent: LockedTapEvent) {
    val progress = remember(tapEvent.id) { Animatable(0f) }

    LaunchedEffect(tapEvent.id) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 700,
                easing = FastOutSlowInEasing,
            ),
        )
    }

    val p = progress.value
    if (p >= 1f) return

    val alpha = (1f - p).coerceIn(
        0f,
        1f,
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(
            x = tapEvent.x,
            y = tapEvent.y,
        )
        val maxRadius = 64.dp.toPx()

        drawCircle(
            color = Color(0xFF2196F3).copy(alpha = alpha * 0.7f),
            radius = 12.dp.toPx() + maxRadius * p,
            center = center,
            style = Stroke(width = 3.dp.toPx() * (1f - p * 0.5f)),
        )

        KIDS_BURST_COLORS.forEachIndexed { index, color ->
            val angle = (index * (2 * PI / KIDS_BURST_COLORS.size)).toFloat()
            val distance = 14.dp.toPx() + maxRadius * 1.15f * p
            val dotCenter = Offset(
                x = center.x + cos(angle) * distance,
                y = center.y + sin(angle) * distance,
            )
            drawCircle(
                color = color.copy(alpha = alpha),
                radius = 5.dp.toPx() * (1f - p * 0.4f),
                center = dotCenter,
            )
        }
    }
}
