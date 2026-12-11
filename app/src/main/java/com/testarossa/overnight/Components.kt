package com.testarossa.overnight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.testarossa.overnight.ui.theme.Cream
import com.testarossa.overnight.ui.theme.Dim
import com.testarossa.overnight.ui.theme.Faint
import com.testarossa.overnight.ui.theme.GenericGrey
import com.testarossa.overnight.ui.theme.Hairline
import com.testarossa.overnight.ui.theme.Lamp
import com.testarossa.overnight.ui.theme.LampInk
import com.testarossa.overnight.ui.theme.Sage
import com.testarossa.overnight.ui.theme.Surface1
import com.testarossa.overnight.ui.theme.Terracotta
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
fun Eyebrow(text: String, color: Color = Faint) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color)
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Surface1).padding(18.dp)
    ) { content() }
}

@Composable
fun LampButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (enabled) Lamp else Surface1)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 16.dp, horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge,
            color = if (enabled) LampInk else Faint)
    }
}

@Composable
fun QuietButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .border(1.dp, Hairline, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp, horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) Cream else Faint)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (selected) Lamp else Surface1)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
            color = if (selected) LampInk else Dim)
    }
}

@Composable
fun Attribution(text: String = "Data by CoinGecko. Sleep distributions, thresholds and replays are Overnight's own arithmetic over CoinGecko candles, not a CoinGecko field.") {
    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
        color = Faint)
}

@Composable
fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Dim,
            modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = Cream)
    }
}

/** One scale for a coin and its control, or the comparison is a lie. */
data class DipScale(val top: Double, val bottom: Double) {
    fun y(v: Double, height: Float): Float =
        ((top - v.coerceIn(bottom, top)) / (top - bottom) * height).toFloat()
    companion object {
        fun forDips(dips: List<Double>): DipScale {
            val worst = dips.minOrNull() ?: -10.0
            return DipScale(top = 12.0, bottom = max(-100.0, min(-16.0, worst * 1.14 - 2)))
        }
    }
}

/**
 * The strip: one mark per sleep that really happened, calmest to deepest.
 * Not a histogram, not a curve — 33 marks means 33 sleeps, and tapping one
 * replays that exact night. Marks above the frame (a sleep that only ever
 * rose) are capped at the top and the caption says so; the dip itself is
 * printed when the night opens.
 */
@Composable
fun SleepStrip(
    marks: List<Mark>,
    medianPct: Double?,
    scale: DipScale,
    modifier: Modifier = Modifier,
    heightDp: Int = 150,
    thresholdPct: Int? = null,
    onTapMark: ((Mark) -> Unit)? = null,
) {
    val sorted = marks.sortedByDescending { it.dipPct }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = Faint, fontFeatureSettings = "tnum")
    Canvas(
        modifier.fillMaxWidth().height(heightDp.dp)
            .then(
                if (onTapMark == null || sorted.isEmpty()) Modifier
                else Modifier.pointerInput(sorted) {
                    detectTapGestures { offset ->
                        val plotW = size.width - 34.dp.toPx()
                        val i = ((offset.x - 34.dp.toPx()) / plotW * sorted.size)
                            .toInt().coerceIn(0, sorted.size - 1)
                        onTapMark(sorted[i])
                    }
                }
            )
    ) {
        val gutter = 34.dp.toPx()
        val plotW = size.width - gutter
        fun line(v: Double, color: Color, dashed: Boolean = false, width: Float = 1.dp.toPx()) {
            if (v < scale.bottom || v > scale.top) return
            val y = scale.y(v, size.height)
            drawLine(color, Offset(gutter, y), Offset(size.width, y), width,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(7f, 7f)) else null)
            drawText(measurer, if (v == 0.0) "0" else "−${abs(v).toInt()}%",
                Offset(0f, y - 7.dp.toPx()), labelStyle.copy(color = if (dashed) GenericGrey else Faint))
        }
        line(0.0, Hairline, width = 1.2.dp.toPx())
        line(-10.0, GenericGrey, dashed = true)
        thresholdPct?.let { line(it.toDouble(), Lamp.copy(alpha = 0.75f)) }
        if (sorted.isEmpty()) return@Canvas
        val slot = plotW / sorted.size
        val medianIndex = medianPct?.let { m ->
            sorted.indices.minByOrNull { abs(sorted[it].dipPct - m) }
        }
        sorted.forEachIndexed { i, mark ->
            val x = gutter + slot * (i + 0.5f)
            val isMedian = i == medianIndex
            val color = when {
                isMedian -> Lamp
                mark.dipPct >= 0 -> Sage
                mark.dipPct <= -10 -> Terracotta
                else -> Cream.copy(alpha = 0.72f)
            }
            val y0 = scale.y(0.0, size.height)
            val y1 = scale.y(mark.dipPct, size.height)
            drawLine(color, Offset(x, y0), Offset(x, if (abs(y1 - y0) < 3f) y0 + 3f else y1),
                strokeWidth = if (isMedian) 3.4.dp.toPx() else max(1.6f, min(3.dp.toPx(), slot * 0.42f)),
                cap = StrokeCap.Round)
            if (isMedian) drawCircle(Lamp, 3.6.dp.toPx(), Offset(x, y1))
        }
    }
}

