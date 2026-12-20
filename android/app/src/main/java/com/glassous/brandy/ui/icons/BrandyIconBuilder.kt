package com.glassous.brandy.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal const val BrandyIconStroke = 1.8f
private val StrokeBrush = SolidColor(Color.Black)

/**
 * Builds a minimalist 24×24 monoline icon using uniform stroke weight,
 * round caps, and round joins for a cohesive, modern aesthetic.
 */
internal fun brandyIcon(
    name: String,
    autoMirror: Boolean = false,
    strokeWidth: Float = BrandyIconStroke,
    block: BrandyIconScope.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = "Brandy.$name",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = autoMirror,
).apply {
    BrandyIconScope(this, strokeWidth).block()
}.build()

internal class BrandyIconScope(
    private val builder: ImageVector.Builder,
    private val defaultStroke: Float,
) {
    fun stroke(
        width: Float = defaultStroke,
        cap: StrokeCap = StrokeCap.Round,
        join: StrokeJoin = StrokeJoin.Round,
        alpha: Float = 1f,
        pathData: PathBuilder.() -> Unit,
    ) {
        builder.path(
            fill = null,
            stroke = StrokeBrush,
            strokeAlpha = alpha,
            strokeLineWidth = width,
            strokeLineCap = cap,
            strokeLineJoin = join,
            pathBuilder = pathData,
        )
    }

    fun fill(
        alpha: Float = 1f,
        fillType: PathFillType = PathFillType.NonZero,
        pathData: PathBuilder.() -> Unit,
    ) {
        builder.path(
            fill = StrokeBrush,
            fillAlpha = alpha,
            pathFillType = fillType,
            pathBuilder = pathData,
        )
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = defaultStroke) {
        stroke(width = width) {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
    }

    fun circle(cx: Float, cy: Float, r: Float, width: Float = defaultStroke) {
        stroke(width = width) {
            moveTo(cx + r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, cx - r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, cx + r, cy)
            close()
        }
    }

    fun dot(cx: Float, cy: Float, r: Float = 1.05f, alpha: Float = 1f) {
        fill(alpha = alpha) {
            moveTo(cx + r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, cx - r, cy)
            arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, cx + r, cy)
            close()
        }
    }

    fun roundRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float,
        width: Float = defaultStroke,
        fillAlpha: Float = 0f,
    ) {
        val r = radius.coerceAtMost(minOf(right - left, bottom - top) / 2f)
        val drawPath: PathBuilder.() -> Unit = {
            moveTo(left + r, top)
            lineTo(right - r, top)
            quadTo(right, top, right, top + r)
            lineTo(right, bottom - r)
            quadTo(right, bottom, right - r, bottom)
            lineTo(left + r, bottom)
            quadTo(left, bottom, left, bottom - r)
            lineTo(left, top + r)
            quadTo(left, top, left + r, top)
            close()
        }
        if (fillAlpha > 0f) {
            fill(alpha = fillAlpha, pathData = drawPath)
        }
        if (width > 0f) {
            stroke(width = width, pathData = drawPath)
        }
    }
}
