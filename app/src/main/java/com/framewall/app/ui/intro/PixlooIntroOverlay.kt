package com.framewall.app.ui.intro

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.airbnb.lottie.RenderMode
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import com.framewall.app.R
import com.framewall.app.data.media.ThumbnailLoader
import com.framewall.app.ui.theme.PixlooFontFamily
import com.framewall.app.ui.theme.PixlooPorcelainBackdrop
import com.framewall.app.ui.theme.PixlooTheme
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * Unhurried 2.35s 4-Act Cinematic Flagship Intro harmonized with Warm Porcelain (#FAF3EE),
 * Plus Jakarta Sans typography, 60 FPS vector Lottie brackets/halo/loop ring, and real tactile
 * 3D Polaroid cards behind the Pixloo mascot badge.
 */
@Composable
fun PixlooIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    previewPhotoUris: List<String> = emptyList(),
    thumbnailLoader: ThumbnailLoader? = null,
    onExitProgressChanged: (Float) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val colors = PixlooTheme.colors

    val foregroundBitmap = remember(context) {
        runCatching {
            val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_foreground)
                ?: ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
            drawable?.toBitmap(324, 324)?.asImageBitmap()
        }.getOrNull()
    }

    val leftPhotoUri = previewPhotoUris.getOrNull(0)
    val rightPhotoUri = previewPhotoUris.getOrNull(1) ?: leftPhotoUri

    var leftPolaroidBmp by remember { mutableStateOf<Bitmap?>(null) }
    var rightPolaroidBmp by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(leftPhotoUri, rightPhotoUri, thumbnailLoader) {
        if (thumbnailLoader == null) return@LaunchedEffect
        if (leftPhotoUri != null && leftPolaroidBmp == null) {
            leftPolaroidBmp = thumbnailLoader.loadThumbnail(leftPhotoUri, sizePx = 180)
        }
        if (rightPhotoUri != null && rightPolaroidBmp == null) {
            rightPolaroidBmp = thumbnailLoader.loadThumbnail(rightPhotoUri, sizePx = 180)
        }
    }

    val compositionResult = rememberLottieComposition(
        spec = LottieCompositionSpec.RawRes(R.raw.pixloo_intro),
    )

    val loadedComposition = compositionResult.value
    LaunchedEffect(loadedComposition) {
        if (loadedComposition != null) {
            Log.d(
                TAG,
                "composition_loaded durationMs=${loadedComposition.duration.toInt()} layers=${loadedComposition.layers.size}",
            )
        }
    }

    var timelineMs by remember { mutableFloatStateOf(0f) }
    var tapSkipRequested by remember { mutableStateOf(false) }
    var tapSkipProgress by remember { mutableFloatStateOf(0f) }
    var finishedDispatched by remember { mutableStateOf(false) }

    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnExitProgress by rememberUpdatedState(onExitProgressChanged)

    fun finishOnce() {
        if (!finishedDispatched) {
            finishedDispatched = true
            currentOnExitProgress(1f)
            currentOnFinished()
        }
    }

    // Hard safety watchdog guarantees intro exits cleanly even if Choreographer pauses.
    LaunchedEffect(Unit) {
        delay(3_200L)
        if (!finishedDispatched) {
            Log.w(
                TAG,
                "watchdog_timeout timelineMs=$timelineMs isSuccess=${compositionResult.isSuccess} isFailure=${compositionResult.isFailure}",
            )
            finishOnce()
        }
    }

    LaunchedEffect(compositionResult.isFailure) {
        if (compositionResult.isFailure) {
            Log.w(TAG, "composition_failed", compositionResult.error)
        }
    }

    // Start the monotonic 60fps Act 1..4 timeline immediately on mount so Act 1 glides
    // smoothly from millisecond 0 without waiting for disk IO or Studio grid inflation.
    LaunchedEffect(Unit) {
        Log.d(TAG, "playback_started")
        val startRealMs = SystemClock.elapsedRealtime()
        var tapSkipStartMs = -1L

        while (!finishedDispatched) {
            withFrameNanos {
                val now = SystemClock.elapsedRealtime()
                val elapsed = (now - startRealMs).toFloat().coerceAtLeast(0f)
                timelineMs = elapsed.coerceAtMost(TOTAL_DURATION_MS)

                if (tapSkipRequested) {
                    if (tapSkipStartMs < 0L) tapSkipStartMs = now
                    val skipT = ((now - tapSkipStartMs).toFloat() / TAP_SKIP_DISSOLVE_MS).coerceIn(0f, 1f)
                    tapSkipProgress = skipT
                    currentOnExitProgress(easeOutCubic(skipT))
                    if (skipT >= 1f) {
                        Log.d(TAG, "tap_skip_complete elapsed=$elapsed")
                        finishOnce()
                    }
                } else {
                    val act4Exit = segmentT(elapsed, ACT4_DISSOLVE_START_MS, TOTAL_DURATION_MS)
                    currentOnExitProgress(easeOutCubic(act4Exit))
                    if (elapsed >= TOTAL_DURATION_MS) {
                        Log.d(TAG, "playback_complete durationMs=${elapsed.toInt()}")
                        finishOnce()
                    }
                }
            }
        }
    }

    // Derived 4-Act curves from timelineMs (0..2350ms)
    val t = timelineMs
    val lottieProgress = (t / 2_400f).coerceIn(0f, 1f)

    // Act 1 (0..550ms): Mascot badge glides softly out of Warm Porcelain canvas (never sudden pop)
    val badgeAlpha = easeOutCubic(segmentT(t, 60f, 460f))
    val badgeScale = lerpFloat(0.84f, 1.0f, easeOutCubic(segmentT(t, 40f, 550f)))

    // Act 2 (400..1320ms): 3D Polaroids fan out (400..900ms), hold (900..1020ms), tuck back (1020..1320ms)
    val fanOut = easeOutCubic(segmentT(t, 400f, 900f))
    val tuckBack = easeInOutCubic(segmentT(t, 1_020f, 1_320f))
    val deckSpread = (fanOut * (1f - tuckBack)).coerceIn(0f, 1f)
    val polaroidAlpha = (
        easeOutCubic(segmentT(t, 380f, 560f)) * (1f - easeInOutCubic(segmentT(t, 1_120f, 1_320f)))
        ).coerceIn(0f, 1f)
    val sheenSweep = easeInOutCubic(segmentT(t, 920f, 1_320f))

    // Act 3 (920..1780ms): Baseline-clipped wordmark + tight tracking + subtitle reveal
    val wordRevealT = easeOutCubic(segmentT(t, 920f, 1_460f))
    val subtitleT = easeOutCubic(segmentT(t, 1_220f, 1_720f))
    val subtitleRisePx = 12f * density

    // Act 4 (1970..2350ms) or Tap-to-Skip Exit Dissolve
    val rawExitT = if (tapSkipRequested) {
        easeOutCubic(tapSkipProgress)
    } else {
        easeOutCubic(segmentT(t, ACT4_DISSOLVE_START_MS, TOTAL_DURATION_MS))
    }
    val overlayAlpha = (1f - rawExitT).coerceIn(0f, 1f)
    val overlayScale = 1f + 0.045f * rawExitT

    var wordmarkHeightPx by remember { mutableFloatStateOf(46f * density) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = overlayAlpha
                scaleX = overlayScale
                scaleY = overlayScale
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (t >= TAP_SKIP_ENABLE_AFTER_MS && !tapSkipRequested && !finishedDispatched) {
                    tapSkipRequested = true
                }
            },
    ) {
        PixlooPorcelainBackdrop {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Hero Stage (280dp): Lottie vector layers + fanning 3D Polaroid cards + 108dp mascot badge
                Box(
                    modifier = Modifier.size(280.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LottieAnimation(
                        composition = compositionResult.value,
                        progress = { lottieProgress },
                        renderMode = RenderMode.AUTOMATIC,
                        modifier = Modifier.size(280.dp),
                    )

                    // Left fanning tactile Polaroid card behind badge
                    if (polaroidAlpha > 0.01f) {
                        IntroPolaroidCard(
                            bitmap = leftPolaroidBmp,
                            fallbackGradient = listOf(Color(0xFFFFD8C8), Color(0xFFFF9B71)),
                            accentColor = colors.coralStart,
                            modifier = Modifier.graphicsLayer {
                                alpha = polaroidAlpha
                                translationX = -66f * density * deckSpread
                                translationY = 6f * density * deckSpread
                                rotationZ = -15f * deckSpread
                                rotationY = 14f * deckSpread
                                cameraDistance = 14f * density
                            },
                        )

                        // Right fanning tactile Polaroid card behind badge
                        IntroPolaroidCard(
                            bitmap = rightPolaroidBmp,
                            fallbackGradient = listOf(Color(0xFFF5EAE6), Color(0xFFE86A4A)),
                            accentColor = colors.softApricot,
                            modifier = Modifier.graphicsLayer {
                                alpha = polaroidAlpha
                                translationX = 66f * density * deckSpread
                                translationY = -4f * density * deckSpread
                                rotationZ = 15f * deckSpread
                                rotationY = -14f * deckSpread
                                cameraDistance = 14f * density
                            },
                        )
                    }

                    // Center 108dp Squircle Mascot Badge + Specular Diagonal Glass Sheen
                    val badgeShape = RoundedCornerShape(28.dp)
                    Surface(
                        modifier = Modifier
                            .size(108.dp)
                            .graphicsLayer {
                                alpha = badgeAlpha
                                scaleX = badgeScale
                                scaleY = badgeScale
                            }
                            .shadow(
                                elevation = 16.dp,
                                shape = badgeShape,
                                ambientColor = colors.shadowAmbient,
                                spotColor = colors.shadowSpot,
                            ),
                        shape = badgeShape,
                        color = Color.White,
                        border = BorderStroke(1.5.dp, colors.hairlineBorder),
                        tonalElevation = 0.dp,
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (foregroundBitmap != null) {
                                Image(
                                    bitmap = foregroundBitmap,
                                    contentDescription = "Pixloo mascot",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(26.dp))
                                        .graphicsLayer {
                                            // Compensate for adaptive icon 66dp safe-zone inset so mascot fills badge
                                            scaleX = 1.28f
                                            scaleY = 1.28f
                                        },
                                )
                            }

                            if (sheenSweep in 0.01f..0.99f) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val bandWidth = size.width * 0.44f
                                    val travel = size.width * 1.9f
                                    val cx = -size.width * 0.45f + travel * sheenSweep
                                    drawRect(
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.White.copy(alpha = 0.56f),
                                                Color.Transparent,
                                            ),
                                            start = Offset(cx - bandWidth, 0f),
                                            end = Offset(cx + bandWidth, size.height),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Act 3: Masked baseline-rise "Pixloo" wordmark with editorial letter-spacing pull-in
                Box(
                    modifier = Modifier
                        .clipToBounds()
                        .onSizeChanged { wordmarkHeightPx = it.height.toFloat().coerceAtLeast(1f) },
                    contentAlignment = Alignment.Center,
                ) {
                    val trackingSp = lerpFloat(3.2f, -0.6f, wordRevealT).sp
                    Text(
                        text = "Pixloo",
                        fontFamily = PixlooFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        letterSpacing = trackingSp,
                        color = colors.inkPrimary,
                        modifier = Modifier.graphicsLayer {
                            translationY = (1f - wordRevealT) * wordmarkHeightPx
                            alpha = smoothstep((wordRevealT * 1.4f).coerceIn(0f, 1f))
                        },
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Pixel images in a smooth loop",
                    fontFamily = PixlooFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    color = colors.inkSecondary,
                    modifier = Modifier.graphicsLayer {
                        alpha = subtitleT
                        translationY = (1f - subtitleT) * subtitleRisePx
                    },
                )
            }
        }
    }
}

@Composable
private fun IntroPolaroidCard(
    bitmap: Bitmap?,
    fallbackGradient: List<Color>,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = PixlooTheme.colors
    val cardShape = RoundedCornerShape(14.dp)
    Surface(
        modifier = modifier
            .size(width = 86.dp, height = 104.dp)
            .shadow(
                elevation = 12.dp,
                shape = cardShape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot,
            ),
        shape = cardShape,
        color = Color.White,
        border = BorderStroke(1.dp, colors.hairlineBorder),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.linearGradient(fallbackGradient)),
            ) {
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor.copy(alpha = 0.45f)),
            )
        }
    }
}

private fun segmentT(timeMs: Float, startMs: Float, endMs: Float): Float {
    val span = (endMs - startMs).coerceAtLeast(1f)
    return ((timeMs - startMs) / span).coerceIn(0f, 1f)
}

private fun easeOutCubic(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return 1f - (1f - c).pow(3)
}

private fun easeInOutCubic(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return if (c < 0.5f) {
        4f * c * c * c
    } else {
        1f - (-2f * c + 2f).pow(3) / 2f
    }
}

private fun smoothstep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

private const val TAG = "PixlooIntro"
private const val TOTAL_DURATION_MS = 2_350f
private const val ACT4_DISSOLVE_START_MS = 1_970f
private const val TAP_SKIP_ENABLE_AFTER_MS = 750f
private const val TAP_SKIP_DISSOLVE_MS = 240f
