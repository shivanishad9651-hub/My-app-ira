package com.example.ui.components

import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.IraAnimState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class SmokeAvatarParams(
    val motionAmount: Float = 1.0f,
    val warpStrength: Float = 3.6f,
    val glowPulse: Float = 1.0f,
    val audioReactivity: Float = 1.0f,
    val breathAmount: Float = 1.0f,
    val particleCount: Int = 28
)

private val HudPanelBg = Color(0xFF06161D)
private val HudDeepTeal = Color(0xFF0E5A70)
private val HudShadowTeal = Color(0xFF134B5C)
private val HudBorderTeal = Color(0xFF1CC5C8)
private val HudAquaCyan = Color(0xFF3FC1D9)
private val HudElectricBlue = Color(0xFF38BDF8)
private val HudBrightAqua = Color(0xFF5FD3E6)
private val HudIcyWhite = Color(0xFFE8FDFF)
private val HudIcyCyan = Color(0xFFB8F2FF)

private data class HudDustParticle(
    val xFrac: Float,
    val yFrac: Float,
    val sizeDp: Float,
    val isBlurred: Boolean,
    val isBlueTinted: Boolean,
    val speed: Float,
    val swayAmp: Float,
    val riseSpan: Float,
    val phase: Float
)

private data class MeshVertexWeights(
    val u: Float,
    val v: Float,
    val edgeFade: Float,
    val faceMask: Float,
    val mouthMask: Float,
    val hairMask: Float,
    val shawlMask: Float,
    val torsoMask: Float,
    val ptPhase: Float
)