/** The same marks, one line high, for tonight's examples and the control. */
@Composable
fun MiniStrip(dips: List<Double>, scale: DipScale, modifier: Modifier = Modifier, heightDp: Int = 44) {
    val sorted = dips.sortedDescending()
    Canvas(modifier.fillMaxWidth().height(heightDp.dp)) {
        val y0 = scale.y(0.0, size.height)
        drawLine(Hairline, Offset(0f, y0), Offset(size.width, y0), 1.dp.toPx())
        if (-10.0 >= scale.bottom) {
            val y = scale.y(-10.0, size.height)
            drawLine(GenericGrey, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        if (sorted.isEmpty()) return@Canvas
        val slot = size.width / sorted.size
        sorted.forEachIndexed { i, dip ->
            val x = slot * (i + 0.5f)
            val y1 = scale.y(dip, size.height)
            drawLine(
                when { dip >= 0 -> Sage; dip <= -10 -> Terracotta; else -> Cream.copy(alpha = 0.7f) },
                Offset(x, y0), Offset(x, if (abs(y1 - y0) < 2.5f) y0 + 2.5f else y1),
                strokeWidth = max(1.2f, min(2.4.dp.toPx(), slot * 0.45f)), cap = StrokeCap.Round,
            )
        }
    }
}

/** Episodes below a line in a displayed staircase — presentation of the path
 *  on screen; the server's counts are printed beside it. */
fun episodeStarts(path: List<PathPoint>, linePct: Double): List<PathPoint> {
    val out = mutableListOf<PathPoint>()
    var below = false
    for (p in path) {
        val now = p.changePct <= linePct
        if (now && !below && p.offsetHours > 0) out += p
        below = now
    }
    return out
}

/**
 * A night drawing itself. The staircase is the data: the line holds the last
 * hourly close, then jumps when the next close exists. Dead hours stay holes
 * in time, nothing is smoothed, and the two lines are the whole argument —
 * everyone's grey −10%, and this coin's own line in lamp yellow.
 */
@Composable
fun ReplayCanvas(
    sleep: Sleep,
    progressHours: Float,
    calibratedPct: Int?,
    modifier: Modifier = Modifier,
    heightDp: Int = 300,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.5.sp, color = Faint, fontFeatureSettings = "tnum")
    val path = sleep.path.sortedBy { it.offsetHours }
    val total = max(8.0, path.maxOfOrNull { it.offsetHours } ?: 8.0)
    val top = min(60.0, max(14.0, (path.maxOfOrNull { it.changePct } ?: 0.0) * 1.15 + 3))
    val bottom = max(-100.0, min(-18.0, min(sleep.dipPct, (calibratedPct ?: -10).toDouble()) * 1.14 - 3))
    val scale = DipScale(top, bottom)
    Canvas(modifier.fillMaxWidth().height(heightDp.dp)) {
        val gutter = 38.dp.toPx()
        val plotW = size.width - gutter - 6.dp.toPx()
        fun x(h: Double) = gutter + (h / total * plotW).toFloat()
        fun hLine(v: Double, color: Color, dashed: Boolean, label: String, labelColor: Color) {
            if (v < scale.bottom || v > scale.top) return
            val y = scale.y(v, size.height)
            drawLine(color, Offset(gutter, y), Offset(gutter + plotW, y),
                if (dashed) 1.2.dp.toPx() else 1.4.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null)
            drawText(measurer, label, Offset(0f, y - 7.dp.toPx()), labelStyle.copy(color = labelColor))
        }
        // hour ticks
        for (h in 0..total.toInt()) {
            drawLine(Hairline.copy(alpha = 0.45f), Offset(x(h.toDouble()), 0f),
                Offset(x(h.toDouble()), size.height), 1f)
        }
        hLine(0.0, Hairline, false, "0", Faint)
        hLine(-10.0, GenericGrey, true, "−10%", GenericGrey)
        calibratedPct?.let { hLine(it.toDouble(), Lamp, false, "−${abs(it)}%", Lamp) }

        val progress = progressHours.toDouble().coerceIn(0.0, total)
        val shown = path.filter { it.offsetHours <= progress }
        if (shown.isEmpty()) return@Canvas
        var prev = shown.first()
        for (p in shown.drop(1)) {
            val yPrev = scale.y(prev.changePct, size.height)
            val yP = scale.y(p.changePct, size.height)
            drawLine(Cream, Offset(x(prev.offsetHours), yPrev), Offset(x(p.offsetHours), yPrev),
                2.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(
                if (p.changePct < prev.changePct) Terracotta else Cream,
                Offset(x(p.offsetHours), yPrev), Offset(x(p.offsetHours), yP),
                2.6.dp.toPx(), cap = StrokeCap.Round,
            )
            prev = p
        }
        // the line holds the last close until the next one exists
        val headY = scale.y(prev.changePct, size.height)
        drawLine(Cream, Offset(x(prev.offsetHours), headY), Offset(x(progress), headY),
            2.6.dp.toPx(), cap = StrokeCap.Round)
        // where the generic alert would have lit the phone
        episodeStarts(path, -10.0).filter { it.offsetHours <= progress }.forEach { p ->
            val c = Offset(x(p.offsetHours), scale.y(p.changePct, size.height))
            drawCircle(Terracotta.copy(alpha = 0.25f), 10.dp.toPx(), c)
            drawCircle(Terracotta, 4.dp.toPx(), c)
        }
        calibratedPct?.let { line ->
            episodeStarts(path, line.toDouble()).filter { it.offsetHours <= progress }.forEach { p ->
                val c = Offset(x(p.offsetHours), scale.y(p.changePct, size.height))
                drawCircle(Lamp.copy(alpha = 0.3f), 12.dp.toPx(), c)
                drawCircle(Lamp, 4.6.dp.toPx(), c)
            }
        }
        drawCircle(Lamp, 5.dp.toPx(), Offset(x(progress), headY))
        drawCircle(Lamp.copy(alpha = 0.25f), 10.dp.toPx(), Offset(x(progress), headY))
    }
}

@Composable
fun Crescent(modifier: Modifier = Modifier, sizeDp: Int = 26, color: Color = Cream) {
    Canvas(modifier.size(sizeDp.dp)) {
        val r = size.minDimension / 2f
        drawCircle(color, r, center)
        drawCircle(com.testarossa.overnight.ui.theme.Ink, r * 0.92f,
            Offset(center.x + r * 0.52f, center.y - r * 0.18f))
    }
}

@Composable
fun Gap(dp: Int) = Spacer(Modifier.height(dp.dp))
