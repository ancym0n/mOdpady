package pl.modpady.app.pdf

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import pl.modpady.app.domain.model.WasteFraction

/**
 * Pure vector Android Canvas painter for all 8 Warsaw waste fractions.
 * Renders crisp, unmistakable geometric silhouettes (paper sheet, bottle+can, glass goblet,
 * organic leaf, waste bin, tree, armchair, cutlery) inside a color-coded rounded square badge
 * with zero pixelation at any print scale and clear silhouettes on monochrome printers.
 */
object PdfFractionIcons {

    fun drawFractionIconBadge(
        canvas: Canvas,
        fraction: WasteFraction,
        left: Float,
        top: Float,
        size: Float,
    ) {
        val bg = fraction.indicatorHex.toInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Rounded solid fraction badge
        val radius = size * 0.22f
        p.style = Paint.Style.FILL
        p.color = bg
        canvas.drawRoundRect(RectF(left, top, left + size, top + size), radius, radius, p)

        // Draw crisp white vector silhouette mapped cleanly from 24x24 virtual artboard
        val s = size / 24f
        fun x(v: Float): Float = left + v * s
        fun y(v: Float): Float = top + v * s

        when (fraction) {
            WasteFraction.ZM -> {
                // Minimalist waste bin
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                canvas.drawRoundRect(RectF(x(9.2f), y(4.2f), x(14.8f), y(6.2f)), 0.9f * s, 0.9f * s, p)
                canvas.drawRoundRect(RectF(x(5.2f), y(6.2f), x(18.8f), y(8.4f)), 1.1f * s, 1.1f * s, p)
                val body = Path().apply {
                    moveTo(x(6.6f), y(9.4f))
                    lineTo(x(17.4f), y(9.4f))
                    lineTo(x(16.4f), y(19.1f))
                    quadTo(x(16.2f), y(20.4f), x(14.8f), y(20.4f))
                    lineTo(x(9.2f), y(20.4f))
                    quadTo(x(7.8f), y(20.4f), x(7.6f), y(19.1f))
                    close()
                }
                canvas.drawPath(body, p)

                p.style = Paint.Style.STROKE
                p.color = bg
                p.strokeWidth = 1.5f * s
                p.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(x(10.0f), y(11.6f), x(10.3f), y(17.8f), p)
                canvas.drawLine(x(14.0f), y(11.6f), x(13.7f), y(17.8f), p)
            }

            WasteFraction.MT -> {
                // PET bottle + metal can silhouette (instant Plastik i metal)
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                canvas.drawRoundRect(RectF(x(7.4f), y(3.8f), x(10.8f), y(5.7f)), 0.6f * s, 0.6f * s, p)
                val bottle = Path().apply {
                    moveTo(x(7.6f), y(6.1f))
                    lineTo(x(10.6f), y(6.1f))
                    lineTo(x(12.0f), y(9.0f))
                    lineTo(x(12.0f), y(18.8f))
                    quadTo(x(12.0f), y(20.2f), x(10.6f), y(20.2f))
                    lineTo(x(7.6f), y(20.2f))
                    quadTo(x(6.2f), y(20.2f), x(6.2f), y(18.8f))
                    lineTo(x(6.2f), y(9.0f))
                    close()
                }
                canvas.drawPath(bottle, p)
                canvas.drawRoundRect(RectF(x(13.6f), y(10.2f), x(18.8f), y(20.2f)), 1.4f * s, 1.4f * s, p)

                p.style = Paint.Style.STROKE
                p.color = bg
                p.strokeWidth = 1.15f * s
                p.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(x(6.4f), y(12.2f), x(11.8f), y(12.2f), p)
                canvas.drawLine(x(6.4f), y(15.0f), x(11.8f), y(15.0f), p)
                canvas.drawLine(x(14.6f), y(12.2f), x(17.8f), y(12.2f), p)
            }

            WasteFraction.OP -> {
                // Folded paper document with 3 text lines (instant Papier)
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                val sheet = Path().apply {
                    moveTo(x(6.4f), y(4.0f))
                    lineTo(x(13.8f), y(4.0f))
                    lineTo(x(18.0f), y(8.2f))
                    lineTo(x(18.0f), y(19.2f))
                    quadTo(x(18.0f), y(20.4f), x(16.8f), y(20.4f))
                    lineTo(x(6.4f), y(20.4f))
                    quadTo(x(5.2f), y(20.4f), x(5.2f), y(19.2f))
                    lineTo(x(5.2f), y(5.2f))
                    quadTo(x(5.2f), y(4.0f), x(6.4f), y(4.0f))
                    close()
                }
                canvas.drawPath(sheet, p)

                // Folded corner tint
                p.color = Color.argb(95, Color.red(bg), Color.green(bg), Color.blue(bg))
                val fold = Path().apply {
                    moveTo(x(13.6f), y(4.0f))
                    lineTo(x(13.6f), y(7.6f))
                    quadTo(x(13.6f), y(8.4f), x(14.4f), y(8.4f))
                    lineTo(x(18.0f), y(8.4f))
                    close()
                }
                canvas.drawPath(fold, p)

                // Crisp ruled lines
                p.style = Paint.Style.STROKE
                p.color = bg
                p.strokeWidth = 1.5f * s
                p.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(x(7.8f), y(11.4f), x(15.4f), y(11.4f), p)
                canvas.drawLine(x(7.8f), y(14.4f), x(15.4f), y(14.4f), p)
                canvas.drawLine(x(7.8f), y(17.4f), x(12.6f), y(17.4f), p)
            }

            WasteFraction.OS -> {
                // Crisp glass goblet (distinct from plastic bottle!)
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                val bowl = Path().apply {
                    moveTo(x(7.2f), y(4.4f))
                    lineTo(x(16.8f), y(4.4f))
                    lineTo(x(16.2f), y(9.8f))
                    quadTo(x(15.7f), y(13.6f), x(12.0f), y(13.6f))
                    quadTo(x(8.3f), y(13.6f), x(7.8f), y(9.8f))
                    close()
                }
                canvas.drawPath(bowl, p)
                canvas.drawRect(x(11.0f), y(13.2f), x(13.0f), y(18.6f), p)
                canvas.drawRoundRect(RectF(x(8.0f), y(18.2f), x(16.0f), y(20.2f)), 1.0f * s, 1.0f * s, p)

                p.color = Color.argb(80, Color.red(bg), Color.green(bg), Color.blue(bg))
                val fill = Path().apply {
                    moveTo(x(9.0f), y(8.4f))
                    lineTo(x(15.0f), y(8.4f))
                    lineTo(x(14.7f), y(9.9f))
                    quadTo(x(14.4f), y(11.6f), x(12.0f), y(11.6f))
                    quadTo(x(9.6f), y(11.6f), x(9.3f), y(9.9f))
                    close()
                }
                canvas.drawPath(fill, p)
            }

            WasteFraction.BK -> {
                // Organic leaf with center stem
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                val leaf = Path().apply {
                    moveTo(x(18.6f), y(5.2f))
                    cubicTo(x(11.2f), y(5.0f), x(6.4f), y(9.2f), x(6.0f), y(16.2f))
                    cubicTo(x(5.9f), y(17.8f), x(6.8f), y(18.8f), x(8.4f), y(18.7f))
                    cubicTo(x(15.2f), y(18.3f), x(19.0f), y(13.4f), x(18.6f), y(5.2f))
                    close()
                }
                canvas.drawPath(leaf, p)

                p.style = Paint.Style.STROKE
                p.color = bg
                p.strokeWidth = 1.7f * s
                p.strokeCap = Paint.Cap.ROUND
                val vein = Path().apply {
                    moveTo(x(6.0f), y(19.4f))
                    cubicTo(x(8.8f), y(16.2f), x(12.2f), y(12.8f), x(16.0f), y(9.4f))
                }
                canvas.drawPath(vein, p)
            }

            WasteFraction.OZ -> {
                // Evergreen tree (Zielone)
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                val tree = Path().apply {
                    moveTo(x(12.0f), y(3.8f))
                    lineTo(x(17.6f), y(10.8f))
                    lineTo(x(14.8f), y(10.8f))
                    lineTo(x(18.8f), y(16.6f))
                    lineTo(x(5.2f), y(16.6f))
                    lineTo(x(9.2f), y(10.8f))
                    lineTo(x(6.4f), y(10.8f))
                    close()
                }
                canvas.drawPath(tree, p)
                canvas.drawRoundRect(RectF(x(10.7f), y(16.4f), x(13.3f), y(20.4f)), 0.6f * s, 0.6f * s, p)
            }

            WasteFraction.WG -> {
                // Armchair / sofa silhouette (Gabaryty)
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                canvas.drawRoundRect(RectF(x(6.4f), y(6.2f), x(17.6f), y(12.4f)), 2.0f * s, 2.0f * s, p)
                canvas.drawRoundRect(RectF(x(4.0f), y(10.4f), x(7.2f), y(17.0f)), 1.3f * s, 1.3f * s, p)
                canvas.drawRoundRect(RectF(x(16.8f), y(10.4f), x(20.0f), y(17.0f)), 1.3f * s, 1.3f * s, p)
                canvas.drawRoundRect(RectF(x(6.8f), y(12.8f), x(17.2f), y(17.0f)), 1.0f * s, 1.0f * s, p)
                canvas.drawRoundRect(RectF(x(5.4f), y(17.0f), x(7.4f), y(19.4f)), 0.6f * s, 0.6f * s, p)
                canvas.drawRoundRect(RectF(x(16.6f), y(17.0f), x(18.6f), y(19.4f)), 0.6f * s, 0.6f * s, p)
            }

            WasteFraction.BG -> {
                // Fork & knife (Bio gastronomiczne)
                p.style = Paint.Style.STROKE
                p.color = Color.WHITE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = 1.4f * s
                canvas.drawLine(x(7.2f), y(4.4f), x(7.2f), y(10.2f), p)
                canvas.drawLine(x(9.0f), y(4.4f), x(9.0f), y(10.2f), p)
                canvas.drawLine(x(10.8f), y(4.4f), x(10.8f), y(10.2f), p)
                val forkArc = Path().apply {
                    moveTo(x(7.2f), y(9.8f))
                    quadTo(x(9.0f), y(12.0f), x(10.8f), y(9.8f))
                }
                p.strokeWidth = 1.6f * s
                canvas.drawPath(forkArc, p)
                p.strokeWidth = 2.0f * s
                canvas.drawLine(x(9.0f), y(11.2f), x(9.0f), y(19.6f), p)

                val knife = Path().apply {
                    moveTo(x(15.8f), y(4.4f))
                    cubicTo(x(17.6f), y(6.0f), x(17.8f), y(10.2f), x(16.0f), y(12.4f))
                    lineTo(x(16.0f), y(19.6f))
                }
                p.strokeWidth = 2.1f * s
                canvas.drawPath(knife, p)
            }
        }
    }
}
