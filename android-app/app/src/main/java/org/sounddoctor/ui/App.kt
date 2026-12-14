package org.sounddoctor.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.sounddoctor.*
import org.sounddoctor.R
import org.sounddoctor.data.*
import org.sounddoctor.domain.*
import java.util.UUID
import kotlin.math.*

val tabs = listOf(Page.HOME to Icons.Default.Home, Page.GARAGE to Icons.Default.Build,
    Page.HISTORY to Icons.AutoMirrored.Filled.List, Page.SETTINGS to Icons.Default.Settings)

@Composable fun SoundDoctor(vm: DoctorViewModel) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val machines by vm.machines.collectAsStateWithLifecycle()
    val scans by vm.scans.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val machineId by vm.selected.collectAsStateWithLifecycle()
    val scanId by vm.current.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val machine = machines.find { it.id == machineId }
    val scan = scans.find { it.id == scanId }
    val history = scans.filter { it.machine == machineId }
    val started = prefs?.get(introduced) == true
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(page) { snack.currentSnackbarData?.dismiss() }
    LaunchedEffect(message) {
        if (message.isNotBlank()) { snack.showSnackbar(message); vm.message.value = "" }
    }
    BackHandler(enabled = page != Page.HOME || busy.isNotEmpty()) { vm.back() }
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, onPrimary = Ink, background = Ink,
        surface = Panel, onSurface = White, onBackground = White, outline = Muted, error = Red)) {
        CompositionLocalProvider(LocalMotion provides (prefs?.get(reduceMotion) != true),
            LocalTouch provides (prefs?.get(haptic) != false)) {
            Scaffold(snackbarHost = { SnackbarHost(snack) }, bottomBar = {
                if (started && tabs.any { it.first == page }) NavigationBar(containerColor = Panel) {
                    tabs.forEach { (target, icon) ->
                        NavigationBarItem(page == target, { vm.go(target) },
                            icon = { Icon(icon, contentDescription = null) },
                            label = { Text(if (target == Page.HOME) "Home" else target.title.substringAfterLast(" ").replaceFirstChar { it.uppercase() }) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Cyan, indicatorColor = Line,
                                selectedTextColor = Cyan, unselectedIconColor = Muted, unselectedTextColor = Muted))
                    }
                }
            }) { padding ->
                key(page, started) {
                    Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (page != Page.HOME && started) IconButton(onClick = vm::back) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            } else {
                                Image(painterResource(R.drawable.ic_sound), null, Modifier.size(36.dp))
                                Spacer(Modifier.width(10.dp))
                            }
                            Box(Modifier.weight(1f)) { Title(if (!started) "SoundDoctor" else page.title) }
                            if (page == Page.HOME) Label("● Offline", Mint)
                        }
                        if (prefs == null) return@Column
                        if (!started) {
                            Spacer(Modifier.height(28.dp))
                            Text("Every machine has a voice.", style = MaterialTheme.typography.displaySmall)
                            Title("Listen before it breaks.", Cyan)
                            Block {
                                Label("01   •   Listen")
                                Hint("Record a fan, water pump or electric motor. Keep a safe distance from moving, hot, pressurized or energized parts. Never remove guards.")
                                Label("02   •   Set a reference")
                                Hint("Save a recording made during known healthy operation. Use the same phone, position, load and speed next time.")
                                Label("03   •   Compare")
                                Hint("Changes in sound have many causes. SoundDoctor cannot certify safety or diagnose a fault. Consult a qualified technician.")
                            }
                            Hint("Audio stays on this device unless you share it. Microphone access is requested only when you choose to record.")
                            Action("Get started", true) { vm.setting(introduced, true) }
                        } else if (busy.isNotEmpty() && busy != "Recording") {
                            Block { Title(busy); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        } else when (page) {
                            Page.HOME -> Home(vm, machines, scans)
                            Page.GARAGE -> {
                                Action("Add machine", true) { vm.go(Page.NEW) }
                                if (machines.isEmpty()) Hint("Create a machine passport to start your first scan.")
                                for (m in machines) Block(Modifier.clickable { vm.choose(m.id) }) {
                                    Label(m.kind.label, Cyan)
                                    Title(m.name)
                                    Hint("${scans.count { it.machine == m.id }} scans   •   " +
                                        if (m.baseline == null) "No reference yet" else "Reference saved")
                                }
                            }
                            Page.NEW -> NewMachine(vm)
                            Page.HISTORY -> History(vm, scans, machines)
                            Page.SETTINGS, Page.PRIVACY, Page.MODEL, Page.CONTRIBUTE -> Settings(vm, page)
                            else -> if (machine != null) when (page) {
                                Page.PROFILE -> Profile(vm, machine, history)
                                Page.TIMELINE -> Timeline(vm, machine, events.filter { it.machine == machine.id }, history)
                                Page.SCAN -> Scanner(vm, machine)
                                else -> if (scan != null) Analysis(vm, page, machine, scan, history)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable private fun Home(vm: DoctorViewModel, machines: List<Machine>, scans: List<Scan>) {
    Hint("Every machine has a voice. Listen before it breaks.")
    Dial("Scan machine", if (machines.isEmpty()) "Set up a machine" else "Choose a machine") {
        when (machines.size) {
            0 -> vm.go(Page.NEW)
            1 -> vm.choose(machines.first().id, Page.SCAN)
            else -> vm.go(Page.GARAGE)
        }
    }
    val recent = scans.distinctBy { it.machine }
    if (recent.isEmpty()) {
        Block {
            Label("First scan", Cyan)
            Title("Build a healthy baseline")
            Hint("Start with a fan, pump or electric motor you know is running normally. Record at least 10 seconds in a quiet space.")
            Action(if (machines.isEmpty()) "Add machine" else "Open garage", true) {
                vm.go(if (machines.isEmpty()) Page.NEW else Page.GARAGE)
            }
        }
    } else {
        recent.filter { color(it.finding) == Red }.take(2).forEach { s ->
            Hint("${machines.find { it.id == s.machine }?.name}  •  ${s.finding.label}", Red)
        }
        Action("Open latest acoustic lab") { vm.open(scans.first(), Page.LAB) }
        Label("Recent machines")
        History(vm, recent.take(3), machines)
        machines.firstOrNull { it.id == scans.first().machine }?.let { m ->
            Trend(scans.filter { it.machine == m.id }, m)
        }
    }
    machines.filter { it.reminder != null }.forEach { Hint("${it.name}   •   Check due ${date(it.reminder!!)}", Amber) }
}

@Composable fun History(vm: DoctorViewModel, scans: List<Scan>, machines: List<Machine>) {
    if (scans.isEmpty()) Hint("Completed scans will appear here.")
    var shown by remember { mutableIntStateOf(12) }
    for (s in scans.take(shown)) {
        val m = machines.find { it.id == s.machine }
        Block(Modifier.clickable { vm.open(s) }) {
            Label(date(s.time))
            Title(m?.name.orEmpty())
            Hint(if (m?.baseline == s.id) "Healthy reference" else s.finding.label, if (m?.baseline == s.id) Cyan else color(s.finding))
            Hint("${fmt(s.metrics().getDouble("Peak Hz"))} Hz   •   Quality ${s.metrics().getInt("Quality")}/100")
        }
    }
    if (scans.size > shown) Action("Show more") { shown += 12 }
}

@Composable private fun NewMachine(vm: DoctorViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    var maker by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }
    var purchase by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(Kind.FAN) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    val select = rememberLauncherForActivityResult(GetContent()) { photo = it }
    Label("Machine category")
    for (k in Kind.entries) {
        Row(Modifier.fillMaxWidth().clickable { kind = k }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(kind == k, { kind = k })
            Text(k.label)
        }
    }
    if (kind == Kind.OTHER) Hint("Unsupported machine. Only descriptive measurements are available.", Amber)
    Field("Machine name", name) { name = it }
    Field("Manufacturer (optional)", maker) { maker = it }
    Field("Model number (optional)", model) { model = it }
    Field("Purchase date (optional)", purchase, 32) { purchase = it }
    Action(if (photo == null) "Add a photo" else "Change photo") { select.launch("image/*") }
    Action("Save machine", true, name.isNotBlank()) {
        vm.add(Machine(UUID.randomUUID().toString(), name.trim(), kind, maker, model, purchase), photo)
    }
}

@Composable private fun Profile(vm: DoctorViewModel, m: Machine, history: List<Scan>) {
    Block {
        m.photo?.let { path ->
            val image = remember(path) { BitmapFactory.decodeFile(vm.file(path).path,
                BitmapFactory.Options().apply { inSampleSize = 8 }) }
            image?.let { Image(it.asImageBitmap(), "Machine photo", Modifier.fillMaxWidth().height(135.dp)) }
        }
        Label(m.kind.label, Cyan)
        Title(m.name)
        listOf(m.maker, m.model, m.purchase).filter { it.isNotBlank() }.forEach { Hint(it) }
        val ref = history.find { it.id == m.baseline }
        if (ref == null) Hint("No healthy reference saved.") else {
            Hint("Reference from ${date(ref.time)}")
            val examples = history.filter { it.reference == ref.id && it.healthy }.mapNotNull { it.distance }
            val limits = limits(examples)
            Hint("Additional healthy examples    ${examples.size} / 4")
            Hint(if (limits != null) "Screening enabled for future scans."
                else if (examples.size < 4) "Confirm healthy examples in Analysis to enable alerts."
                else "High variation. Check recording conditions and reset the reference.", Cyan)
            Plot("Reference • 48 mel bands", ref.bands())
        }
    }
    Action("Scan machine", true) { vm.go(Page.SCAN) }
    Action("Maintenance timeline") { vm.go(Page.TIMELINE) }
    Trend(history, m)
    Label("Recording history")
    History(vm, history, listOf(m))
}

@Composable private fun Trend(history: List<Scan>, m: Machine) {
    val series = history.filter { it.reference == m.baseline }.mapNotNull { it.distance }.reversed()
    val ready = limits(history.filter { it.reference == m.baseline && it.healthy }.mapNotNull { it.distance }) != null
    if (series.size >= 2) Block {
        Plot("Deviation   •   ${m.name}", series.toDoubleArray(), other = movingMean(series).toDoubleArray())
        Hint("Cyan shows deviation from this baseline. Amber shows the three-scan mean. Oldest first.")
        if (ready && shifted(series)) Hint("The last three readings rose above the earlier range.", Amber)
        Plot("Peak frequency • Hz", history.reversed().map { it.metrics().getDouble("Peak Hz") }.toDoubleArray())
        Plot("RMS amplitude", history.reversed().map { 10.0.pow(it.metrics().getDouble("RMS dBFS") / 20) }.toDoubleArray())
    }
}

@Composable private fun Scanner(vm: DoctorViewModel, m: Machine) {
    var seconds by rememberSaveable { mutableIntStateOf(10) }
    val state by vm.live.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val active = busy == "Recording"
    val live = state
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(RequestPermission()) { ok ->
        if (ok) vm.scan(m, seconds) else vm.message.value = "Microphone permission denied. You can still import audio."
    }
    val pick = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { vm.scan(m, seconds, it) } }
    Label("${m.kind.label}    /    ${m.name}", Cyan)
    if (!active) {
        Hint("Stay at a safe distance. Do not touch the machine or approach moving parts. Match the baseline position and speed. Avoid speech and other machines.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (n in listOf(10, 15, 30)) FilterChip(seconds == n, { seconds = n }, { Text("$n sec") }, Modifier.weight(1f))
        }
    }
    Dial(if (active) "${fmt(live?.seconds ?: 0.0)} s" else "Record",
        if (active) "Tap to cancel" else "$seconds seconds", if (active) (live?.seconds ?: 0.0).toFloat() / seconds else 0f) {
        if (active) vm.cancelRecording()
        else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.scan(m, seconds)
        else request.launch(Manifest.permission.RECORD_AUDIO)
    }
    if (live != null) {
        val status = when { live.clipped -> "Clipping"; live.level < -55 -> "Low signal"; else -> "Receiving audio" }
        Hint("$status    •    ${fmt(live.level)} dBFS", if (live.clipped) Red else Cyan)
        LinearProgressIndicator(progress = { ((live.level + 60) / 60).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        Plot("Microphone • waveform", live.wave, signed = true)
        Plot("Spectrum • 0–8 kHz", live.spectrum.map { sqrt(it) }.toDoubleArray())
    } else if (!active) {
        Action("Import audio") { pick.launch(arrayOf("audio/*")) }
        Hint("Choose 10–30 seconds of WAV, MP3 or other supported audio, up to 30 MB. Recording stops if you leave the app.")
    }
}

@Composable private fun Timeline(vm: DoctorViewModel, m: Machine, events: List<Event>, history: List<Scan>) {
    var type by rememberSaveable { mutableStateOf("Maintenance") }
    var note by rememberSaveable { mutableStateOf("") }
    val permit = rememberLauncherForActivityResult(RequestPermission()) { if (!it) vm.message.value = "Notifications disabled. Reminders remain on the dashboard." }
    Title(m.name)
    listOf("Maintenance", "Symptom", "Technician-confirmed fault").forEach {
        FilterChip(type == it, { type = it }, { Text(it) })
    }
    Field("Details", note, 600) { note = it }
    Action("Save event", true, note.isNotBlank()) { vm.note(m, type, note); note = "" }
    Block {
        Label("Maintenance reminder")
        m.reminder?.let { Hint("Due ${date(it)}") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 30, 90).forEach { days -> TextButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33) permit.launch(Manifest.permission.POST_NOTIFICATIONS)
                vm.remind(m, days)
            }) { Text("$days days") } }
        }
        if (m.reminder != null) Action("Clear reminder") { vm.remind(m, 0) }
    }
    events.forEach { e ->
        Block {
            Label(e.type)
            Text(e.detail)
            Hint(date(e.time))
            val before = history.firstOrNull { it.time < e.time }
            val after = history.lastOrNull { it.time > e.time }
            if (before != null && after != null) {
                val change = compare(before.bands(), after.bands())
                Hint("Change across event   •   ${fmt(change.distance * 100)} / 100")
                Plot("Before (amber) and after (cyan)", after.bands(), other = before.bands())
            }
        }
    }
}
