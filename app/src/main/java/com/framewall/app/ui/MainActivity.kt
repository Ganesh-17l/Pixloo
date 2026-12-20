package com.framewall.app.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.framewall.app.data.media.ThumbnailLoader
import com.framewall.app.ui.intro.PixlooIntroOverlay
import com.framewall.app.ui.theme.PixlooPorcelainBackdrop
import com.framewall.app.ui.theme.PixlooStudioTheme
import kotlinx.coroutines.delay

/**
 * Companion configuration studio host for Pixloo.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setOnExitAnimationListener { provider ->
            provider.remove()
        }
        // Prevent MIUI/HyperOS Force Dark from inverting light studio surfaces.
        window.decorView.isForceDarkAllowed = false

        val lightBarStyle = SystemBarStyle.light(
            scrim = Color.TRANSPARENT,
            darkScrim = Color.TRANSPARENT,
        )
        enableEdgeToEdge(
            statusBarStyle = lightBarStyle,
            navigationBarStyle = lightBarStyle,
        )

        val isFreshLaunch = savedInstanceState == null
        setContent {
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            }

            PixlooStudioTheme {
                // Scoped strictly to each fresh MainActivity launch so closing + reopening Pixloo
                // replays the intro while WallpaperService stays alive in-process.
                var showIntro by rememberSaveable { mutableStateOf(isFreshLaunch) }
                // Defer mounting the heavy Studio Scaffold & LazyVerticalGrid until after Frame 1
                // of the intro commits cleanly, cutting cold-start Splash delay dramatically.
                var studioMounted by rememberSaveable { mutableStateOf(!isFreshLaunch) }
                var exitRevealProgress by remember { mutableFloatStateOf(if (isFreshLaunch) 0f else 1f) }
                var previewPhotoUris by remember { mutableStateOf<List<String>>(emptyList()) }

                val sharedThumbnailLoader = remember(this) { ThumbnailLoader(this) }
                DisposableEffect(sharedThumbnailLoader) {
                    onDispose { sharedThumbnailLoader.clear() }
                }

                LaunchedEffect(studioMounted) {
                    if (!studioMounted) {
                        withFrameNanos { }
                        delay(80L)
                        studioMounted = true
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (studioMounted) {
                        val studioScale = if (showIntro) {
                            0.975f + 0.025f * exitRevealProgress.coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = studioScale
                                    scaleY = studioScale
                                },
                        ) {
                            PixlooStudioScreen(
                                sharedThumbnailLoader = sharedThumbnailLoader,
                                onHydratedPreviewUris = { previewPhotoUris = it },
                            )
                        }
                    } else {
                        PixlooPorcelainBackdrop { }
                    }

                    if (showIntro) {
                        PixlooIntroOverlay(
                            previewPhotoUris = previewPhotoUris,
                            thumbnailLoader = sharedThumbnailLoader,
                            onExitProgressChanged = { exitRevealProgress = it },
                            onFinished = {
                                exitRevealProgress = 1f
                                showIntro = false
                            },
                        )
                    }
                }
            }
        }
    }
}