@Composable
fun SmokeAvatarPanel(
    animState: IraAnimState,
    voiceEnergy: Float,
    onToggleMic: () -> Unit,
    onPowerStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    var params by remember { mutableStateOf(SmokeAvatarParams()) }
    var showDebugSliders by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val chamferPx = with(density) { 28.dp.toPx() }
    val cornerPx = with(density) { 10.dp.toPx() }

    val panelShape = remember(chamferPx, cornerPx) {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            moveTo(chamferPx, 0f)
            lineTo(w - cornerPx, 0f)
            quadraticTo(w, 0f, w, cornerPx)
            lineTo(w, h - cornerPx)
            quadraticTo(w, h, w - cornerPx, h)
            lineTo(cornerPx, h)
            quadraticTo(0f, h, 0f, h - cornerPx)
            lineTo(0f, chamferPx)
            close()
        }
    }

    // Smooth, continuous state weights (no abrupt transitions between idle / listening / thinking / speaking)
    val listeningWeight by animateFloatAsState(
        targetValue = if (animState == IraAnimState.LISTENING) 1f else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "listening_weight"
    )
    val thinkingWeight by animateFloatAsState(
        targetValue = if (animState == IraAnimState.THINKING) 1f else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "thinking_weight"
    )
    val speakingWeight by animateFloatAsState(
        targetValue = if (animState == IraAnimState.SPEAKING) 1f else 0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "speaking_weight"
    )

    // Smoothed audio amplitude; eases back gracefully when speech ends
    val targetAudio = when (animState) {
        IraAnimState.SPEAKING -> (0.28f + voiceEnergy * 0.72f).coerceIn(0.24f, 1f)
        IraAnimState.LISTENING -> (0.14f + voiceEnergy * 0.22f).coerceIn(0.10f, 0.36f)
        IraAnimState.THINKING -> 0.14f
        IraAnimState.IDLE -> 0f
    }
    val smoothedAudio by animateFloatAsState(
        targetValue = targetAudio,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "audio_ease"
    )

    // Single monotonic animation clock based on frame delta (guaranteed seamless with zero wrap pops)
    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastMs = SystemClock.uptimeMillis()
        while (true) {
            withInfiniteAnimationFrameMillis { }
            val nowMs = SystemClock.uptimeMillis()
            val dtSec = ((nowMs - lastMs).coerceIn(0L, 50L)) / 1000f
            lastMs = nowMs

            // Subtle, organic tempo modulation: calm in idle, gently livelier during speech/listening
            val speedFactor = 1.0f +
                (speakingWeight * smoothedAudio * 0.18f * params.audioReactivity) +
                (listeningWeight * 0.08f) +
                (thinkingWeight * 0.12f)
            timeSec += dtSec * speedFactor.coerceAtMost(1.24f)
        }
    }

    // Derived seamless sine phases from continuous timeSec
    val breathPhase = sin(timeSec * (2f * PI.toFloat() / 6.0f)) // 6.0s smooth breath cycle
    val swayPhase = sin(timeSec * (2f * PI.toFloat() / 9.5f))   // 9.5s slow upper-body poise sway
    val idleGlowBreath = (sin(timeSec * (2f * PI.toFloat() / 5.2f)) + 1f) * 0.5f // 5.2s ambient glow pulse
    val bandProgress = (timeSec / 7.2f) % 1f // 7.2s continuous highlight sweep (edge-faded so wrap is invisible)
    val speechWaveProgress = (timeSec / 1.45f) % 1f // continuous speaking shimmer sweep

    val particles = remember(params.particleCount) {
        val count = params.particleCount.coerceIn(6, 40)
        List(count) { i ->
            // Distribute particles mostly around upper-left flowing hair wisps and gentle shoulder aura
            val isHairCluster = i % 3 != 0
            val xFrac = if (isHairCluster) {
                0.08f + ((i * 31) % 44) / 100f
            } else {
                0.52f + ((i * 23) % 36) / 100f
            }
            val yFrac = if (isHairCluster) {
                0.12f + ((i * 47) % 52) / 100f
            } else {
                0.22f + ((i * 39) % 58) / 100f
            }
            HudDustParticle(
                xFrac = xFrac,
                yFrac = yFrac,
                sizeDp = 1.0f + (i % 3) * 0.65f,
                isBlurred = i % 2 == 0,
                isBlueTinted = i % 3 == 1,
                speed = 0.048f + (i % 5) * 0.011f,
                swayAmp = 0.014f + (i % 4) * 0.004f,
                riseSpan = 0.065f + (i % 3) * 0.022f,
                phase = (i * 0.37f) % 1f
            )
        }
    }

    val breathAmt = params.breathAmount * params.motionAmount
    val breathScale = 1.0f +
        (0.0055f * breathPhase * breathAmt).coerceIn(-0.008f, 0.008f) +
        (0.005f * listeningWeight) +
        (0.004f * speakingWeight * smoothedAudio)
    val breathShiftPx = with(density) {
        ((1.8f * breathPhase * breathAmt) - (1.0f * listeningWeight)).dp.toPx()
    }
    val upperBodyTiltDeg = (0.38f * swayPhase * breathAmt) - (0.45f * listeningWeight)

    val infinite = rememberInfiniteTransition(label = "hud_border_wave")
    val borderBreath by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "border_breath"
    )

    Box(
        modifier = modifier
            .clip(panelShape)
            .background(HudPanelBg)
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { showDebugSliders = !showDebugSliders }
                )
            }
            .drawBehind {
                // Soft radial glow behind the figure slowly breathes and warms during listening/speaking
                val center = Offset(
                    size.width * (0.54f + 0.015f * sin(timeSec * 0.42f)),
                    size.height * (0.43f + 0.012f * cos(timeSec * 0.35f))
                )
                val glowBreath = (
                    0.06f * idleGlowBreath +
                        0.08f * listeningWeight +
                        0.13f * smoothedAudio * params.audioReactivity
                    ) * params.glowPulse
                val glowRadius = size.minDimension * (0.60f + glowBreath)
                val glowAlpha = (
                    0.44f +
                        0.07f * idleGlowBreath * params.glowPulse +
                        0.12f * listeningWeight +
                        0.20f * smoothedAudio * params.audioReactivity
                    ).coerceIn(0.36f, 0.82f)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            HudDeepTeal.copy(alpha = glowAlpha),
                            HudShadowTeal.copy(alpha = glowAlpha * 0.56f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = center
                )

                // Secondary slow atmospheric blue-cyan drift behind hair & shoulders
                val wispCenter = Offset(
                    size.width * (0.36f + 0.05f * sin(timeSec * 0.38f)),
                    size.height * (0.48f + 0.04f * cos(timeSec * 0.31f))
                )
                val wispAlpha = (0.12f + 0.06f * idleGlowBreath + 0.10f * listeningWeight) * params.glowPulse
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            HudElectricBlue.copy(alpha = wispAlpha.coerceIn(0.05f, 0.28f)),
                            Color.Transparent
                        ),
                        center = wispCenter,
                        radius = size.minDimension * 0.46f
                    ),
                    radius = size.minDimension * 0.46f,
                    center = wispCenter
                )

                // Faint dark vignette along edges
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.46f to Color.Transparent,
                            1.0f to Color(0xCC02090D)
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.48f),
                        radius = size.maxDimension * 0.74f
                    )
                )
            }
    ) {
        // Gentle portrait region with grounded lower-torso pivot, breathing, and 12x12 smooth mesh flow
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 14.dp, bottom = 56.dp, start = 14.dp, end = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.74f)
                    .padding(8.dp)
                    .aspectRatio(1f)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0.84f)
                        scaleX = breathScale
                        scaleY = breathScale
                        translationY = breathShiftPx
                        rotationZ = upperBodyTiltDeg
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        // Soft feathered edge mask so outer mist blends naturally into the dark HUD background
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black,
                                    0.64f to Color.Black,
                                    0.84f to Color.Black.copy(alpha = 0.55f),
                                    0.96f to Color.Black.copy(alpha = 0.12f),
                                    1.0f to Color.Transparent
                                ),
                                center = Offset(size.width * 0.50f, size.height * 0.48f),
                                radius = size.minDimension * 0.51f
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            ) {
                GentleCoarseMeshPortrait(
                    timeSec = timeSec,
                    smoothedAudio = smoothedAudio,
                    listeningWeight = listeningWeight,
                    idleGlowBreath = idleGlowBreath,
                    params = params,
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle additive atmospheric light layers on top of the intact portrait
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // 1. Slow travelling cyan highlight band (fades smoothly to 0 at start & end so loop is seamless)
                    val bandEnvelope = sin(bandProgress * PI.toFloat()).coerceIn(0f, 1f)
                    val bandY = size.height * (-0.1f + bandProgress * 1.2f)
                    val bandHalfH = size.height * 0.20f
                    val bandAlpha = ((0.11f + 0.05f * idleGlowBreath) * bandEnvelope * params.glowPulse)
                        .coerceIn(0f, 0.20f)
                    if (bandAlpha > 0.005f) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.5f to HudIcyCyan.copy(alpha = bandAlpha),
                                    1.0f to Color.Transparent
                                ),
                                startY = bandY - bandHalfH,
                                endY = bandY + bandHalfH
                            ),
                            blendMode = BlendMode.Plus
                        )
                    }

                    // 2. Smooth continuous speech-reactive light ripple from throat/chest along shawl folds
                    if (speakingWeight > 0.02f && smoothedAudio > 0.04f) {
                        val waveEnv = sin(speechWaveProgress * PI.toFloat()).coerceIn(0f, 1f)
                        val waveY = size.height * (0.28f + speechWaveProgress * 0.60f)
                        val waveH = size.height * 0.18f
                        val waveAlpha = (0.18f * waveEnv * smoothedAudio * speakingWeight * params.audioReactivity)
                            .coerceIn(0f, 0.24f)
                        if (waveAlpha > 0.005f) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Transparent,
                                        0.5f to HudIcyWhite.copy(alpha = waveAlpha),
                                        1.0f to Color.Transparent
                                    ),
                                    startY = waveY - waveH,
                                    endY = waveY + waveH
                                ),
                                blendMode = BlendMode.Plus
                            )
                        }
                    }

                    // 3. Soft pulsing forehead highlight (stable position, gentle luminosity)
                    val foreheadPos = Offset(size.width * 0.655f, size.height * 0.255f)
                    val foreheadAlpha = (
                        0.07f +
                            0.05f * idleGlowBreath * params.glowPulse +
                            0.07f * listeningWeight +
                            0.16f * smoothedAudio * speakingWeight * params.audioReactivity
                        ).coerceIn(0.05f, 0.32f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                HudIcyWhite.copy(alpha = foreheadAlpha),
                                HudIcyCyan.copy(alpha = foreheadAlpha * 0.45f),
                                Color.Transparent
                            ),
                            center = foreheadPos,
                            radius = size.minDimension * 0.09f
                        ),
                        radius = size.minDimension * 0.09f,
                        center = foreheadPos,
                        blendMode = BlendMode.Plus
                    )

                    // 4. Soft lip/vocal luminescence synced tightly to spoken syllable cadence
                    if (speakingWeight > 0.02f && smoothedAudio > 0.05f) {
                        val lipPos = Offset(size.width * 0.632f, size.height * 0.354f)
                        val lipAlpha = (0.17f * smoothedAudio * speakingWeight * params.audioReactivity)
                            .coerceIn(0f, 0.22f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    HudIcyWhite.copy(alpha = lipAlpha),
                                    HudIcyCyan.copy(alpha = lipAlpha * 0.42f),
                                    Color.Transparent
                                ),
                                center = lipPos,
                                radius = size.minDimension * 0.055f
                            ),
                            radius = size.minDimension * 0.055f,
                            center = lipPos,
                            blendMode = BlendMode.Plus
                        )
                    }

                    // 5. Gentle thinking aura arc shimmer when IRA is thinking
                    if (thinkingWeight > 0.02f) {
                        val thinkSweep = (timeSec * 0.65f) % 1f
                        val orbitCenter = Offset(
                            size.width * (0.50f + 0.18f * cos(thinkSweep * 2f * PI.toFloat())),
                            size.height * (0.34f + 0.12f * sin(thinkSweep * 2f * PI.toFloat()))
                        )
                        val thinkAlpha = (0.14f * thinkingWeight * (0.65f + 0.35f * idleGlowBreath))
                            .coerceIn(0f, 0.20f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    HudElectricBlue.copy(alpha = thinkAlpha),
                                    Color.Transparent
                                ),
                                center = orbitCenter,
                                radius = size.minDimension * 0.22f
                            ),
                            radius = size.minDimension * 0.22f,
                            center = orbitCenter,
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }

            // Soft additive outer glow + continuous cyan-blue floating energy particles
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glowCenter = Offset(size.width * 0.54f, size.height * 0.42f)
                val outerAlpha = (
                    0.10f +
                        0.05f * idleGlowBreath * params.glowPulse +
                        0.08f * listeningWeight +
                        0.14f * smoothedAudio * params.audioReactivity
                    ).coerceIn(0.08f, 0.34f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            HudAquaCyan.copy(alpha = outerAlpha),
                            HudDeepTeal.copy(alpha = outerAlpha * 0.55f),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = size.minDimension * (0.48f + listeningWeight * 0.04f + smoothedAudio * 0.08f)
                    ),
                    radius = size.minDimension * (0.48f + listeningWeight * 0.04f + smoothedAudio * 0.08f),
                    center = glowCenter,
                    blendMode = BlendMode.Plus
                )

                val focusPull = listeningWeight * 0.025f
                particles.forEach { p ->
                    // Continuous monotonic progress (0..1) -> zero wrap teleporting
                    val driftProgress = (timeSec * p.speed + p.phase) % 1f
                    val baseX = p.xFrac + (0.54f - p.xFrac) * focusPull
                    val swayX = sin(driftProgress * 2f * PI.toFloat() + p.phase * 6.28f) * p.swayAmp
                    val px = size.width * (baseX + swayX)
                    val py = size.height * (p.yFrac - driftProgress * p.riseSpan + p.riseSpan * 0.45f)

                    // Smooth fade-in and fade-out at lifecycle endpoints
                    val fadeInOut = sin(driftProgress * PI.toFloat()).coerceIn(0f, 1f)
                    val twinkle = (0.30f + 0.50f * ((sin(timeSec * 1.25f + p.phase * 9.0f) + 1f) * 0.5f)) *
                        fadeInOut *
                        (1.0f + listeningWeight * 0.18f + smoothedAudio * 0.25f)
                    val dotRadius = p.sizeDp.dp.toPx()
                    val coreColor = if (p.isBlueTinted) HudElectricBlue else HudIcyCyan

                    if (p.isBlurred) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    coreColor.copy(alpha = (twinkle * 0.85f).coerceAtMost(0.82f)),
                                    HudBrightAqua.copy(alpha = (twinkle * 0.30f).coerceAtMost(0.38f)),
                                    Color.Transparent
                                ),
                                center = Offset(px, py),
                                radius = dotRadius * 2.8f
                            ),
                            radius = dotRadius * 2.8f,
                            center = Offset(px, py),
                            blendMode = BlendMode.Plus
                        )
                    } else {
                        drawCircle(
                            color = HudIcyWhite.copy(alpha = (twinkle * 0.90f).coerceAtMost(0.86f)),
                            radius = dotRadius,
                            center = Offset(px, py),
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }
        }

        // Thin glowing teal border around the chamfered HUD panel
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val borderPath = Path().apply {
                moveTo(chamferPx, 1f)
                lineTo(w - cornerPx, 1f)
                quadraticTo(w - 1f, 1f, w - 1f, cornerPx)
                lineTo(w - 1f, h - cornerPx)
                quadraticTo(w - 1f, h - 1f, w - cornerPx, h - 1f)
                lineTo(cornerPx, h - 1f)
                quadraticTo(1f, h - 1f, 1f, h - cornerPx)
                lineTo(1f, chamferPx)
                close()
            }
            val borderAlpha = (0.22f + 0.12f * borderBreath * listeningWeight + smoothedAudio * 0.16f)
                .coerceIn(0.20f, 0.52f)
            drawPath(
                path = borderPath,
                color = HudBorderTeal.copy(alpha = borderAlpha),
                style = Stroke(width = 6.dp.toPx())
            )
            drawPath(
                path = borderPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        HudIcyCyan.copy(alpha = 0.85f),
                        HudBorderTeal.copy(alpha = 0.65f),
                        HudDeepTeal.copy(alpha = 0.80f)
                    )
                ),
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        // Bottom HUD status pill inside the panel
        HudBottomStatusPill(
            animState = animState,
            voiceEnergy = smoothedAudio,
            onToggleMic = onToggleMic,
            onPowerStop = onPowerStop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
        )

        // Hidden debug slider panel toggled by long-press on the avatar
        AnimatedVisibility(
            visible = showDebugSliders,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(16.dp)
        ) {
            SmokeDebugSlidersOverlay(
                params = params,
                onChange = { params = it },
                onReset = { params = SmokeAvatarParams() },
                onClose = { showDebugSliders = false }
            )
        }
    }
}

