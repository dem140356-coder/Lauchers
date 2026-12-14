package com.aura.launcher.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.aura.launcher.ui.theme.HudThemeState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Live sci-fi backdrop: a hex grid with a light wave rolling across it, slowly counter-rotating HUD rings,
 * a scanning line and pulsing corner brackets. Colours follow the selected launcher theme.
 */
@Composable
fun HudBackground(modifier: Modifier = Modifier.fillMaxSize()) {
    val theme = HudThemeState.current
    val inf = rememberInfiniteTransition(label = "hudbg")
    val wave by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "wave"
    )
    val spin by inf.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(36000, easing = LinearEasing)), label = "spin"
    )
    val spinBack by inf.animateFloat(
        360f, 0f,
        infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "spinBack"
    )
    val scan by inf.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(5600, easing = LinearEasing)), label = "scan"
    )
    val blink by inf.animateFloat(
        0.35f, 1f,
        infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "blink"
    )
    val hex = remember { Path() }

    Canvas(modifier = modifier) {
        drawRect(Brush.verticalGradient(listOf(theme.bgTop, theme.bgBottom)))

        val center = Offset(size.width / 2f, size.height * 0.36f)
        when (theme.style) {
            1 -> drawTechGrid(theme.accent, wave, center)
            2 -> drawCircuit(theme.accent, theme.accent2, wave)
            3 -> drawCodeRain(theme.accent, wave)
            4 -> { drawTechGrid(theme.accent, wave, center); drawRadar(theme.accent, theme.accent2, spin * 8f, center) }
            else -> {
        drawCodeRain(theme.accent, wave, strength = 0.28f)
        val r = 30.dp.toPx()
        hex.reset()
        for (i in 0 until 6) {
            val a = (PI / 180.0 * (60 * i - 30)).toFloat()
            val x = r * 0.92f * cos(a)
            val y = r * 0.92f * sin(a)
            if (i == 0) hex.moveTo(x, y) else hex.lineTo(x, y)
        }
        hex.close()

        val w = sqrt(3f) * r
        val h = 1.5f * r
        val maxD = hypot(size.width, size.height)
        val rows = (size.height / h).toInt() + 2
        val cols = (size.width / w).toInt() + 2
        val stroke = Stroke(width = 1.dp.toPx())
        for (row in 0..rows) {
            for (col in 0..cols) {
                val cx = col * w + if (row % 2 == 1) w / 2f else 0f
                val cy = row * h
                val d = hypot(cx - center.x, cy - center.y) / maxD
                val crest = ((sin((d * 7f - wave * 2f) * 2f * PI.toFloat()) + 1f) / 2f).pow(8)
                val alpha = 0.05f + 0.34f * crest
                translate(cx, cy) {
                    drawPath(hex, theme.accent.copy(alpha = alpha), style = stroke)
                }
            }
        }

            }
        }

        drawRings(center, minOf(size.width, size.height) * 0.46f, theme.accent, theme.accent2, spin, spinBack)

        // scan line
        val sy = scan * size.height
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, theme.accent.copy(alpha = 0.16f), Color.Transparent),
                startY = sy - 60.dp.toPx(), endY = sy + 60.dp.toPx()
            ),
            topLeft = Offset(0f, sy - 60.dp.toPx()),
            size = Size(size.width, 120.dp.toPx())
        )

        drawFrame(theme.accent, blink, theme.frame, wave)
    }
}

private fun DrawScope.drawRings(c: Offset, base: Float, a: Color, b: Color, spin: Float, spinBack: Float) {
    val sw = 2.dp.toPx()
    // outer dashed ring
    rotate(spin, c) {
        for (i in 0 until 12) {
            drawArc(
                a.copy(alpha = 0.30f), startAngle = i * 30f, sweepAngle = 16f, useCenter = false,
                topLeft = Offset(c.x - base, c.y - base), size = Size(base * 2, base * 2),
                style = Stroke(sw, cap = StrokeCap.Round)
            )
        }
    }
    // middle ring, opposite direction
    rotate(spinBack, c) {
        val r = base * 0.78f
        drawArc(
            b.copy(alpha = 0.30f), startAngle = 20f, sweepAngle = 110f, useCenter = false,
            topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(sw * 1.6f, cap = StrokeCap.Round)
        )
        drawArc(
            b.copy(alpha = 0.30f), startAngle = 200f, sweepAngle = 110f, useCenter = false,
            topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(sw * 1.6f, cap = StrokeCap.Round)
        )
    }
    // inner tick ring
    rotate(spin * 1.6f, c) {
        val r = base * 0.58f
        for (i in 0 until 48) {
            val ang = (PI / 24.0 * i).toFloat()
            val len = if (i % 4 == 0) 10.dp.toPx() else 5.dp.toPx()
            drawLine(
                a.copy(alpha = 0.28f),
                Offset(c.x + (r - len) * cos(ang), c.y + (r - len) * sin(ang)),
                Offset(c.x + r * cos(ang), c.y + r * sin(ang)),
                strokeWidth = 1.2.dp.toPx()
            )
        }
    }
    drawCircle(a.copy(alpha = 0.18f), radius = base * 0.40f, center = c, style = Stroke(sw))
}

