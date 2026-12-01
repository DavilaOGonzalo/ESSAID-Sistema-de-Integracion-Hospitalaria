package com.essaid.user.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Bright EssAid mark: a heart and care cross set over a connected, two-tone network. */
@Composable
fun EssAidMark(modifier: Modifier = Modifier, size: Dp = 42.dp) {
    Canvas(modifier.size(size)) {
        val scale = this.size.minDimension / 64f
        fun point(x: Float, y: Float) = Offset(x * scale, y * scale)
        val teal = Color(0xFF18B5A4)
        val purple = Color(0xFF6455E8)
        val mint = Color(0xFF9CF2D6)
        val gold = Color(0xFFFFD166)
        drawRoundRect(
            brush = Brush.linearGradient(listOf(purple, Color(0xFF7667F0), teal)),
            size = this.size,
            cornerRadius = CornerRadius(19f * scale),
        )
        // Soft orbit details give the mark warmth while keeping it legible at app-icon size.
        drawCircle(Color.White.copy(alpha = .13f), 15f * scale, point(52f, 13f))
        drawCircle(Color(0xFF1D3F9B).copy(alpha = .18f), 17f * scale, point(9f, 56f))

        val heart = Path().apply {
            moveTo(point(32f, 52f).x, point(32f, 52f).y)
            cubicTo(point(28f, 48f).x, point(28f, 48f).y, point(12f, 38f).x, point(12f, 38f).y, point(12f, 27f).x, point(12f, 27f).y)
            cubicTo(point(12f, 17f).x, point(12f, 17f).y, point(24f, 14f).x, point(24f, 14f).y, point(32f, 23f).x, point(32f, 23f).y)
            cubicTo(point(40f, 14f).x, point(40f, 14f).y, point(52f, 17f).x, point(52f, 17f).y, point(52f, 27f).x, point(52f, 27f).y)
            cubicTo(point(52f, 38f).x, point(52f, 38f).y, point(36f, 48f).x, point(36f, 48f).y, point(32f, 52f).x, point(32f, 52f).y)
            close()
        }
        drawPath(heart, Color.White)
        drawPath(heart, Color.White.copy(alpha = .72f), style = Stroke(width = 1.25f * scale))

        // Rounded mint cross: the recognizable clinical symbol at the heart of the brand.
        val center = point(32f, 32f)
        val bar = 7f * scale
        val arm = 10f * scale
        drawRoundRect(teal, Offset(center.x - bar / 2f, center.y - arm), Size(bar, arm * 2f), cornerRadius = CornerRadius(3.5f * scale))
        drawRoundRect(teal, Offset(center.x - arm, center.y - bar / 2f), Size(arm * 2f, bar), cornerRadius = CornerRadius(3.5f * scale))

        drawCircle(gold, 3f * scale, point(12f, 14f))
        drawCircle(mint, 2.5f * scale, point(53f, 47f))
        drawLine(Color.White.copy(alpha = .8f), point(14f, 15f), point(21f, 21f), 1.5f * scale, cap = StrokeCap.Round)
        drawLine(Color.White.copy(alpha = .8f), point(44f, 43f), point(51f, 47f), 1.5f * scale, cap = StrokeCap.Round)
    }
}