/**
 * Draws the original crisp portrait through a lightweight 12x12 mesh with precomputed spatial masks.
 * Hair, shawl, and mist gently drift in slow motion while facial features and body proportions stay locked.
 */
@Composable
private fun GentleCoarseMeshPortrait(
    timeSec: Float,
    smoothedAudio: Float,
    listeningWeight: Float,
    idleGlowBreath: Float,
    params: SmokeAvatarParams,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bitmap = remember {
        BitmapFactory.decodeResource(context.resources, R.drawable.img_ira_ethereal_spirit_1796265743564)
    }
    val meshCols = 12
    val meshRows = 12
    val vertexCount = (meshCols + 1) * (meshRows + 1)

    // Precompute all spatial vertex weights once to minimize per-frame CPU work on mobile
    val vertexWeights = remember(meshCols, meshRows) {
        ArrayList<MeshVertexWeights>(vertexCount).apply {
            for (row in 0..meshRows) {
                val v = row / meshRows.toFloat()
                for (col in 0..meshCols) {
                    val u = col / meshCols.toFloat()

                    val edgeFade = ((u - 0.04f) / 0.16f).coerceIn(0f, 1f) *
                        ((0.96f - u) / 0.16f).coerceIn(0f, 1f) *
                        ((v - 0.04f) / 0.16f).coerceIn(0f, 1f) *
                        ((0.96f - v) / 0.16f).coerceIn(0f, 1f)

                    // Face region (~0.61, 0.30) -> protected so facial features never distort
                    val fdx = (u - 0.61f) / 0.16f
                    val fdy = (v - 0.30f) / 0.18f
                    val faceDist = sqrt(fdx * fdx + fdy * fdy)
                    val faceMask = (1f - ((faceDist - 0.38f) / 0.62f).coerceIn(0f, 1f))

                    // Delicate lower-lip / chin rim (~0.63, 0.36) -> tiny synced articulation only during speech
                    val mdx = (u - 0.632f) / 0.085f
                    val mdy = (v - 0.362f) / 0.065f
                    val mouthDist = sqrt(mdx * mdx + mdy * mdy)
                    val mouthMask = (1f - mouthDist.coerceIn(0f, 1f)) * (1f - ((0.32f - v) / 0.05f).coerceIn(0f, 1f))

                    // Hair region (crown + flowing left ribbons)
                    val hairLeft = ((0.64f - u) / 0.44f).coerceIn(0f, 1f) * ((0.76f - v) / 0.56f).coerceIn(0f, 1f)
                    val hairTop = ((0.38f - v) / 0.28f).coerceIn(0f, 1f)
                    val hairMask = maxOf(hairLeft, hairTop) * (1f - faceMask)

                    // Shawl & shoulders
                    val shawlBand = (1f - (abs(v - 0.54f) / 0.20f).coerceIn(0f, 1f))
                    val shawlMask = shawlBand * (1f - faceMask) * (1f - hairMask * 0.5f)

                    // Lower torso & mist fade
                    val torsoMask = ((v - 0.58f) / 0.32f).coerceIn(0f, 1f)

                    val ptPhase = u * 4.8f + v * 6.0f
                    add(
                        MeshVertexWeights(
                            u = u,
                            v = v,
                            edgeFade = edgeFade,
                            faceMask = faceMask,
                            mouthMask = mouthMask,
                            hairMask = hairMask,
                            shawlMask = shawlMask,
                            torsoMask = torsoMask,
                            ptPhase = ptPhase
                        )
                    )
                }
            }
        }
    }

    val verts = remember { FloatArray(vertexCount * 2) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val colorMatrix = remember { ColorMatrix() }

    Canvas(modifier = modifier) {
        if (bitmap == null) return@Canvas
        val w = size.width
        val h = size.height

        // Subtle brightness pulse (idle 3-5%, listening +4%, speaking up to +16%)
        val brightnessMult = 1.0f +
            (0.042f * idleGlowBreath * params.glowPulse) +
            (0.04f * listeningWeight) +
            (0.15f * smoothedAudio * params.audioReactivity).coerceAtMost(0.16f)
        colorMatrix.setScale(brightnessMult, brightnessMult, brightnessMult, 1f)
        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)

        val speechWarpMult = 1.0f + (0.24f * smoothedAudio * params.audioReactivity).coerceAtMost(0.24f)
        val maxCapPx = (params.warpStrength.coerceAtMost(6.0f) * params.motionAmount * speechWarpMult * density)
            .coerceAtMost(6.2f * density)

        var idx = 0
        for (i in 0 until vertexWeights.size) {
            val vw = vertexWeights[i]
            val p = vw.ptPhase

            // Two-harmonic slow-motion waves so hair and mist glide organically without sudden loops
            val hairWaveX = 0.72f * sin(timeSec * 0.72f + p) + 0.28f * sin(timeSec * 0.44f + p * 1.3f)
            val hairWaveY = 0.36f * cos(timeSec * 0.58f + p * 0.85f) - 0.10f
            val shawlWaveY = sin(timeSec * 0.62f + vw.u * 5.2f + vw.v * 3.1f)
            val shawlWaveX = cos(timeSec * 0.52f + vw.v * 4.4f) * 0.42f
            val torsoWaveY = sin(timeSec * 0.66f + p) - 0.16f
            val torsoWaveX = cos(timeSec * 0.54f + vw.v * 5.4f) * 0.46f
            val faceStability = sin(timeSec * 0.9f + p) * 0.02f
            val lipArticulationPx = vw.mouthMask * (smoothedAudio * params.audioReactivity).coerceIn(0f, 1f) * 1.15f * density

            val dispX = (
                vw.hairMask * hairWaveX * 1.00f +
                    vw.shawlMask * shawlWaveX * 0.52f +
                    vw.torsoMask * torsoWaveX * 0.62f +
                    vw.faceMask * faceStability
                ) * maxCapPx * vw.edgeFade

            val dispY = (
                vw.hairMask * hairWaveY * 0.44f +
                    vw.shawlMask * shawlWaveY * 0.54f +
                    vw.torsoMask * torsoWaveY * 0.66f +
                    vw.faceMask * faceStability
                ) * maxCapPx * vw.edgeFade + lipArticulationPx

            verts[idx++] = (vw.u * w + dispX).coerceIn(0f, w)
            verts[idx++] = (vw.v * h + dispY).coerceIn(0f, h)
        }

        drawContext.canvas.nativeCanvas.drawBitmapMesh(
            bitmap,
            meshCols,
            meshRows,
            verts,
            0,
            null,
            0,
            paint
        )
    }
}

