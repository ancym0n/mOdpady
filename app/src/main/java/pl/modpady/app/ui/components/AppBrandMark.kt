package pl.modpady.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppFontFamily

/**
 * Clean Swiss-minimalist mOdpady calendar signet matching `ic_launcher` 1:1:
 * pure white & soft silver-grey porcelain body, crimson top header with
 * crisp white capsule binder rings, soft cool-grey 3x2 day grid, and a single
 * focal crimson pickup tile with white checkmark (strictly zero black).
 */
@Composable
fun AppBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        // Map 108x108 adaptive icon safe canvas (18..90) seamlessly onto 0..w
        fun sx(v: Float): Float = ((v - 18f) / 72f) * w
        fun sy(v: Float): Float = ((v - 18f) / 72f) * h
        fun sl(v: Float): Float = (v / 72f) * w

        val outerRadius = w * 0.245f
        val squirclePath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = w,
                    bottom = h,
                    cornerRadius = CornerRadius(outerRadius, outerRadius),
                )
            )
        }

        clipPath(squirclePath) {
            // Luminous white to soft iOS silver-grey lower body
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFFEFEFF4)),
                    startY = sy(38f),
                    endY = h,
                ),
                size = Size(w, h),
            )

            // Full-bleed Warsaw Red top calendar header
            val headerBottom = sy(40.5f)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD81D3D), Color(0xFFB80F2B)),
                    startY = 0f,
                    endY = headerBottom,
                ),
                size = Size(w, headerBottom),
            )

            // Soft silver-grey separator hairline under header
            drawRect(
                color = Color(0xFFDCDCE3),
                topLeft = Offset(0f, headerBottom),
                size = Size(w, sl(1.5f)),
            )

            // Two crisp white capsule binder rings inside the red header
            val ringW = sl(6.8f)
            val ringH = sl(8.3f)
            val ringR = CornerRadius(sl(1.7f), sl(1.7f))
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(sx(37.1f), sy(26.2f)),
                size = Size(ringW, ringH),
                cornerRadius = ringR,
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(sx(64.1f), sy(26.2f)),
                size = Size(ringW, ringH),
                cornerRadius = ringR,
            )

            // 3x2 geometric day grid (soft cool silver-grey + focal Warsaw Red checkmark)
            val tileW = sl(12.6f)
            val tileR = CornerRadius(sl(3.6f), sl(3.6f))
            val cols = floatArrayOf(31.0f, 47.7f, 64.4f)
            val rows = floatArrayOf(47.5f, 64.2f)

            for (rIdx in rows.indices) {
                for (cIdx in cols.indices) {
                    val isFocal = rIdx == 1 && cIdx == 1
                    if (isFocal) {
                        drawRoundRect(
                            color = Color(0xFFFCE4E8),
                            topLeft = Offset(sx(46.3f), sy(62.8f)),
                            size = Size(sl(15.4f), sl(15.4f)),
                            cornerRadius = CornerRadius(sl(4.4f), sl(4.4f)),
                        )
                    }
                    val tileColor = when {
                        isFocal -> Color(0xFFC41230)
                        rIdx == 0 -> Color(0xFFE4E4EC)
                        else -> Color(0xFFDCDCE5)
                    }
                    drawRoundRect(
                        color = tileColor,
                        topLeft = Offset(sx(cols[cIdx]), sy(rows[rIdx])),
                        size = Size(tileW, tileW),
                        cornerRadius = tileR,
                    )
                }
            }

            // Bold crisp white checkmark inside focal Warsaw Red tile
            val checkPath = Path().apply {
                moveTo(sx(50.9f), sy(70.6f))
                lineTo(sx(53.1f), sy(72.8f))
                lineTo(sx(57.4f), sy(68.1f))
            }
            drawPath(
                path = checkPath,
                color = Color.White,
                style = Stroke(
                    width = sl(2.35f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        // Crisp light cool-grey outer hairline so white bottom edge defines cleanly on light cards
        drawRoundRect(
            color = Color(0xFFD1D1D6),
            topLeft = Offset(0.5f, 0.5f),
            size = Size(w - 1f, h - 1f),
            cornerRadius = CornerRadius(outerRadius, outerRadius),
            style = Stroke(width = 1f),
        )
    }
}

/**
 * Refined ExtraBold editorial wordmark for "mOdpady":
 * signature crimson lowercase "m" seamlessly joined with tight-tracked ExtraBold "Odpady".
 */
@Composable
fun MOdpadyWordmark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 29.sp,
) {
    val brand = LocalAppStrings.current.app
    val wordmarkText = remember(brand.wordmarkPrefix, brand.wordmarkMain) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = AppColors.BrandRed)) {
                append(brand.wordmarkPrefix)
            }
            withStyle(SpanStyle(color = AppColors.InkPrimary)) {
                append(brand.wordmarkMain)
            }
        }
    }

    Text(
        text = wordmarkText,
        style = TextStyle(
            fontFamily = AppFontFamily,
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.038f * fontSize.value).sp,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
