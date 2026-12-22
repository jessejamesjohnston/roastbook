package dev.roastbook.app.data.prefs

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A setting saved while a screen that shows it is opening reaches that screen. */
class PreferencesStoreTest {
    @get:Rule val folder = TemporaryFolder()

    /** A value on disk whose write takes a moment, as one does while the phone's storage is busy. */
    private class SlowValue : Serializer<String> {
        val writing = CountDownLatch(1)
        override val defaultValue = "old"
        override suspend fun readFrom(input: InputStream) = input.readBytes().decodeToString()
        override suspend fun writeTo(t: String, output: OutputStream) {
            writing.countDown()
            Thread.sleep(300)
            output.write(t.encodeToByteArray())
        }
    }

    @Test fun aReaderThatArrivesDuringAWriteStillSeesWhatWasWritten() = runBlocking {
        val slow = SlowValue()
        val store = DataStoreFactory.create(slow, scope = oneAtATime()) { File(folder.root, "value") }
        store.data.first()
        val saving = launch(Dispatchers.Default) { store.updateData { "new" } }
        assertTrue(slow.writing.await(5, TimeUnit.SECONDS))
        withTimeout(5_000) { store.data.first { it == "new" } }
        saving.join()
    }

    /** The same through the app's own store, with a value long enough that its write can be met halfway. */
    @Test fun theAppsStoreKeepsAWriteAReaderArrivesDuring() = runBlocking {
        val file = File(folder.root, "settings.preferences_pb")
        val key = stringPreferencesKey("note")
        val long = "x".repeat(24_000_000)
        val store = preferencesStore { file }
        store.edit { it[key] = "old" }
        val saving = launch(Dispatchers.Default) { store.edit { it[key] = long } }
        val writing = File(file.path + ".tmp")
        val deadline = System.currentTimeMillis() + 10_000
        while (!writing.exists() && System.currentTimeMillis() < deadline) Thread.onSpinWait()
        withTimeout(10_000) { store.data.first { it[key]?.length == long.length } }
        saving.join()
    }

    /** Every settings file is made by [preferencesStore]; the library's own factories would bring the lost write back. */
    @Test fun noOtherCodeMakesAStore() {
        val main = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val factory = Regex("""\b(\w*DataStoreFactory\s*\.|preferencesDataStore\s*\(|dataStore\s*\()""")
        val makers = main.walkTopDown().filter { it.extension == "kt" && factory.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(listOf("PreferencesStore.kt"), makers)
    }
}