private fun DrawScope.drawTechGrid(accent: Color, wave: Float, c: Offset) {
    val step = 28.dp.toPx()
    val lw = 1.dp.toPx()
    var x = 0f
    while (x <= size.width) {
        val d = kotlin.math.abs(x - c.x) / size.width
        drawLine(accent.copy(alpha = 0.07f + 0.05f * (1f - d)), Offset(x, 0f), Offset(x, size.height), lw)
        x += step
    }
    var y = 0f
    while (y <= size.height) {
        val glow = ((sin(((y / size.height) - wave) * 2f * PI.toFloat()) + 1f) / 2f).pow(10)
        drawLine(accent.copy(alpha = 0.07f + 0.32f * glow), Offset(0f, y), Offset(size.width, y), lw)
        y += step
    }
}

private fun DrawScope.drawCircuit(a: Color, b: Color, wave: Float) {
    val seed = java.util.Random(42)
    val lw = 1.4.dp.toPx()
    for (n in 0 until 34) {
        val x0 = seed.nextFloat() * size.width
        val y0 = seed.nextFloat() * size.height
        val horizontal = seed.nextBoolean()
        val len = (40 + seed.nextInt(120)).dp.toPx()
        val dir = if (seed.nextBoolean()) 1f else -1f
        val x1 = if (horizontal) x0 + len * dir else x0
        val y1 = if (horizontal) y0 else y0 + len * dir
        val x2 = if (horizontal) x1 else x1 + 26.dp.toPx() * dir
        val y2 = if (horizontal) y1 + 26.dp.toPx() * dir else y1
        val col = if (n % 3 == 0) b else a
        drawLine(col.copy(alpha = 0.16f), Offset(x0, y0), Offset(x1, y1), lw)
        drawLine(col.copy(alpha = 0.16f), Offset(x1, y1), Offset(x2, y2), lw)
        drawCircle(col.copy(alpha = 0.35f), 2.5.dp.toPx(), Offset(x2, y2))
        // a bright packet travelling along the trace
        val t = (wave + n * 0.137f) % 1f
        val px = x0 + (x1 - x0) * t
        val py = y0 + (y1 - y0) * t
        drawCircle(col.copy(alpha = 0.85f), 2.dp.toPx(), Offset(px, py))
    }
}

/** Falling code columns. [wave] runs 0..1, so every speed is a whole number and the loop never jumps. */
private fun DrawScope.drawCodeRain(accent: Color, wave: Float, strength: Float = 1f) {
    val cell = 15.dp.toPx()
    val paint = android.graphics.Paint().apply {
        textSize = 12.dp.toPx()
        typeface = android.graphics.Typeface.MONOSPACE
        isAntiAlias = true
    }
    val glyphs = "01ABCDEF<>/#$%&*+=?"
    val columns = (size.width / cell).toInt() + 1
    val rows = (size.height / cell).toInt() + 1
    val tail = 14
    val total = rows + tail
    val canvas = drawContext.canvas.nativeCanvas
    for (c in 0 until columns) {
        val seed = c * 7919 + 13
        val speed = 1 + seed % 3
        val head = ((wave * speed * total + seed % total) % total).toInt()
        for (k in 0 until tail) {
            val row = head - k
            if (row < 0 || row > rows) continue
            val alpha = strength * if (k == 0) 0.85f else 0.42f * (1f - k.toFloat() / tail)
            paint.color = (if (k == 0) Color.White else accent).copy(alpha = alpha).toArgb()
            val g = glyphs[(seed + row * 31 + (wave * 40).toInt() * (if (k < 2) 1 else 0)) % glyphs.length]
            canvas.drawText(g.toString(), c * cell, row * cell, paint)
        }
    }
}

