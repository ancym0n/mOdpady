package pl.modpady.app.ui.theme

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import pl.modpady.app.R
import pl.modpady.app.i18n.AppStrings
import pl.modpady.app.i18n.AppStringsRepository

/**
 * Apple iOS Porcelain Light Mode palette with mOdpady crimson accents.
 * Grouped soft canvas (#F3F3F7), crisp elevated cards (#FFFFFF), 0.5dp #E4E4EA hairlines, zero pure black.
 */
object AppColors {
    val Background = Color(0xFFF3F3F7)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSoft = Color(0xFFECECF1)
    val SurfaceSubtle = Color(0xFFF6F6FA)
    val Hairline = Color(0xFFE4E4EA)
    val BorderStrong = Color(0xFFD2D2DA)

    val BrandRed = Color(0xFFC41230)
    val BrandRedSoft = Color(0xFFFBECEF)
    val BrandRedBorder = Color(0xFFF3C2CB)
    val BrandAccent = Color(0xFFE11D48)

    val InkPrimary = Color(0xFF2B303A)
    val InkSecondary = Color(0xFF646C79)
    val InkTertiary = Color(0xFF8C94A3)

    val SuccessGreen = Color(0xFF1C823B)
    val SuccessGreenSoft = Color(0xFFEBF7EE)
    val WarningAmber = Color(0xFFB45309)
    val WarningAmberBg = Color(0xFFFFFBEB)
    val WarningAmberBorder = Color(0xFFF3DFA2)

    // Semantic iOS squircle icon tile palette for Settings & actions
    val TileBlueBg = Color(0xFFEDF4FF)
    val TileBlueFg = Color(0xFF1D63D8)
    val TilePurpleBg = Color(0xFFF2EFFD)
    val TilePurpleFg = Color(0xFF6246EA)
    val TileAmberBg = Color(0xFFFFF4E5)
    val TileAmberFg = Color(0xFFC26B00)
    val TileTealBg = Color(0xFFEBF6FA)
    val TileTealFg = Color(0xFF0F7490)
    val TileSlateBg = Color(0xFFEFF2F5)
    val TileSlateFg = Color(0xFF475467)
}

/** Reflects Android system Settings.Global.ANIMATOR_DURATION_SCALE == 0f. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Single shared haptic controller provided once at theme root to avoid per-item allocations. */
val LocalAppHaptics = staticCompositionLocalOf<AppHaptics?> { null }

/** Central JSON-loaded UI copy (`assets/i18n/<lang>.json`) accessible in every Composable. */
val LocalAppStrings = staticCompositionLocalOf<AppStrings> { AppStringsRepository.current }

/**
 * Centralized Apple iOS / SwiftUI-inspired spring physics & fade tokens.
 * Every factory honors system reduced-motion preferences cleanly via snap().
 */
object AppMotion {
    private val snappySpringSpec = spring<Any>(dampingRatio = 0.85f, stiffness = 520f)
    private val smoothSpringSpec = spring<Any>(dampingRatio = 0.86f, stiffness = 380f)
    private val spatialSpringSpec = spring<Any>(dampingRatio = 0.88f, stiffness = 340f)
    private val snapSpec = snap<Any>()

