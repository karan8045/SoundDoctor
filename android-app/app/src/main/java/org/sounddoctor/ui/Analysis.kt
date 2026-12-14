package org.sounddoctor.ui

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import org.json.JSONObject
import org.sounddoctor.*
import org.sounddoctor.data.*
import org.sounddoctor.domain.*
import kotlin.math.*

private val guide = mapOf(
    "Quality" to "A recording suitability score based on level, clipping and frequency spread. Higher is better.",
    "Seconds" to "Duration of the recording.",
    "RMS dBFS" to "Average signal level relative to the phone’s digital limit. This is not sound pressure.",
    "Low level dBFS" to "The quietest tenth of short sound levels estimates a floor that still includes machine noise.",
    "Clipped fraction" to "Share of samples near the recording limit.",
    "Peak Hz" to "The strongest frequency. It may differ from rotation speed.",
    "Centroid Hz" to "Center of the sound’s frequency energy.",
    "Bandwidth Hz" to "Spread of energy around that center.",
    "Roll-off Hz" to "Frequency below which 85% of the energy falls.",
    "Entropy" to "Higher values mean energy spreads across more frequencies.",
    "Flux" to "How quickly the frequency pattern changes between frames.",
    "Zero crossings" to "Fraction of samples where the signal changes sign.",
    "Crest factor" to "Peak amplitude divided by the average effective level.",
    "Kurtosis" to "How strongly rare large samples influence the signal.",
    "Period correlation" to "Similarity after a delay of one dominant cycle.",
    "Harmonic share" to "Energy close to multiples of the strongest frequency.",
    "Envelope range dB" to "Difference between the strongest and low-level 50 ms intervals."
)

@Composable fun ExportButton(vm: DoctorViewModel, m: Machine, scan: Scan, format: String, title: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    Action(if (preparing) "Preparing…" else title, enabled = !preparing) {
        preparing = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { export(context, m, scan, format, vm.file(scan.audio), vm.events.value) }
                share(context, result)
            } catch (e: Exception) { vm.message.value = "Export failed. Check available storage." }
            finally { preparing = false }
        }
    }
}