private fun DrawScope.drawRadar(a: Color, b: Color, angle: Float, c: Offset) {
    val r = minOf(size.width, size.height) * 0.46f
    rotate(angle % 360f, c) {
        for (i in 0 until 18) {
            drawArc(
                a.copy(alpha = 0.16f * (1f - i / 18f)), startAngle = -i * 4f, sweepAngle = 4f, useCenter = true,
                topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2)
            )
        }
    }
    val seed = java.util.Random(7)
    repeat(9) {
        val x = c.x + (seed.nextFloat() - 0.5f) * r * 1.6f
        val y = c.y + (seed.nextFloat() - 0.5f) * r * 1.6f
        val pulse = ((angle / 360f + seed.nextFloat()) % 1f)
        drawCircle(b.copy(alpha = 0.7f * (1f - pulse)), 2.dp.toPx() + pulse * 5.dp.toPx(), Offset(x, y))
    }
}

/** Thick glowing outline like a HUD bezel: cut-corner octagon or rounded hex-style frame, plus chevron marks. */
private fun DrawScope.drawFrame(accent: Color, blink: Float, frame: Int, wave: Float) {
    val inset = 3.dp.toPx()
    val w = size.width - inset * 2
    val h = size.height - inset * 2
    val path = Path()
    if (frame == 1) {
        val cut = 30.dp.toPx()
        path.moveTo(inset + cut, inset)
        path.lineTo(inset + w - cut, inset)
        path.lineTo(inset + w, inset + cut)
        path.lineTo(inset + w, inset + h - cut)
        path.lineTo(inset + w - cut, inset + h)
        path.lineTo(inset + cut, inset + h)
        path.lineTo(inset, inset + h - cut)
        path.lineTo(inset, inset + cut)
        path.close()
    } else {
        val cut = 20.dp.toPx()
        val rr = 26.dp.toPx()
        path.moveTo(inset + rr + cut, inset)
        path.lineTo(inset + w - rr - cut, inset)
        path.quadraticBezierTo(inset + w, inset, inset + w, inset + rr + cut)
        path.lineTo(inset + w, inset + h - rr - cut)
        path.quadraticBezierTo(inset + w, inset + h, inset + w - rr - cut, inset + h)
        path.lineTo(inset + rr + cut, inset + h)
        path.quadraticBezierTo(inset, inset + h, inset, inset + h - rr - cut)
        path.lineTo(inset, inset + rr + cut)
        path.quadraticBezierTo(inset, inset, inset + rr + cut, inset)
        path.close()
    }
    drawPath(path, accent.copy(alpha = 0.10f + 0.10f * blink), style = Stroke(width = 12.dp.toPx()))
    drawPath(path, accent.copy(alpha = 0.55f + 0.35f * blink), style = Stroke(width = 2.5.dp.toPx()))

    // chevron marks running along the left and right edges
    val n = 7
    for (k in 0 until n) {
        val phase = ((wave * n) - k + n) % n
        val al = (0.25f + 0.6f * (1f - phase / n)).coerceIn(0.1f, 0.9f)
        val yy = size.height * (0.30f + 0.06f * k)
        val tri = Path().apply {
            moveTo(inset + 2.dp.toPx(), yy)
            lineTo(inset + 11.dp.toPx(), yy + 6.dp.toPx())
            lineTo(inset + 2.dp.toPx(), yy + 12.dp.toPx())
            close()
        }
        drawPath(tri, accent.copy(alpha = al))
        val tri2 = Path().apply {
            moveTo(size.width - inset - 2.dp.toPx(), yy)
            lineTo(size.width - inset - 11.dp.toPx(), yy + 6.dp.toPx())
            lineTo(size.width - inset - 2.dp.toPx(), yy + 12.dp.toPx())
            close()
        }
        drawPath(tri2, accent.copy(alpha = al))
    }
    // top & bottom bright segments
    val seg = 70.dp.toPx()
    drawLine(accent.copy(alpha = 0.95f), Offset(size.width / 2 - seg, inset), Offset(size.width / 2 + seg, inset), 5.dp.toPx(), StrokeCap.Square)
    drawLine(accent.copy(alpha = 0.95f), Offset(size.width / 2 - seg, size.height - inset), Offset(size.width / 2 + seg, size.height - inset), 5.dp.toPx(), StrokeCap.Square)
}

/** Slide-up + fade-in when a section first appears; [delayMs] staggers neighbouring sections. */
fun Modifier.hudEntrance(delayMs: Int = 0): Modifier = composed {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        shown = true
    }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(600), label = "entrance")
    graphicsLayer {
        alpha = a
        translationY = (1f - a) * 48f
    }
}
