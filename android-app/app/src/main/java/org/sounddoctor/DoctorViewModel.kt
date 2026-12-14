package org.sounddoctor

import android.app.NotificationManager
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*
import org.sounddoctor.audio.*
import org.sounddoctor.data.*
import org.sounddoctor.domain.*
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

enum class Page(val title: String) {
    HOME("SoundDoctor"), GARAGE("Garage"), NEW("New machine"), PROFILE("Machine passport"),
    SCAN("Scanner"), RESULTS("Analysis"), HISTORY("Scan history"), LAB("Acoustic lab"),
    COMPARE("Compare scans"), TIMELINE("Maintenance"), REPORT("Report preview"),
    SETTINGS("Settings"), PRIVACY("Privacy and data"), MODEL("Analysis method"), CONTRIBUTE("Contribute data")
}
val introduced = booleanPreferencesKey("introduced")
val reduceMotion = booleanPreferencesKey("reduceMotion")
val haptic = booleanPreferencesKey("haptic")

@HiltViewModel
class DoctorViewModel @Inject constructor(
    @ApplicationContext private val app: Context, private val store: Store, private val distance: Distance
) : ViewModel() {
    private fun <T> Flow<T>.watch(initial: T) = stateIn(viewModelScope, SharingStarted.Eagerly, initial)
    val machines = store.machines().watch(emptyList())
    val scans = store.scans().watch(emptyList())
    val events = store.events().watch(emptyList())
    val preferences = app.preferences.data.watch<Preferences?>(null)
    val page = MutableStateFlow(Page.HOME)
    val selected = MutableStateFlow("")
    val current = MutableStateFlow("")
    val message = MutableStateFlow("")
    val busy = MutableStateFlow("")
    val live = MutableStateFlow<Live?>(null)
    val playing = MutableStateFlow(false)
    private val stack = mutableListOf<Page>()
    private var capture: Job? = null
    private var player: MediaPlayer? = null
    private val folder get() = File(app.filesDir, "scans").apply { mkdirs() }
    fun file(name: String) = File(folder, name)
    fun setting(key: Preferences.Key<Boolean>, on: Boolean) {
        viewModelScope.launch { app.preferences.edit { it[key] = on } }
    }

    fun go(target: Page) {
        if (busy.value.isNotEmpty()) return
        stopPlayback()
        if (target in listOf(Page.HOME, Page.GARAGE, Page.HISTORY, Page.SETTINGS)) stack.clear()
        else if (target != page.value) stack.add(page.value)
        page.value = target
    }
    fun back() {
        if (busy.value.isNotEmpty()) { cancelRecording(); return }
        stopPlayback()
        page.value = stack.removeLastOrNull() ?: Page.HOME
    }
    fun choose(id: String, target: Page = Page.PROFILE) {
        selected.value = id
        go(target)
    }
    fun open(scan: Scan, target: Page = Page.RESULTS) {
        selected.value = scan.machine
        current.value = scan.id
        go(target)
    }

    private fun work(label: String, action: suspend () -> Unit): Job? {
        if (busy.value.isNotEmpty()) return null
        busy.value = label
        return viewModelScope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                message.value = when (e) {
                    is IllegalArgumentException, is IllegalStateException -> e.message?.take(160) ?: "Cannot process this file."
                    is SecurityException -> "Access denied. Grant permission or import another file."
                    else -> "Could not process the file. Check format and free space."
                }
            } finally { busy.value = ""; live.value = null }
        }
    }

    private suspend fun copy(uri: Uri, out: File, limit: Long) = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Choose a local document." }
        requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
            out.outputStream().use { dest ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (true) {
                    ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= limit) { "Selected file is too large." }
                    dest.write(buffer, 0, n)
                }
            }
        }
    }

    fun add(machine: Machine, photo: Uri?) = work("Saving machine") {
        val target = file(machine.id + ".photo")
        try {
            if (photo != null) {
                copy(photo, target, 8000000)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(target.path, bounds)
                require(bounds.outWidth in 1..12000 && bounds.outHeight in 1..12000) { "Invalid photo." }
            }
            store.save(machine.copy(photo = if (photo == null) null else target.name))
        } catch (e: Exception) { target.delete(); throw e }
        selected.value = machine.id
        page.value = Page.PROFILE
    }

    fun scan(machine: Machine, seconds: Int, uri: Uri? = null) {
        if (busy.value.isNotEmpty()) return
        stopPlayback()
        capture = work(if (uri == null) "Recording" else "Decoding audio") {
            val id = UUID.randomUUID().toString()
            val audio = file(id + if (uri == null) ".wav" else ".original")
            val lab = file("$id.json")
            var saved = false
            try {
                val samples = if (uri == null) withContext(Dispatchers.IO) {
                    record(audio, seconds) { live.value = it }
                } else {
                    copy(uri, audio, 30000000)
                    withContext(Dispatchers.IO) { decode(audio) }
                }
                busy.value = "Analyzing frequencies"
                val m = withContext(Dispatchers.Default) { Acoustics.analyze(samples, machine.kind) }
                val history = store.history(machine.id)
                val ref = history.find { it.id == machine.baseline }
                val score = withContext(Dispatchers.IO) {
                    m.saveLab(lab)
                    ref?.let { distance.between(m.bands, it.bands()) }
                }
                val prior = history.filter { it.reference == ref?.id }.mapNotNull { it.distance }.reversed()
                val examples = history.filter { it.reference == ref?.id && it.healthy }.mapNotNull { it.distance }
                val limits = limits(examples)
                val result = finding(machine.kind, score, limits, prior)
                val scan = Scan(id, machine.id, System.currentTimeMillis(), audio.name, m.json().toString(),
                    JSONArray(m.bands).toString(), ref?.id, score, result, examples = examples.size,
                    minor = limits?.minor, significant = limits?.significant)
                store.save(scan)
                saved = true
                current.value = id
                page.value = Page.RESULTS
                if (result == Finding.REPEAT || (limits != null && score != null && shifted(prior + score)))
                    alert(app, machine.id, "Persistent acoustic change. Review recent scans.")
            } finally {
                if (!saved) { audio.delete(); lab.delete() }
            }
        }
    }

    fun cancelRecording() {
        if (busy.value == "Recording") capture?.cancel()
    }
    fun stopPlayback() {
        player?.release()
        player = null
        playing.value = false
    }
    fun play(scan: Scan) {
        if (playing.value) return stopPlayback()
        runCatching {
            val p = MediaPlayer()
            player = p
            p.setDataSource(file(scan.audio).path)
            p.setOnPreparedListener { it.start() }
            p.setOnCompletionListener { stopPlayback() }
            p.setOnErrorListener { _, _, _ -> stopPlayback(); message.value = "Playback failed."; true }
            playing.value = true
            p.prepareAsync()
        }.onFailure { stopPlayback(); message.value = "Playback failed." }
    }
    override fun onCleared() { stopPlayback() }

    fun baseline(machine: Machine, scan: Scan) = work("Saving reference") {
        require(scan.machine == machine.id && machine.kind != Kind.OTHER)
        store.save(machine.copy(baseline = scan.id))
        message.value = "Healthy reference saved for future scans."
    }
    fun markHealthy(scan: Scan) = work("Updating healthy examples") {
        val machine = store.machine(scan.machine)
        require(machine?.baseline == scan.reference && scan.distance != null)
        if (!scan.healthy) {
            val previous = store.history(scan.machine).filter { it.id == scan.reference || (it.healthy && it.reference == scan.reference) }
            require(previous.none { it.fingerprint == scan.fingerprint }) { "Duplicate sound. Use a new, independent recording." }
        }
        store.mark(scan.id, !scan.healthy)
        message.value = "Healthy examples updated for future scans."
    }
    fun note(machine: Machine, type: String, text: String) = work("Saving event") {
        store.save(Event(machine = machine.id, time = System.currentTimeMillis(), type = type, detail = text))
    }
    fun remind(machine: Machine, days: Int) = work("Updating reminder") {
        val wm = WorkManager.getInstance(app)
        if (days == 0) wm.cancelUniqueWork(machine.id) else {
            val request = OneTimeWorkRequestBuilder<Reminder>().setInitialDelay(days.toLong(), TimeUnit.DAYS)
                .setInputData(workDataOf("id" to machine.id)).addTag("maintenance").build()
            wm.enqueueUniqueWork(machine.id, ExistingWorkPolicy.REPLACE, request)
        }
        store.save(machine.copy(reminder = if (days == 0) null else System.currentTimeMillis() + days * 86400000L))
    }
    fun delete(scan: Scan?) = work("Deleting data") {
        stopPlayback()
        if (scan == null) {
            WorkManager.getInstance(app).cancelAllWorkByTag("maintenance")
            app.getSystemService(NotificationManager::class.java).cancelAll()
            store.clear()
            app.preferences.edit { it.clear() }
        } else store.remove(scan.id)
        withContext(Dispatchers.IO) {
            File(app.cacheDir, "exports").deleteRecursively()
            if (scan == null) folder.deleteRecursively() else {
                file(scan.audio).delete()
                file(scan.id + ".json").delete()
            }
        }
        stack.clear()
        page.value = Page.HOME
    }
}