@Composable
private fun SmokeDebugSlidersOverlay(
    params: SmokeAvatarParams,
    onChange: (SmokeAvatarParams) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xEB041218),
        border = BorderStroke(1.dp, HudBorderTeal.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("smoke_debug_panel")
    ) {
        Column(
            modifier = Modifier
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Gentle Smoke Controls",
                    style = MaterialTheme.typography.titleMedium,
                    color = HudIcyWhite
                )
                Row {
                    IconButton(onClick = onReset, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset defaults",
                            tint = HudBrightAqua,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close debug sliders",
                            tint = HudIcyCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            DebugSliderRow("motionAmount", params.motionAmount, 0.2f..2.0f) {
                onChange(params.copy(motionAmount = it))
            }
            DebugSliderRow("warpStrength (px)", params.warpStrength, 0f..6.0f) {
                onChange(params.copy(warpStrength = it))
            }
            DebugSliderRow("glowPulse", params.glowPulse, 0f..2.0f) {
                onChange(params.copy(glowPulse = it))
            }
            DebugSliderRow("audioReactivity", params.audioReactivity, 0f..2.0f) {
                onChange(params.copy(audioReactivity = it))
            }
            DebugSliderRow("breathAmount", params.breathAmount, 0f..2.0f) {
                onChange(params.copy(breathAmount = it))
            }
            DebugSliderRow("particleCount", params.particleCount.toFloat(), 6f..40f) {
                onChange(params.copy(particleCount = it.roundToInt()))
            }
        }
    }
}

