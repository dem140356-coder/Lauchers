package com.aura.launcher.ui.components

import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.ui.theme.AuraColors
import com.aura.launcher.ui.theme.HudThemeState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Angled side panel: slanted inner edge like the data wings of a sci-fi dashboard. */
private fun wingShape(leftWing: Boolean): Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val cut = h * 0.16f
    if (leftWing) {
        moveTo(0f, cut); lineTo(cut, 0f); lineTo(w, h * 0.12f); lineTo(w, h * 0.88f); lineTo(cut, h); lineTo(0f, h - cut)
    } else {
        moveTo(0f, h * 0.12f); lineTo(w - cut, 0f); lineTo(w, cut); lineTo(w, h - cut); lineTo(w - cut, h); lineTo(0f, h * 0.88f)
    }
    close()
}

/** Live system read-outs (battery, radios, storage, date) in two angled wings around an analog clock. */
@Composable
fun HudInfoRow(batteryPercent: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var wifi by remember { mutableStateOf(false) }
    var bt by remember { mutableStateOf(false) }
    var storage by remember { mutableStateOf(Triple(0.0, 0.0, 0.0)) } // total, free, used (GB)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            wifi = runCatching {
                (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled
            }.getOrDefault(false)
            bt = runCatching {
                (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true
            }.getOrDefault(false)
            storage = runCatching {
                val st = StatFs(Environment.getDataDirectory().path)
                val gb = 1024.0 * 1024.0 * 1024.0
                val total = st.blockCountLong * st.blockSizeLong / gb
                val free = st.availableBlocksLong * st.blockSizeLong / gb
                Triple(total, free, total - free)
            }.getOrDefault(Triple(0.0, 0.0, 0.0))
            now = System.currentTimeMillis()
            delay(4000L)
        }
    }

    Row(
        modifier = modifier.fillMaxWidth().height(124.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Wing(leftWing = true, modifier = Modifier.weight(1f)) {
            WingTitle("SYSTEM")
            WingLine("BATTERY", "$batteryPercent%", batteryPercent < 20)
            WingLine("WI-FI", if (wifi) "ON" else "OFF", false)
            WingLine("BLUETOOTH", if (bt) "ON" else "OFF", false)
        }
        AnalogClock(modifier = Modifier.size(112.dp))
        Wing(leftWing = false, modifier = Modifier.weight(1f)) {
            WingTitle("STORAGE")
            WingLine("TOTAL", "%.0f GB".format(storage.first), false)
            WingLine("FREE", "%.1f GB".format(storage.second), false)
            WingLine("USED", "%.1f GB".format(storage.third), false)
            Text(
                SimpleDateFormat("EEE dd MMM", Locale.getDefault()).format(Date(now)).uppercase(),
                color = AuraColors.Violet, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun Wing(leftWing: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = wingShape(leftWing),
        color = AuraColors.CardGlass,
        border = BorderStroke(1.dp, AuraColors.Cyan.copy(alpha = 0.55f)),
        modifier = modifier.height(104.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) { content() }
    }
}

@Composable
private fun WingTitle(t: String) {
    Text(t, color = AuraColors.Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
}

@Composable
private fun WingLine(label: String, value: String, alert: Boolean) {
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = AuraColors.TextSecondary, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
        Text(
            value, color = if (alert) AuraColors.Rose else AuraColors.TextPrimary,
            fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace
        )
    }
}

/** Analog clock with tick ring, glowing hands and a sweeping second hand. */
@Composable
fun AnalogClock(modifier: Modifier = Modifier) {
    var millis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            millis = System.currentTimeMillis()
            delay(50L)
        }
    }
    val accent = HudThemeState.current.accent
    val accent2 = HudThemeState.current.accent2
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
    val min = cal.get(Calendar.MINUTE) + sec / 60f
    val hr = (cal.get(Calendar.HOUR) % 12) + min / 60f

    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f - 3.dp.toPx()
        drawCircle(Color(0xCC050A12), r, c)
        drawCircle(accent.copy(alpha = 0.85f), r, c, style = Stroke(2.5.dp.toPx()))
        drawCircle(accent.copy(alpha = 0.25f), r - 7.dp.toPx(), c, style = Stroke(1.dp.toPx()))
        for (i in 0 until 60) {
            val a = (Math.PI / 30.0 * i).toFloat()
            val len = if (i % 5 == 0) 7.dp.toPx() else 3.dp.toPx()
            val r1 = r - 9.dp.toPx()
            drawLine(
                accent.copy(alpha = if (i % 5 == 0) 0.9f else 0.4f),
                Offset(c.x + (r1 - len) * sin(a), c.y - (r1 - len) * cos(a)),
                Offset(c.x + r1 * sin(a), c.y - r1 * cos(a)),
                strokeWidth = 1.2.dp.toPx()
            )
        }
        fun hand(angleDeg: Float, length: Float, width: Float, color: Color) {
            rotate(angleDeg, c) {
                drawLine(color, c, Offset(c.x, c.y - length), strokeWidth = width, cap = StrokeCap.Round)
            }
        }
        hand(hr / 12f * 360f, r * 0.42f, 4.dp.toPx(), Color.White)
        hand(min / 60f * 360f, r * 0.62f, 2.6.dp.toPx(), accent)
        hand(sec / 60f * 360f, r * 0.72f, 1.4.dp.toPx(), accent2)
        drawCircle(accent2, 4.dp.toPx(), c)
    }
}