    private val spatialOffsetSpec = spring(
        dampingRatio = 0.88f,
        stiffness = 340f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    private val smoothOffsetSpec = spring(
        dampingRatio = 0.86f,
        stiffness = 380f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    private val smoothSizeSpec = spring(
        dampingRatio = 0.86f,
        stiffness = 380f,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    @Suppress("UNCHECKED_CAST")
    fun <T> snappySpring(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        (if (reduceMotion) snapSpec else snappySpringSpec) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> smoothSpring(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        (if (reduceMotion) snapSpec else smoothSpringSpec) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> spatialSpring(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        (if (reduceMotion) snapSpec else spatialSpringSpec) as FiniteAnimationSpec<T>

    fun <T> gentleFade(reduceMotion: Boolean = false, durationMillis: Int = 180): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(durationMillis = durationMillis, easing = FastOutSlowInEasing)

    fun spatialIntOffset(reduceMotion: Boolean = false): FiniteAnimationSpec<IntOffset> =
        if (reduceMotion) snap() else spatialOffsetSpec

    fun smoothIntOffset(reduceMotion: Boolean = false): FiniteAnimationSpec<IntOffset> =
        if (reduceMotion) snap() else smoothOffsetSpec

    fun smoothIntSize(reduceMotion: Boolean = false): FiniteAnimationSpec<IntSize> =
        if (reduceMotion) snap() else smoothSizeSpec

    @Composable
    fun <T> snappy(): FiniteAnimationSpec<T> = snappySpring(LocalReduceMotion.current)

    @Composable
    fun <T> smooth(): FiniteAnimationSpec<T> = smoothSpring(LocalReduceMotion.current)

    @Composable
    fun <T> spatial(): FiniteAnimationSpec<T> = spatialSpring(LocalReduceMotion.current)

    @Composable
    fun <T> fade(durationMillis: Int = 180): FiniteAnimationSpec<T> =
        gentleFade(LocalReduceMotion.current, durationMillis)
}

/** Unified, subtle iOS-like tactile haptics (selection tick + completion confirm). */
class AppHaptics(
    private val view: View,
    private val fallback: HapticFeedback,
) {
    /** Light selection click for tabs, chips, calendar days, fraction tags, and account rows. */
    fun tick() {
        val performed = runCatching {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }.getOrDefault(false)
        if (!performed) {
            fallback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    /** Crisp confirmation pulse for completed sync, saved address, onboarding completion, or calendar purge. */
    fun confirm() {
        val performed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            }.getOrDefault(false)
        } else {
            false
        }
        if (!performed) {
            fallback.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
}

@Composable
fun rememberAppHaptics(): AppHaptics {
    val provided = LocalAppHaptics.current
    if (provided != null) return provided
    val view = LocalView.current
    val fallback = LocalHapticFeedback.current
    return remember(view, fallback) { AppHaptics(view, fallback) }
}

/**
 * Draw-phase only Modifier.Node scale animation driven by PressInteraction.
 * Zero recompositions, zero relayouts, zero Animatable allocation until first press.
 */
private class BouncyScaleNode(
    var interactionSource: InteractionSource,
    var enabled: Boolean,
    var pressedScale: Float,
    var hapticOnRelease: Boolean,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {

    private var scaleAnimatable: Animatable<Float, *>? = null
    private var collectJob: Job? = null
    private var animateJob: Job? = null

    override fun onAttach() {
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animateJob?.cancel()
        animateJob = null
    }

    fun update(
        interactionSource: InteractionSource,
        enabled: Boolean,
        pressedScale: Float,
        hapticOnRelease: Boolean,
    ) {
        val sourceChanged = this.interactionSource != interactionSource
        this.interactionSource = interactionSource
        this.enabled = enabled
        this.pressedScale = pressedScale
        this.hapticOnRelease = hapticOnRelease
        if (sourceChanged && isAttached) {
            startCollecting()
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        if (enabled && !currentValueOf(LocalReduceMotion)) {
                            animateScaleTo(pressedScale)
                        }
                    }
                    is PressInteraction.Release -> {
                        if (hapticOnRelease && enabled) {
                            currentValueOf(LocalAppHaptics)?.tick()
                        }
                        if (scaleAnimatable != null) {
                            animateScaleTo(1f)
                        }
                    }
                    is PressInteraction.Cancel -> {
                        if (scaleAnimatable != null) {
                            animateScaleTo(1f)
                        }
                    }
                }
            }
        }
    }

    private fun animateScaleTo(target: Float) {
        val anim = scaleAnimatable ?: Animatable(1f).also { scaleAnimatable = it }
        animateJob?.cancel()
        animateJob = coroutineScope.launch {
            anim.animateTo(
                targetValue = target,
                animationSpec = AppMotion.snappySpring(false),
            ) {
                invalidateDraw()
            }
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val currentScale = scaleAnimatable?.value ?: 1f
        if (currentScale == 1f) {
            drawContent()
        } else {
            scale(scaleX = currentScale, scaleY = currentScale) {
                this@draw.drawContent()
            }
        }
    }
}

private data class BouncyPressElement(
    val interactionSource: InteractionSource,
    val enabled: Boolean,
    val pressedScale: Float,
) : ModifierNodeElement<BouncyScaleNode>() {
    override fun create(): BouncyScaleNode = BouncyScaleNode(
        interactionSource = interactionSource,
        enabled = enabled,
        pressedScale = pressedScale,
        hapticOnRelease = false,
    )

    override fun update(node: BouncyScaleNode) {
        node.update(
            interactionSource = interactionSource,
            enabled = enabled,
            pressedScale = pressedScale,
            hapticOnRelease = false,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bouncyPress"
        properties["enabled"] = enabled
        properties["pressedScale"] = pressedScale
    }
}

private data class BouncyScaleIndication(
    val enabled: Boolean,
    val pressedScale: Float,
    val hapticTick: Boolean,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = BouncyScaleNode(
        interactionSource = interactionSource,
        enabled = enabled,
        pressedScale = pressedScale,
        hapticOnRelease = hapticTick,
    )
}

/**
 * Draw-phase only tactile press compression using Modifier.Node (zero composed overhead, zero recompositions).
 * Scroll gestures cancel press automatically and release cleanly to 1f.
 */
fun Modifier.bouncyPress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
): Modifier = this then BouncyPressElement(
    interactionSource = interactionSource,
    enabled = enabled,
    pressedScale = pressedScale,
)

/**
 * Smooth Apple-like tactile press compression + click handler built purely on Modifier.Node
 * via IndicationNodeFactory (zero Modifier.composed, zero scroll-time allocations, honors Reduce Motion).
 */
fun Modifier.bouncyClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    hapticTick: Boolean = false,
    onClick: () -> Unit,
): Modifier = this.clickable(
    interactionSource = null,
    indication = BouncyScaleIndication(
        enabled = enabled,
        pressedScale = pressedScale,
        hapticTick = hapticTick,
    ),
    enabled = enabled,
    onClick = onClick,
)

/**
 * Draw-phase only staggered entrance (12dp -> 0dp + alpha 0 -> 1, 35ms stagger per index).
 * Short-circuits with zero allocation once initial entrance has completed.
 */
fun Modifier.staggeredEntrance(
    index: Int,
    shouldAnimate: Boolean,
    stepDelayMs: Long = 35L,
): Modifier {
    if (!shouldAnimate) return this
    return composed {
        val reduceMotion = LocalReduceMotion.current
        if (reduceMotion) return@composed this

        val density = LocalDensity.current
        val startOffsetPx = with(density) { 12.dp.toPx() }

        val alpha = remember { Animatable(0f) }
        val offsetY = remember { Animatable(startOffsetPx) }

        LaunchedEffect(Unit) {
            delay(index.coerceIn(0, 5) * stepDelayMs)
            launch { alpha.animateTo(1f, AppMotion.smoothSpring(false)) }
            launch { offsetY.animateTo(0f, AppMotion.smoothSpring(false)) }
        }

        this.graphicsLayer {
            this.alpha = alpha.value
            this.translationY = offsetY.value
        }
    }
}

private val WarsawLightColorScheme = lightColorScheme(
    primary = AppColors.BrandRed,
    onPrimary = Color.White,
    primaryContainer = AppColors.BrandRedSoft,
    onPrimaryContainer = AppColors.BrandRed,
    secondary = AppColors.BrandAccent,
    onSecondary = AppColors.InkPrimary,
    background = AppColors.Background,
    onBackground = AppColors.InkPrimary,
    surface = AppColors.Surface,
    onSurface = AppColors.InkPrimary,
    surfaceVariant = AppColors.SurfaceSubtle,
    onSurfaceVariant = AppColors.InkSecondary,
    outline = AppColors.BorderStrong,
    outlineVariant = AppColors.Hairline,
    error = Color(0xFFD92D20),
    onError = Color.White,
)

val AppFontFamily = FontFamily(
    Font(R.font.jakarta_regular, FontWeight.Normal),
    Font(R.font.jakarta_medium, FontWeight.Medium),
    Font(R.font.jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold),
    Font(R.font.jakarta_extrabold, FontWeight.ExtraBold),
)

/** Tabular-numeral Plus Jakarta Sans helper preventing silent Android Roboto fallbacks. */
fun AppTextStyle(
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight = FontWeight.Normal,
    color: Color = Color.Unspecified,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    letterSpacing: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    tabularNumbers: Boolean = true,
): TextStyle = TextStyle(
    fontFamily = AppFontFamily,
    fontSize = fontSize,
    fontWeight = fontWeight,
    color = color,
    lineHeight = lineHeight,
    letterSpacing = letterSpacing,
    fontFeatureSettings = if (tabularNumbers) "tnum" else null,
)

private val WarsawTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.0).sp,
        fontFeatureSettings = "tnum",
    ),
    displayMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum",
    ),
    displaySmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.65).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
    ),
    labelMedium = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun MOdpadyTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val fallbackHaptics = LocalHapticFeedback.current
    val sharedHaptics = remember(view, fallbackHaptics) { AppHaptics(view, fallbackHaptics) }
    remember(context) { AppStringsRepository.ensureInitialized(context) }
    val strings by AppStringsRepository.stringsFlow.collectAsState()

    val reduceMotion = remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        scale == 0f
    }

    CompositionLocalProvider(
        LocalAppStrings provides strings,
        LocalReduceMotion provides reduceMotion,
        LocalAppHaptics provides sharedHaptics,
    ) {
        MaterialTheme(
            colorScheme = WarsawLightColorScheme,
            typography = WarsawTypography,
            content = content,
        )
    }
}