@Composable fun Analysis(vm: DoctorViewModel, page: Page, machine: Machine, scan: Scan, history: List<Scan>) {
    val v = remember(scan) { scan.metrics() }
    val playing by vm.playing.collectAsStateWithLifecycle()
    val ref = history.find { it.id == scan.reference }
    var confirm by remember { mutableStateOf("") }
    Label(machine.kind.label + "   /   " + machine.name, Cyan)
    Hint(date(scan.time))
    when (page) {
        Page.RESULTS -> {
            Block {
                Title(scan.finding.label, color(scan.finding))
                Label("Recording quality   ${v.getInt("Quality")} / 100")
                scan.distance?.let {
                    Text("${fmt(it * 100)} / 100", style = MaterialTheme.typography.headlineLarge)
                    Hint("Acoustic deviation   •   Provisional thresholds")
                }
                Hint(scan.reason())
                if (ref != null) Hint("Compared with ${date(ref.time)}")
                else if (scan.reference != null) Hint("The original reference was deleted.")
                if (machine.baseline == scan.id) Hint("Current healthy reference", Mint)
                Plot("Mel energy • 0–8 kHz", scan.bands(), other = ref?.bands())
                if (ref != null) Hint("Cyan shows this scan. Amber shows the reference.")
                Hint("Peaks    " + v.getJSONArray("peaks").numbers().joinToString("  ·  ") { fmt(it) } + " Hz")
                Hint("RMS   ${fmt(v.getDouble("RMS dBFS"))} dBFS     •     Entropy   ${fmt(v.getDouble("Entropy"), 3)}")
            }
            Block {
                Label("Next steps", Cyan)
                Text(advice(scan.finding))
                Hint("No physical cause established. Noise, location and operating speed can change the score. This is not a calibrated probability.")
                if (machine.kind == Kind.PUMP) Hint("Use for tracking only. In a small pump trial, 15 of 16 anomalous clips fell within the normal range.", Amber)
                if (machine.kind == Kind.MOTOR) Hint("No labeled electric motor field study has been run.", Amber)
                Hint(scan.version)
            }
            Action(if (playing) "Stop playback" else "Play original recording") { vm.play(scan) }
            if (machine.kind != Kind.OTHER && machine.baseline != scan.id) Action(if (machine.baseline == null) "Set as healthy reference" else "Replace reference", machine.baseline == null) { confirm = "reference" }
            if (scan.reference != null && scan.reference == machine.baseline) {
                Action(if (scan.healthy) "Remove healthy example" else "Confirm healthy example", true) { confirm = "example" }
                Hint("Use separate recordings made during known healthy operation. Confirmation affects future scans only.")
            }
            Action("Acoustic lab") { vm.go(Page.LAB) }
            Action("Compare recordings", enabled = history.size > 1) { vm.go(Page.COMPARE) }
            Action("Preview PDF report") { vm.go(Page.REPORT) }
            Action("Export for research") { vm.go(Page.CONTRIBUTE) }
            TextButton(onClick = { confirm = "delete" }) { Text("Delete recording", color = Red) }
            when (confirm) {
                "example" -> Confirm(if (scan.healthy) "Remove this example?" else "Confirm healthy operation?",
                    "Only use independent recordings of a known healthy machine under matching conditions. An incorrect label can hide a change.",
                    "Confirm", { confirm = "" }) { vm.markHealthy(scan) }
                "reference" -> Confirm("Known healthy operation?", "Use this scan only if normal operation is independently known. It replaces the current reference for future comparisons.", "Use reference", { confirm = "" }) { vm.baseline(machine, scan) }
                "delete" -> Confirm("Delete recording?", "Removes this audio and its analysis. Past comparisons retain their recorded scores.", "Delete", { confirm = "" }) { vm.delete(scan) }
            }
        }
        Page.COMPARE -> {
            var selected by remember { mutableStateOf(ref?.id ?: history.firstOrNull { it != scan }?.id) }
            val other = history.find { it.id == selected }
            if (other != null) {
                val delta = compare(scan.bands(), other.bands())
                Block {
                    Plot("Frequency bands • 0–8 kHz", scan.bands(), other = other.bands())
                    Hint("Amber   •   ${date(other.time)}")
                    Title("${fmt(delta.distance * 100)} points of change")
                    Hint("Cosine similarity   ${fmt(delta.cosine, 3)}   •   1 means the same direction.")
                    Hint("Euclidean distance   ${fmt(delta.euclidean, 3)}   •   0 means the same band energies.")
                    for (key in listOf("Peak Hz", "RMS dBFS", "Entropy", "Flux")) {
                        Hint("$key    ${fmt(other.metrics().getDouble(key), 3)}  →  ${fmt(v.getDouble(key), 3)}")
                    }
                }
            }
            Label("Compare with")
            history.filter { it != scan }.forEach { s ->
                FilterChip(s.id == selected, { selected = s.id }, { Text(date(s.time)) })
            }
        }
        Page.LAB -> {
            val lab by produceState<JSONObject?>(null, scan.id) {
                value = withContext(Dispatchers.IO) { runCatching { JSONObject(vm.file(scan.id + ".json").readText()) }
                    .onFailure { vm.message.value = "Unable to load stored plots." }.getOrNull() }
            }
            lab?.let { obj ->
                Block {
                    Plot("Raw waveform • middle 30 ms", obj.getJSONArray("wave").numbers(), signed = true)
                    Plot("FFT • 0–8 kHz", obj.getJSONArray("spectrum").numbers().map { sqrt(it) }.toDoubleArray())
                    val peaks = v.getJSONArray("peaks").numbers()
                    Hint("Dominant frequencies   •   " + peaks.joinToString(" / ") { fmt(it) } + " Hz")
                    val p = obj.getJSONArray("spectrum").numbers()
                    val base = (peaks.first() * SIZE / RATE).roundToInt()
                    Plot("Harmonics • multiples of peak", (base..p.lastIndex step base).map { p[it] }.toDoubleArray())
                    fun rows(key: String) = obj.getJSONArray(key).let { a -> List(a.length()) { a.getJSONArray(it).numbers() } }
                    Heat("Mel spectrogram", rows("mel"))
                    Hint("Time runs left to right. Higher bands are at the top. Brighter areas carry more energy.")
                    Heat("MFCC • sound texture", rows("cepstra"))
                    Hint("Each column summarizes the shape of the spectrum in 13 coefficients.")
                }
            }
            if (ref != null) {
                val delta = scan.bands().zip(ref.bands()) { a, b -> abs(a - b) / 2 }
                val indices = delta.indices.sortedByDescending { delta[it] }.take(3)
                Block {
                    Label("Largest contributions")
                    for (i in indices) Hint("Mel band ${i + 1}   •   ${fmt(delta[i] * 100, 2)} points")
                    Hint("Each contribution is half the absolute difference in that band’s share of total energy.")
                }
            }
            ExportButton(vm, machine, scan, "csv", "Share numerical CSV")
            ExportButton(vm, machine, scan, "json", "Share analysis JSON")
            Block {
                for ((key, explanation) in guide) {
                    Text("$key    ${fmt(v.getDouble(key), 4)}", color = Cyan)
                    Hint(explanation)
                }
            }
        }
        Page.REPORT -> {
            val context = LocalContext.current
            val image by produceState<Bitmap?>(null, scan.id) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = export(context, machine, scan, "pdf", vm.file(scan.audio), emptyList())
                        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                            renderer.openPage(0).use { pdf ->
                                createBitmap(pdf.width * 2, pdf.height * 2, Bitmap.Config.ARGB_8888).also {
                                    it.eraseColor(android.graphics.Color.WHITE)
                                    pdf.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        }
                    }.getOrNull()
                }
            }
            image?.let { Image(it.asImageBitmap(), "PDF report for ${machine.name}", Modifier.fillMaxWidth().aspectRatio(595f / 842)) }
            ExportButton(vm, machine, scan, "pdf", "Share PDF report")
        }
        else -> Unit
    }
}

