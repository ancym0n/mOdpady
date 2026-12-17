package pl.modpady.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors

/**
 * Silky 60/120 FPS GPU-accelerated launch screen overlay.
 * Picks up seamlessly from Android's Theme.SplashScreen (#F2F2F7 canvas + centered signet)
 * with zero white flash on API 26-35+, animates strictly on graphicsLayer (zero relayouts),
 * and cleanly unmounts once the app data is ready and the reveal completes.
 */
@Composable
fun LaunchSplashOverlay(
    isAppReady: Boolean,
    onFinished: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current

    val logoScale = remember { Animatable(if (reduceMotion) 1f else 0.86f) }
    val logoAlpha = remember { Animatable(1f) }
    val haloScale = remember { Animatable(if (reduceMotion) 1f else 0.72f) }
    val haloAlpha = remember { Animatable(if (reduceMotion) 0.35f else 0f) }
    val textAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val textOffsetY = remember { Animatable(if (reduceMotion) 0f else 18f) }

    val overlayAlpha = remember { Animatable(1f) }
    val overlayScale = remember { Animatable(1f) }
    val introDone = remember { androidx.compose.runtime.mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            delay(140L)
            introDone.value = true
            return@LaunchedEffect
        }

        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
        launch {
            haloScale.animateTo(
                targetValue = 1.06f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            )
        }
        launch {
            haloAlpha.animateTo(
                targetValue = 0.42f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        }

        delay(110L)
        launch {
            textAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
            )
        }
        launch {
            textOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = 380f,
                ),
            )
        }

        delay(420L)
        introDone.value = true
    }

    LaunchedEffect(isAppReady, introDone.value) {
        if (!isAppReady || !introDone.value) return@LaunchedEffect
        if (reduceMotion) {
            overlayAlpha.animateTo(0f, tween(160))
        } else {
            launch {
                overlayScale.animateTo(
                    targetValue = 1.045f,
                    animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
                )
            }
            overlayAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
        }
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = overlayAlpha.value
                scaleX = overlayScale.value
                scaleY = overlayScale.value
            }
            .background(AppColors.Background),
    ) {
        // Centered vector mOdpady signet + ExtraBold wordmark reveal
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.size(136.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Soft GPU radial crimson halo behind signet
                Canvas(
                    modifier = Modifier
                        .size(136.dp)
                        .graphicsLayer {
                            scaleX = haloScale.value
                            scaleY = haloScale.value
                            alpha = haloAlpha.value
                        },
                ) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AppColors.BrandRed.copy(alpha = 0.18f),
                                AppColors.BrandRedSoft.copy(alpha = 0.55f),
                                Color.Transparent,
                            ),
                        ),
                    )
                }

                AppBrandMark(
                    size = 86.dp,
                    modifier = Modifier.graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                        alpha = logoAlpha.value
                    },
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.graphicsLayer {
                    alpha = textAlpha.value
                    translationY = textOffsetY.value
                },
            ) {
                MOdpadyWordmark(
                    fontSize = 32.sp,
                )
                Text(
                    text = LocalAppStrings.current.app.splashSubtitle,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.InkSecondary,
                )
            }
        }
    }
}
