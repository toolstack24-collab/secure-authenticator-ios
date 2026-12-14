package com.secureauth.authenticator.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.secureauth.authenticator.ui.theme.SecureTheme

/** The Secure Authenticator mark: a gradient shield with a keyhole. Drawn in code, no bitmap. */
@Composable
fun BrandLogo(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val c = SecureTheme.colors
    Canvas(modifier.size(size)) { drawShield(Offset.Zero, this.size, c.cyan, c.accent, c.violet) }
}

/** Draws the shield (designed on a 40 x 52 grid) centred inside [topLeft]/[box]. */
fun DrawScope.drawShield(topLeft: Offset, box: Size, c1: Color, c2: Color, c3: Color) {
    val s = minOf(box.width / 40f, box.height / 52f)
    val ox = topLeft.x + (box.width - 40f * s) / 2f
    val oy = topLeft.y + (box.height - 52f * s) / 2f
    fun Path.m(x: Float, y: Float) = moveTo(ox + x * s, oy + y * s)
    fun Path.l(x: Float, y: Float) = lineTo(ox + x * s, oy + y * s)
    fun Path.c(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
        cubicTo(ox + x1 * s, oy + y1 * s, ox + x2 * s, oy + y2 * s, ox + x3 * s, oy + y3 * s)

    val shield = Path().apply {
        m(20f, 0f); l(40f, 7.5f); l(40f, 24f); c(40f, 37f, 31.5f, 47.5f, 20f, 52f)
        c(8.5f, 47.5f, 0f, 37f, 0f, 24f); l(0f, 7.5f); close()
    }
    drawPath(shield, Brush.linearGradient(listOf(c1, c2, c3), start = Offset(ox, oy), end = Offset(ox + 40f * s, oy + 52f * s)))
    val bevel = Path().apply { m(20f, 3.5f); l(37f, 10f); l(37f, 24f); c(37f, 35.3f, 29.8f, 44.4f, 20f, 48.5f); close() }
    drawPath(bevel, Color.White.copy(alpha = 0.15f))
    drawCircle(Color.White, radius = 6f * s, center = Offset(ox + 20f * s, oy + 16f * s))
    val stem = Path().apply { m(17.2f, 20f); l(22.8f, 20f); l(24.5f, 34f); l(15.5f, 34f); close() }
    drawPath(stem, Color.White)
}

/** Empty-state illustration: glowing shield with an orbit ring and sparkles. */
@Composable
fun EmptyIllustration(modifier: Modifier = Modifier, size: Dp = 180.dp) {
    val c = SecureTheme.colors
    Canvas(modifier.size(size)) {
        val center = Offset(this.size.width / 2, this.size.height / 2)
        val r = this.size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.30f), Color.Transparent), center, r), r, center)
        val sw = this.size.width * 0.36f
        val sh = sw * 1.3f
        drawShield(Offset(center.x - sw / 2, center.y - sh / 2), Size(sw, sh), c.cyan, c.accent, c.violet)
        drawOval(
            Brush.linearGradient(listOf(c.cyan.copy(alpha = 0.8f), c.violet.copy(alpha = 0.15f))),
            topLeft = Offset(this.size.width * 0.05f, this.size.height * 0.40f),
            size = Size(this.size.width * 0.9f, this.size.height * 0.26f),
            style = Stroke(width = 2.dp.toPx()),
        )
        listOf(Offset(0.18f, 0.20f) to 3f, Offset(0.84f, 0.16f) to 2.4f, Offset(0.88f, 0.76f) to 3.4f, Offset(0.12f, 0.82f) to 2.2f)
            .forEach { (o, rad) -> drawCircle(c.cyan.copy(alpha = 0.85f), rad.dp.toPx(), Offset(this.size.width * o.x, this.size.height * o.y)) }
    }
}
