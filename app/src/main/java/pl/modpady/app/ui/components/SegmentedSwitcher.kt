package pl.modpady.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.rememberAppHaptics

@Immutable
data class SegmentItem(
    val id: String,
    val label: String,
)

private val SegmentTrackShape = RoundedCornerShape(12.dp)
private val SegmentThumbShape = RoundedCornerShape(9.5.dp)

/** iOS-style Segmented Control using draw-phase GPU translation (zero relayout while sliding). */
@Composable
fun SpringSegmentedControl(
    items: List<SegmentItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
) {
    if (items.isEmpty()) return
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberAppHaptics()
    val density = LocalDensity.current
    val selectedIndex = items.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(SegmentTrackShape)
            .background(AppColors.SurfaceSoft)
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / items.size
        val targetOffsetPx = with(density) { (segmentWidth * selectedIndex).toPx() }
        val indicatorOffsetPx = animateFloatAsState(
            targetValue = targetOffsetPx,
            animationSpec = AppMotion.snappySpring(reduceMotion),
            label = "segmentOffsetPx",
        )

        Box(
            modifier = Modifier
                .graphicsLayer { translationX = indicatorOffsetPx.value }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(SegmentThumbShape)
                .background(AppColors.Surface)
                .border(0.5.dp, AppColors.Hairline, SegmentThumbShape),
        )

        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            items.forEach { item ->
                val isSelected = item.id == selectedId
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) AppColors.InkPrimary else AppColors.InkSecondary,
                    animationSpec = AppMotion.snappySpring(reduceMotion),
                    label = "segColor",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(SegmentThumbShape)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                        ) {
                            if (!isSelected) {
                                haptics.tick()
                                onSelect(item.id)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.label,
                        color = textColor,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}
