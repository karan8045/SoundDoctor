package org.sounddoctor.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import org.sounddoctor.domain.*
import java.text.DateFormat
import java.util.*
import kotlin.math.*

val Cyan = Color(0xFF65F0EF)
val Mint = Color(0xFF73E4AD)
val Amber = Color(0xFFFFCA75)
val Red = Color(0xFFFF8A86)
val Muted = Color(0xFF9BAEBB)
val Ink = Color(0xFF080D11)
val Panel = Color(0xFF121C23)
val Line = Color(0xFF26353D)
val White = Color(0xFFF1F7FA)
val Round = RoundedCornerShape(22.dp)
val LocalMotion = staticCompositionLocalOf { true }
val LocalTouch = staticCompositionLocalOf { true }
fun date(t: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))
fun fmt(v: Double, digits: Int = 1) = String.format(Locale.US, "%.${digits}f", v)
fun color(f: Finding) = when (f) {
    Finding.NORMAL -> Mint
    Finding.SIGNIFICANT, Finding.REPEAT -> Red
    else -> Amber
}
@Composable fun Block(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(Round).background(Panel).border(1.dp, Line, Round).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}
@Composable fun Label(text: String, color: Color = Muted) {
    Text(text.uppercase(), color = color, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
}
@Composable fun Title(text: String, color: Color = White) {
    Text(text, color = color, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold)
}
@Composable fun Hint(text: String, color: Color = Muted) {
    Text(text, color = color, fontSize = 14.sp, lineHeight = 21.sp)
}
@Composable fun Action(text: String, primary: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    val feedback = LocalHapticFeedback.current
    val haptics = LocalTouch.current
    Button(onClick = {
        if (haptics) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        click()
    }, modifier = Modifier.fillMaxWidth().heightIn(min = 51.dp), enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (primary) Cyan else Line,
            contentColor = if (primary) Ink else White)) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}
@Composable fun Field(label: String, value: String, max: Int = 60, onChange: (String) -> Unit) {
    OutlinedTextField(value, { onChange(it.take(max)) }, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), singleLine = max <= 60)
}
@Composable fun Confirm(title: String, text: String, yes: String, dismiss: () -> Unit, action: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Title(title) }, text = { Hint(text) },
        confirmButton = { TextButton(onClick = { dismiss(); action() }) { Text(yes) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable fun Dial(caption: String, detail: String, fraction: Float = 0f, click: () -> Unit) {
    val motion = LocalMotion.current
    val phase = if (motion && fraction == 0f) {
        val loop = rememberInfiniteTransition(label = "ready")
        loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "glow").value
    } else .4f
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(235.dp).clip(CircleShape).clickable(role = Role.Button, onClick = click),
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val radius = size.minDimension * .49f
                drawCircle(Brush.radialGradient(listOf(Color(0xFF124048), Color(0xFF0C1F26), Ink)), radius)
                drawCircle(Cyan.copy(alpha = .2f + .12f * phase), radius * .83f, style = Stroke(1.dp.toPx()))
                for (i in 0 until 100) {
                    val a = (i * 2 * PI / 100 - PI / 2)
                    val u = Offset(cos(a).toFloat(), sin(a).toFloat())
                    val color = if (i < fraction * 100) Cyan else if (i % 5 == 0) Cyan.copy(.65f) else Line
                    drawLine(color, center + u * radius * (if (i % 5 == 0) .87f else .91f),
                        center + u * radius * .96f, 2.dp.toPx(), StrokeCap.Round)
                }
                // Brand glyph, never shown as a live signal.
                for ((i, h) in listOf(5, 12, 19, 9, 5).withIndex()) {
                    val x = center.x + (i - 2) * 9.dp.toPx()
                    val y = center.y - 34.dp.toPx()
                    drawLine(Cyan, Offset(x, y - h.dp.toPx()), Offset(x, y + h.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = 22.dp)) {
                Title(caption)
                Hint(detail, Cyan)
            }
        }
    }
}

@Composable fun Plot(name: String, data: DoubleArray, tint: Color = Cyan, other: DoubleArray? = null, signed: Boolean = false) {
    Label(name)
    Canvas(Modifier.fillMaxWidth().height(105.dp).clip(RoundedCornerShape(10.dp)).background(Ink)
        .semantics { contentDescription = name }.padding(6.dp)) {
        for (i in 1..3) drawLine(Line, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4))
        val top = max(data.maxOfOrNull { abs(it) } ?: 0.0, other?.maxOfOrNull { abs(it) } ?: 0.0).coerceAtLeast(1e-12)
        fun trace(a: DoubleArray, color: Color) {
            val path = Path()
            for (i in a.indices) {
                val x = size.width * i / max(1, a.lastIndex)
                val y = size.height * (if (signed) .5f - .48f * (a[i] / top).toFloat() else .97f - .94f * (a[i] / top).toFloat())
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                if (a.size <= 20) drawCircle(color, 3.dp.toPx(), Offset(x, y))
            }
            drawPath(path, color, style = Stroke(1.5.dp.toPx()))
        }
        if (other != null) trace(other, Amber)
        trace(data, tint)
    }
}
@Composable fun Heat(name: String, rows: List<DoubleArray>) {
    Label(name)
    Canvas(Modifier.fillMaxWidth().height(145.dp).clip(RoundedCornerShape(10.dp))
        .semantics { contentDescription = name }) {
        if (rows.isEmpty()) return@Canvas
        val min = rows.minOf { it.min() }
        val span = (rows.maxOf { it.max() } - min).coerceAtLeast(1e-10)
        val w = size.width / rows.size
        val h = size.height / rows.first().size
        rows.forEachIndexed { i, row -> row.forEachIndexed { j, v ->
            val u = ((v - min) / span).toFloat()
            val paint = if (u < .65) lerp(Ink, Color(0xFF146B85), u / .65f) else lerp(Color(0xFF146B85), Cyan, (u - .65f) / .35f)
            drawRect(paint, Offset(i * w, size.height - (j + 1) * h), Size(w + 1, h + 1))
        } }
    }
}