@Composable fun Settings(vm: DoctorViewModel, page: Page) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) {
        vm.message.value = if (it) "Notifications allowed." else "Notifications disabled."
    }
    when (page) {
        Page.SETTINGS -> {
            Block {
                for ((label, key) in listOf("Reduce motion" to reduceMotion, "Haptic feedback" to haptic)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        Switch(prefs?.get(key) ?: (key == haptic), { vm.setting(key, it) })
                    }
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= 33) Action("Allow trend notifications") { permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
            Action("Privacy and data") { vm.go(Page.PRIVACY) }
            Action("Analysis method") { vm.go(Page.MODEL) }
            Hint("SoundDoctor   •   0.1.0   •   Offline engineering preview")
        }
        Page.PRIVACY -> {
            Block {
                Title("Stored on this device")
                Hint("Recordings, photos, notes and acoustic features are kept in app-private storage. No account, internet permission or analytics. Microphone capture ends when you leave the app.")
                Hint("Only share recordings with consent from anyone audible. Other apps may retain exported copies. Delete individual scans from their results.")
            }
            Action("Erase all local data") { confirm = true }
            if (confirm) Confirm("Erase all local data?", "This deletes profiles, recordings, notes, analysis, reminders and preferences. External copies remain.", "Erase", { confirm = false }) { vm.delete(null) }
        }
        Page.MODEL -> Block {
            Title(VERSION)
            Hint("The on-device ONNX graph computes a mathematical distance. No trained fault classifier is active.")
            Hint("A scan’s fingerprint is its relative energy in 48 mel bands. Half the sum of absolute differences gives a 0–100 score after scaling.")
            Hint("After a reference and four confirmed healthy examples, the minor cutoff is two points above the largest healthy distance, with a minimum of 15. The significant cutoff is ten points higher, with a minimum of 35. Healthy variation over 60 disables screening. Three large changes trigger an inspection recommendation.")
            Hint("These are experimental thresholds. No probabilities or component diagnoses. Speech, background noise, load and phone placement may dominate the result.")
            Hint("Keep clear of electrical hazards, moving parts, hot surfaces and pressure lines. Never run a fuel engine indoors for a scan. Do not open equipment or bypass guards.")
        }
        Page.CONTRIBUTE -> {
            val scans by vm.scans.collectAsStateWithLifecycle()
            val machines by vm.machines.collectAsStateWithLifecycle()
            val scan = scans.find { it.id == vm.current.value }
            val m = machines.find { it.id == scan?.machine }
            Block {
                Title("Voluntary research export")
                Hint("The ZIP contains the original audio, machine details, analysis and all user-entered maintenance notes for this machine. Review for voices, identifiers and private information first.")
                Hint("Choose a trusted recipient yourself. SoundDoctor has no upload endpoint.")
                if (scan != null && m != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(confirm, { confirm = it })
                        Text("I have permission to share these files.")
                    }
                    if (confirm) ExportButton(vm, m, scan, "zip", "Choose where to share")
                }
            }
        }
        else -> Unit
    }
}
