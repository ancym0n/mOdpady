package pl.modpady.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Recycling
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.WineBar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.bouncyClickable

private val ProminentTagShape = RoundedCornerShape(11.dp)
private val CompactTagShape = RoundedCornerShape(9.dp)
private val ProminentBadgeShape = RoundedCornerShape(6.dp)
private val CompactBadgeShape = RoundedCornerShape(5.dp)

/** Unified Icons.Rounded.* silhouette for every Warsaw waste fraction. */
fun fractionIcon(fraction: WasteFraction): ImageVector = when (fraction) {
    WasteFraction.ZM -> Icons.Rounded.Delete
    WasteFraction.MT -> Icons.Rounded.Recycling
    WasteFraction.OP -> Icons.Rounded.Description
    WasteFraction.OS -> Icons.Rounded.WineBar
    WasteFraction.BK -> Icons.Rounded.Eco
    WasteFraction.OZ -> Icons.Rounded.Park
    WasteFraction.WG -> Icons.Rounded.Weekend
    WasteFraction.BG -> Icons.Rounded.Restaurant
}

@Composable
fun FractionIconBadge(
    fraction: WasteFraction,
    badgeSize: Dp = 18.dp,
    iconSize: Dp = 12.dp,
    containerColor: Color = Color(fraction.indicatorHex),
    modifier: Modifier = Modifier,
) {
    val shape = if (badgeSize >= 20.dp) ProminentBadgeShape else CompactBadgeShape
    Box(
        modifier = modifier
            .size(badgeSize)
            .clip(shape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = fractionIcon(fraction),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Single unified fraction tag used consistently across the entire app:
 * soft fraction-matched surface + crisp color-coded icon badge + high-contrast dark label.
 * Draw-phase only pulsing (zero recompositions) and zero-allocation Modifier.Node press feedback.
 */
@Composable
fun FractionTag(
    fraction: WasteFraction,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    pulsing: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val reduceMotion = LocalReduceMotion.current
    val indicator = Color(fraction.indicatorHex)
    val bg = Color(fraction.tagBgHex)
    val textColor = Color(fraction.tagTextHex)
    val shape = if (prominent) ProminentTagShape else CompactTagShape

    val pulseAlphaState: State<Float>? = if (pulsing && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "urgentPulse")
        transition.animateFloat(
            initialValue = 0.50f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "urgentPulseAlpha",
        )
    } else {
        null
    }

    val interactiveMod = if (onClick != null) {
        modifier.bouncyClickable(pressedScale = 0.95f, hapticTick = true, onClick = onClick)
    } else {
        modifier
    }

    Row(
        modifier = interactiveMod
            .clip(shape)
            .background(bg)
            .padding(
                start = if (prominent) 7.dp else 5.dp,
                end = if (prominent) 11.dp else 9.dp,
                top = if (prominent) 6.dp else 4.dp,
                bottom = if (prominent) 6.dp else 4.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (prominent) 7.dp else 6.dp),
    ) {
        val badgeMod = if (pulseAlphaState != null) {
            Modifier.graphicsLayer { alpha = pulseAlphaState.value }
        } else {
            Modifier
        }
        FractionIconBadge(
            fraction = fraction,
            badgeSize = if (prominent) 22.dp else 18.dp,
            iconSize = if (prominent) 14.dp else 12.dp,
            modifier = badgeMod,
        )
        Text(
            text = fraction.displayName,
            color = textColor,
            fontSize = if (prominent) 15.sp else 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.1).sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun FractionColorDot(
    fraction: WasteFraction,
    size: Dp = 6.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(fraction.indicatorHex)),
    )
}
