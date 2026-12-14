package org.sounddoctor.data

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import org.json.*
import org.sounddoctor.domain.*
import java.io.File
import java.text.DateFormat
import java.util.*

fun advice(f: Finding) = when (f) {
    Finding.UNSUPPORTED -> "Descriptive measurements only. This category has no supported screening rules."
    Finding.MISSING -> "Save a healthy reference and four more independently verified healthy examples before interpreting changes."
    Finding.NORMAL -> "The sound is close to the reference. Continue scheduled checks. This does not prove safety."
    Finding.MINOR -> "Repeat from the same safe position at the same operating speed and load."
    else -> "Keep clear. If safe and authorized, follow normal shutdown procedures. Seek professional inspection."
}

fun Scan.reason() = distance?.let {
    "The distribution of sound energy shifted by ${String.format(Locale.US, "%.1f", it * 100)} points out of 100 across 48 frequency bands. " +
        when (finding) {
            Finding.REPEAT -> "Three successive large changes share this reference."
            Finding.MISSING -> if (examples < 4) "Only $examples of 4 additional healthy examples at scan time."
                else "The healthy examples vary too much. Check the operating conditions and start a fresh reference."
            else -> "Personal cutoffs at scan time were ${(minor!! * 100).format()} and ${(significant!! * 100).format()} points."
        }
} ?: "No baseline comparison was made."

fun Scan.report(machine: Machine): JSONObject = JSONObject()
    .put("machine", machine.name).put("category", machine.kind.label).put("manufacturer", machine.maker)
    .put("model", machine.model).put("recordedAtEpochMs", time).put("version", version)
    .put("status", finding.label).put("reference", reference ?: JSONObject.NULL)
    .put("healthyExamples", examples).put("minorCutoff", minor ?: JSONObject.NULL)
    .put("significantCutoff", significant ?: JSONObject.NULL).put("totalVariation", distance ?: JSONObject.NULL).put("features", metrics())
    .put("melDistribution", JSONArray(fingerprint)).put("explanation", reason()).put("next", advice(finding))

private fun pdf(file: File, machine: Machine, scan: Scan) {
    val doc = PdfDocument()
    try {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val canvas = page.canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var y = 48f
        fun line(text: String, size: Float = 12f, bold: Boolean = false, color: Int = 0xff19313a.toInt()) {
            paint.textSize = size
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.color = color
            var remaining = text
            while (remaining.isNotEmpty()) {
                var n = paint.breakText(remaining, true, 510f, null).coerceAtLeast(1)
                if (n < remaining.length) n = remaining.lastIndexOf(' ', n).takeIf { it > 0 } ?: n
                canvas.drawText(remaining.take(n), 42f, y, paint)
                remaining = remaining.drop(n).trimStart()
                y += size + 6
            }
        }
        line("SoundDoctor    /    Acoustic screening", 19f, true, 0xff007271.toInt())
        line(DateFormat.getDateTimeInstance().format(Date(scan.time)) + "    •    " + scan.version)
        y += 15
        line(machine.name.take(38), 18f, true)
        line(listOf(machine.kind.label, machine.maker.take(25), machine.model.take(25)).filter { it.isNotBlank() }.joinToString("   /   "))
        y += 12
        line(scan.finding.label, 16f, true)
        line(scan.reason())
        scan.reference?.let { line("Reference ID   $it", 10f) }
        y += 12
        val m = scan.metrics()
        line("Quality   ${m.getInt("Quality")}/100      RMS   ${m.getDouble("RMS dBFS").format()} dBFS      Entropy   ${m.getDouble("Entropy").format()}")
        line("Frequency peaks (Hz)    " + m.getJSONArray("peaks").numbers().joinToString("   ") { it.format() })
        line("Relative energy by mel band    /    0–8 kHz", 12f, true)
        val bands = scan.bands()
        val maximum = bands.max()
        paint.color = 0xff007271.toInt()
        bands.forEachIndexed { i, v ->
            val x = 42f + i * 10.5f
            canvas.drawRect(x, y + 95 - 95 * (v / maximum).toFloat(), x + 8, y + 96, paint)
        }
        y += 132
        line("Interpretation and next steps", 14f, true)
        line(advice(scan.finding))
        y += 10
        line("No physical cause established. Microphone placement, background noise, speed and load may all affect the result. The score measures change, not fault probability. Thresholds are provisional.")
        y += 20
        line("Engineering preview     /     This report cannot certify machine safety.", 11f, true)
        doc.finishPage(page)
        file.outputStream().use { doc.writeTo(it) }
    } finally { doc.close() }
}

private fun Double.format() = String.format(Locale.US, "%.2f", this)

fun export(context: Context, m: Machine, s: Scan, format: String, original: File, events: List<Event>): File {
    val folder = File(context.cacheDir, "exports").apply { mkdirs() }
    val file = File(folder, "SoundDoctor-${s.id}.$format")
    when (format) {
        "pdf" -> pdf(file, m, s)
        "json" -> file.writeText(s.report(m).toString(2))
        "csv" -> {
            val v = s.metrics()
            file.bufferedWriter().use { out ->
                out.appendLine("metric,value")
                v.keys().forEach { if (it != "peaks") out.appendLine("$it,${v.getDouble(it)}") }
                s.bands().forEachIndexed { i, value -> out.appendLine("mel_$i,$value") }
            }
        }
        "zip" -> java.util.zip.ZipOutputStream(file.outputStream()).use { out ->
            out.putNextEntry(java.util.zip.ZipEntry("recording." + original.extension))
            original.inputStream().use { it.copyTo(out) }
            out.closeEntry()
            val notes = JSONArray()
            events.filter { it.machine == m.id }.forEach {
                notes.put(JSONObject().put("date", it.time).put("type", it.type).put("detail", it.detail))
            }
            out.putNextEntry(java.util.zip.ZipEntry("metadata.json"))
            out.write(s.report(m).put("userSuppliedHistory", notes).toString(2).toByteArray())
            out.closeEntry()
        }
        else -> error("Unknown format")
    }
    return file
}

fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".exports", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = if (file.extension == "csv") "text/csv" else "application/" + file.extension
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share file"))
}
