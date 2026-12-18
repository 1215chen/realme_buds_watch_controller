package com.cyhao.realmebuds.ui.components

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/**
 * 贴底的弧形提示（RoundToast）：
 * 半透明深色弧带 + 细描边 + 沿弧线排布的文字，约 2 秒后由调用方隐藏。
 *
 * 坐标按 480×480 圆屏等比缩放，因此不同尺寸的圆屏上都是同一比例。
 */
@Composable
fun RoundToast(
    text: String,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = text
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val native = drawContext.canvas.nativeCanvas

        val sx = w / 480f
        val sy = h / 480f

        val band = Path().apply {
            moveTo(118f * sx, 392f * sy)
            quadTo(240f * sx, 471f * sy, 362f * sx, 392f * sy)
        }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 59f * sx
            color = 0xFF55575A.toInt()
            setShadowLayer(4f * sx, 0f, 2f * sy, 0x66000000)
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 55.5f * sx
            color = 0xFF242425.toInt()
        }
        native.drawPath(band, border)
        native.drawPath(band, fill)

        val textPath = Path().apply {
            moveTo(128f * sx, 405f * sy)
            quadTo(240f * sx, 475f * sy, 352f * sx, 405f * sy)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF7F8FA.toInt()
            textSize = 28f * sx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val pathLength = PathMeasure(textPath, false).length
        val maxTextWidth = pathLength - 12f * sx
        val textWidth = textPaint.measureText(text)
        if (textWidth > maxTextWidth) {
            textPaint.textSize = (textPaint.textSize * maxTextWidth / textWidth)
                .coerceAtLeast(18f * sx)
        }
        val hOffset = ((pathLength - textPaint.measureText(text)) / 2f).coerceAtLeast(0f)
        native.drawTextOnPath(text, textPath, hOffset, 0f, textPaint)
    }
}
