package org.sounddoctor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.*
import org.junit.Assert.*
import org.sounddoctor.audio.*
import org.sounddoctor.data.*
import org.sounddoctor.domain.*
import java.io.File
import kotlin.math.*

class OfflineTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun databaseAndRemoval() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, DatabaseFile::class.java).build()
        try {
            val dao = db.store()
            val m = Machine("fan", "Office fan", Kind.FAN, baseline = "a")
            dao.save(m)
            dao.save(Scan("a", m.id, 42L, "local.wav", "{}", "[]", null, null, Finding.MISSING))
            assertEquals(1, dao.history(m.id).size)
            dao.remove("a")
            assertNull(dao.machine(m.id)?.baseline)
            assertTrue(dao.history(m.id).isEmpty())
        } finally { db.close() }
    }

    @Test fun noNetworkOrMicrophoneOnInstall() {
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
    }

    @Test fun deniedRecordingLeavesNoAudio() = runBlocking {
        val output = File(context.cacheDir, "denied.wav")
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        assertTrue(runCatching { record(output, 10) {} }.isFailure)
        assertFalse(output.exists())
    }

    @Test fun stereoMp3Resampling() = runBlocking {
        val file = File(context.cacheDir, "stereo.mp3")
        val test = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context
        test.assets.open("tone.mp3").use { src -> file.outputStream().use { src.copyTo(it) } }
        val m = Acoustics.analyze(decode(file), Kind.PUMP)
        assertEquals(625.0, m.peaks.first(), 1.0)
        file.delete()
        Unit
    }

    @Test fun offlineDecodeCompareAndReport() = runBlocking {
        val file = File(context.cacheDir, "control.wav")
        wav(file, ShortArray(RATE * 10) { (10000 * sin(2 * PI * 500 * it / RATE)).toInt().toShort() })
        val samples = decode(file)
        val start = System.nanoTime()
        val a = Acoustics.analyze(samples, Kind.MOTOR)
        val end = System.nanoTime()
        assertEquals(500.0, a.peaks.first(), .01)
        val b = a.bands.reversedArray()
        val engine = Distance(context)
        val result = engine.between(a.bands, b)
        val warm = System.nanoTime()
        repeat(30) { engine.between(a.bands, b) }
        android.util.Log.i("SoundDoctorBench", "DSP ms=${(end-start)/1e6} warm comparison mean ms=${(System.nanoTime()-warm)/30e6}")
        assertEquals(compare(a.bands, b).distance, result, .00001)
        val m = Machine("m", "Lab motor", Kind.MOTOR)
        val scan = Scan("s", m.id, 1L, file.name, a.json().toString(), JSONArray(a.bands).toString(),
            null, null, Finding.MISSING)
        for (ext in listOf("csv", "json", "pdf", "zip")) {
            val exported = export(context, m, scan, ext, file, emptyList())
            assertTrue(exported.length() > 100)
            exported.delete()
        }
        file.writeText("Invalid")
        assertTrue(runCatching { decode(file) }.isFailure)
        file.delete()
        Unit
    }
}

class JourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun firstMachineWithoutMicrophone() {
        compose.waitUntil(10000) { compose.onAllNodesWithText("Get started").fetchSemanticsNodes().isNotEmpty() ||
            compose.onAllNodesWithText("Garage").fetchSemanticsNodes().isNotEmpty() }
        if (compose.onAllNodesWithText("Get started").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText("Get started").performScrollTo().performClick()
        compose.onNodeWithText("Garage").performClick()
        compose.onNodeWithText("Add machine").performClick()
        compose.onAllNodes(hasSetTextAction())[0].performScrollTo().performTextInput("Test pump")
        compose.onNodeWithText("Water pump").performClick()
        compose.onNodeWithText("Save machine").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Machine passport").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Scan machine").performScrollTo().performClick()
        compose.onNodeWithText("Import audio").performScrollTo().assertIsDisplayed()
        assertEquals(PackageManager.PERMISSION_DENIED, compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))

        // Use the same content URI path as the document picker, with a controlled local WAV.
        val activity = compose.activity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[DoctorViewModel::class.java]
        val folder = File(activity.cacheDir, "exports").apply { mkdirs() }
        val source = File(folder, "control.wav")
        val uri = androidx.core.content.FileProvider.getUriForFile(activity, "org.sounddoctor.exports", source)
        fun importTone(hz: Int) {
            wav(source, ShortArray(RATE * 10) { (10000 * sin(2 * PI * hz * it / RATE)).toInt().toShort() })
            compose.runOnIdle { vm.scan(vm.machines.value.first { it.id == vm.selected.value }, 10, uri) }
            compose.waitUntil(15000) { vm.page.value == Page.RESULTS && vm.scans.value.any { it.id == vm.current.value } }
        }
        importTone(500)
        compose.onNodeWithText("Insufficient data").assertExists()
        compose.onNodeWithText("Set as healthy reference").performScrollTo().performClick()
        compose.onNodeWithText("Use reference").performClick()
        compose.waitUntil(5000) { vm.machines.value.any { it.baseline == vm.current.value } }
        compose.runOnIdle { vm.back() }
        importTone(625)
        compose.waitForIdle()
        val second = vm.scans.value.first { it.id == vm.current.value }
        assertTrue(second.distance!! > .5)
        assertEquals(Finding.MISSING, second.finding)
        compose.onNodeWithText("Acoustic lab").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Page.LAB, vm.page.value)
        assertTrue(vm.file(second.id + ".json").length() > 1000)
        compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Mel spectrogram").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { vm.back() }
        compose.onNodeWithText("Preview PDF report").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("PDF report for Test pump").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { vm.delete(null) }
        compose.waitUntil(5000) { vm.machines.value.isEmpty() && vm.scans.value.isEmpty() && vm.busy.value.isEmpty() }
        assertFalse(vm.file(second.audio).exists())
    }
}
