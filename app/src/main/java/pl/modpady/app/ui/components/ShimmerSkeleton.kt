package pl.modpady.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import pl.modpady.app.ui.theme.AppColors

private val ShimmerColors = listOf(
    Color(0xFFECECF1),
    Color(0xFFF8F8FA),
    Color(0xFFECECF1),
)
private val SkeletonCardShape = RoundedCornerShape(20.dp)
private val SkeletonBarShape = RoundedCornerShape(6.dp)
private val SkeletonChipShape = RoundedCornerShape(8.dp)

@Composable
private fun rememberShimmerOffsetState(): State<Float> {
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerOffset",
    )
}

private fun Modifier.drawShimmer(offsetState: State<Float>): Modifier = this.drawBehind {
    val offset = offsetState.value
    drawRect(
        brush = Brush.linearGradient(
            colors = ShimmerColors,
            start = Offset(offset, 0f),
            end = Offset(offset + 280f, 160f),
        ),
    )
}

@Composable
fun ScheduleSkeletonList(modifier: Modifier = Modifier) {
    val offsetState = rememberShimmerOffsetState()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(2) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SkeletonCardShape)
                    .background(AppColors.Surface)
                    .border(0.5.dp, AppColors.Hairline, SkeletonCardShape)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.width(120.dp).height(14.dp).clip(SkeletonBarShape).drawShimmer(offsetState))
                Box(Modifier.width(180.dp).height(24.dp).clip(SkeletonBarShape).drawShimmer(offsetState))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(90.dp).height(28.dp).clip(SkeletonChipShape).drawShimmer(offsetState))
                    Box(Modifier.width(80.dp).height(28.dp).clip(SkeletonChipShape).drawShimmer(offsetState))
                }
            }
        }
    }
}
