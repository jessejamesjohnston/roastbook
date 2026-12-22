package dev.roastbook.app.data.prefs

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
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
}