@Composable
private fun DebugSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = HudIcyCyan)
            Text(
                text = ((value * 10f).roundToInt() / 10f).toString(),
                style = MaterialTheme.typography.labelSmall,
                color = HudIcyWhite
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = HudIcyWhite,
                activeTrackColor = HudAquaCyan,
                inactiveTrackColor = HudShadowTeal
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun HudBottomStatusPill(
    animState: IraAnimState,
    voiceEnergy: Float,
    onToggleMic: () -> Unit,
    onPowerStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActiveAudio = animState == IraAnimState.SPEAKING || animState == IraAnimState.LISTENING
    val statusText = when (animState) {
        IraAnimState.SPEAKING -> "Ira is speaking"
        IraAnimState.LISTENING -> "listening"
        IraAnimState.THINKING -> "thinking"
        IraAnimState.IDLE -> "ready"
    }

    val infinite = rememberInfiniteTransition(label = "hud_wave")
    val waveClock by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_clock"
    )

    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xE6041117),
        border = BorderStroke(
            width = 1.dp,
            color = HudBorderTeal.copy(alpha = if (isActiveAudio) 0.72f else 0.38f)
        ),
        modifier = modifier.testTag("hud_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        if (animState == IraAnimState.LISTENING) HudAquaCyan.copy(alpha = 0.28f)
                        else HudDeepTeal.copy(alpha = 0.35f)
                    )
                    .clickable(onClick = onToggleMic)
                    .testTag("hud_pill_mic"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Toggle mic",
                    tint = if (animState == IraAnimState.LISTENING) HudIcyWhite else HudBrightAqua,
                    modifier = Modifier.size(16.dp)
                )
            }

            Canvas(
                modifier = Modifier
                    .width(22.dp)
                    .height(14.dp)
            ) {
                val barCount = 4
                val gap = size.width / (barCount * 2f - 1f)
                for (i in 0 until barCount) {
                    val x = i * gap * 2f + gap * 0.5f
                    val heightRatio = if (isActiveAudio) {
                        val wave = (sin(waveClock + i * 1.15f) + 1f) * 0.5f
                        (0.28f + wave * (0.55f + voiceEnergy * 0.35f)).coerceIn(0.22f, 1f)
                    } else {
                        0.26f
                    }
                    val halfH = (size.height * heightRatio) * 0.5f
                    val cy = size.height * 0.5f
                    drawLine(
                        color = if (isActiveAudio) HudIcyCyan else HudAquaCyan.copy(alpha = 0.65f),
                        start = Offset(x, cy - halfH),
                        end = Offset(x, cy + halfH),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = HudIcyWhite.copy(alpha = 0.92f)
            )

            Spacer(modifier = Modifier.width(2.dp))

            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPowerStop)
                    .testTag("hud_pill_power"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = "Stop or standby",
                    tint = if (animState == IraAnimState.IDLE) HudAquaCyan.copy(alpha = 0.55f) else HudIcyCyan,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