// Coarse world map (56 x 22 cells). Each row lists the longitude spans that are land.
private val MAP_ROWS: List<List<IntRange>> = listOf(
    listOf(),
    listOf(4..15, 19..24, 31..52),
    listOf(2..16, 19..25, 30..53),
    listOf(3..17, 28..53),
    listOf(4..17, 27..52),
    listOf(5..16, 27..51),
    listOf(6..15, 26..50),
    listOf(6..14, 26..36, 38..49),
    listOf(7..13, 25..37, 38..47),
    listOf(8..12, 25..37, 37..45),
    listOf(9..12, 25..37, 40..43, 46..50),
    listOf(12..17, 26..36, 46..49),
    listOf(12..19, 28..35, 46..53),
    listOf(13..20, 29..35, 47..54),
    listOf(14..20, 29..34),
    listOf(14..19, 29..34, 49..54),
    listOf(14..18, 30..34, 48..54),
    listOf(14..18, 30..33, 49..54),
    listOf(14..17, 31..33, 50..54),
    listOf(14..16),
    listOf(14..15),
    listOf()
)

/** Dot-matrix world map with a few blinking "city" beacons, drawn behind the AI orb. */
@Composable
fun WorldMapDots(modifier: Modifier = Modifier) {
    val accent = HudThemeState.current.accent
    val inf = rememberInfiniteTransition(label = "map")
    val blink by inf.animateFloat(
        0.2f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Reverse), label = "blink"
    )
    val beacons = remember { listOf(11 to 6, 29 to 5, 42 to 8, 16 to 13, 50 to 15, 31 to 11) }
    Canvas(modifier = modifier) {
        val cols = 56
        val rows = MAP_ROWS.size
        val cell = minOf(size.width / cols, size.height / rows)
        val ox = (size.width - cell * cols) / 2f
        val oy = (size.height - cell * rows) / 2f
        MAP_ROWS.forEachIndexed { y, spans ->
            spans.forEach { span ->
                for (x in span) {
                    drawCircle(
                        accent.copy(alpha = 0.34f),
                        radius = cell * 0.28f,
                        center = Offset(ox + x * cell + cell / 2f, oy + y * cell + cell / 2f)
                    )
                }
            }
        }
        beacons.forEachIndexed { i, (x, y) ->
            val a = if (i % 2 == 0) blink else 1.2f - blink
            val p = Offset(ox + x * cell + cell / 2f, oy + y * cell + cell / 2f)
            drawCircle(accent.copy(alpha = a.coerceIn(0.1f, 1f)), cell * 0.55f, p)
            drawCircle(accent.copy(alpha = 0.35f * a.coerceIn(0f, 1f)), cell * 1.4f, p, style = Stroke(1.dp.toPx()))
        }
    }
}
