package com.example.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ActiveOrb
import com.example.model.IraAnimState
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

private val DeepTealGlow = Color(0xFF0D9488)
private val AquaCyanGlow = Color(0xFF22D3EE)
private val IcyCyanHighlight = Color(0xFFA5F3FC)
private val MistWhiteHighlight = Color(0xFFECFEFF)

@Composable
fun IraCharacterCanvas(
    animState: IraAnimState,
    voiceEnergy: Float,
    @Suppress("UNUSED_PARAMETER") activeOrbs: Set<ActiveOrb>,
    useNewSmokeHud: Boolean = true,
    onToggleMic: () -> Unit = {},
    onPowerStop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Crossfade(
        targetState = useNewSmokeHud,
        animationSpec = tween(320),
        modifier = modifier,
        label = "avatar_mode_crossfade"
    ) { isNewMode ->
        if (isNewMode) {
            SmokeAvatarPanel(
                animState = animState,
                voiceEnergy = voiceEnergy,
                onToggleMic = onToggleMic,
                onPowerStop = onPowerStop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        } else {
            ClassicEtherealAvatar(
                animState = animState,
                voiceEnergy = voiceEnergy,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun ClassicEtherealAvatar(
    animState: IraAnimState,
    voiceEnergy: Float,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ira_classic_anim")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath"
    )

    val thinkPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "think_pulse"
    )

    val speakingWaveProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "speaking_waves"
    )

    val smoothEnergy by animateFloatAsState(
        targetValue = voiceEnergy.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 200f, dampingRatio = 0.72f),
        label = "voice_energy"
    )

    val listeningAmount by animateFloatAsState(
        targetValue = if (animState == IraAnimState.LISTENING) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "listening_amount"
    )

    val thinkingAmount by animateFloatAsState(
        targetValue = if (animState == IraAnimState.THINKING) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "thinking_amount"
    )

    val speakingAmount by animateFloatAsState(
        targetValue = if (animState == IraAnimState.SPEAKING) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "speaking_amount"
    )

    val breath = sin(breathPhase)
    val figureScale = 1.0f +
        0.008f * breath +
        0.012f * listeningAmount +
        0.010f * speakingAmount * (0.4f + smoothEnergy)
    val figureTilt = -0.7f * listeningAmount

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = min(size.width, size.height)
            val center = Offset(size.width * 0.5f, size.height * 0.48f)

            val glowStrength = (
                1.0f +
                    0.12f * breath +
                    0.30f * listeningAmount +
                    0.35f * speakingAmount +
                    0.24f * smoothEnergy * speakingAmount +
                    thinkingAmount * (0.08f + 0.36f * thinkPulse)
                ).coerceIn(0.85f, 1.85f)

            val outerRadius = minDim * (0.56f + 0.06f * listeningAmount + 0.08f * speakingAmount)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AquaCyanGlow.copy(alpha = (0.34f * glowStrength).coerceAtMost(0.58f)),
                        DeepTealGlow.copy(alpha = (0.18f * glowStrength).coerceAtMost(0.35f)),
                        Color.Transparent
                    ),
                    center = center,
                    radius = outerRadius
                ),
                radius = outerRadius,
                center = center,
                blendMode = BlendMode.Plus
            )

            if (speakingAmount > 0.02f) {
                val waveOrigin = Offset(center.x + minDim * 0.03f, center.y - minDim * 0.04f)
                for (i in 0..3) {
                    val phase = (speakingWaveProgress + i * 0.25f) % 1f
                    val radius = minDim * (0.20f + phase * (0.38f + 0.10f * smoothEnergy))
                    val alpha = (1f - phase) * (0.55f + 0.35f * smoothEnergy) * speakingAmount

                    drawCircle(
                        color = IcyCyanHighlight.copy(alpha = alpha.coerceIn(0f, 0.85f)),
                        radius = radius,
                        center = waveOrigin,
                        style = Stroke(width = (3.4f - phase * 1.6f).coerceAtLeast(1.2f)),
                        blendMode = BlendMode.Plus
                    )
                    drawCircle(
                        color = MistWhiteHighlight.copy(alpha = (alpha * 0.42f).coerceIn(0f, 0.45f)),
                        radius = radius,
                        center = waveOrigin,
                        style = Stroke(width = 8.0f * (1f - phase * 0.4f)),
                        blendMode = BlendMode.Plus
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxHeight(0.96f)
                .widthIn(max = 380.dp)
                .aspectRatio(1f)
                .graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.84f)
                    scaleX = figureScale
                    scaleY = figureScale
                    translationY = breath * 4.5f
                    rotationZ = figureTilt
                    alpha = (0.94f + 0.06f * thinkPulse * thinkingAmount).coerceIn(0.88f, 1f)
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black,
                                0.54f to Color.Black,
                                0.78f to Color.Black.copy(alpha = 0.55f),
                                0.94f to Color.Black.copy(alpha = 0.12f),
                                1.0f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.50f, size.height * 0.48f),
                            radius = size.minDimension * 0.52f
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_ira_ethereal_spirit_1796265743564),
                contentDescription = "Ira ethereal glowing cyan hologram portrait",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
