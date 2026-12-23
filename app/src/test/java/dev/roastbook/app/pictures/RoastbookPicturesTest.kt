package dev.roastbook.app.pictures

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import com.merrimentlabs.pictures.Look
import com.merrimentlabs.pictures.PictureKit
import com.merrimentlabs.pictures.PictureStage
import com.merrimentlabs.pictures.PictureWindow
import com.merrimentlabs.pictures.Shot
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dev.roastbook.app.MainActivity
import dev.roastbook.app.data.backup.BackupOff
import dev.roastbook.app.data.backup.BackupPrefs
import dev.roastbook.app.data.db.CoffeeDao
import dev.roastbook.app.data.prefs.UserPrefs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject

/** Roastbook's screens as reference pictures (see PictureKit), over an invented journal. */
@HiltAndroidTest
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], application = HiltTestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoastbookPicturesTest(@Suppress("unused") private val file: String, private val shot: Shot, private val look: Look) {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)

    @OptIn(ExperimentalCoroutinesApi::class)
    @get:Rule(order = 1) val compose = createEmptyComposeRule(UnconfinedTestDispatcher())

    @Inject lateinit var dao: CoffeeDao
    @Inject lateinit var prefs: UserPrefs
    @Inject lateinit var backup: BackupPrefs

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Reads the sample bags' files at once, so no picture is taken while one is still loading. */
    private object BagPhotos : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
            val bitmap = BitmapFactory.decodeFile((chain.request.data as File).path)
            return SuccessResult(bitmap.asImage(), chain.request, DataSource.MEMORY_CACHE)
        }
    }

    @OptIn(DelicateCoilApi::class) // Made for tests: swaps the app's image loader, and puts it back.
    @After fun tearDown() = SingletonImageLoader.reset()

    @OptIn(DelicateCoilApi::class)
    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(BagPhotos) }.build())
        hilt.inject()
        runBlocking {
            prefs.setOnboardingDone(shot.screen != "intro")
            if (shot.state != "empty" && shot.screen != "intro") {
                SampleJournal.fill(context, dao, NOW, if (shot.state == "few") 3 else Int.MAX_VALUE)
            }
            // A backup today, so the journal shows no reminder about one.
            val folder = "content://com.example.files/tree/coffee"
            context.contentResolver.takePersistableUriPermission(folder.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            backup.setFolder(folder)
            backup.recordSuccess(System.currentTimeMillis(), "roastbook.zip", 184_000, 12)
            if (shot.state == "backups-off") backup.folderUnusable(folder, BackupOff.FOLDER_GONE)
        }
    }

    @Test fun picture() = PictureKit.check(compose, shot, look)

    companion object {
        private val NOW = LocalDate.of(2026, 11, 24).atTime(17, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        private val FOLD = Look(PictureWindow.FOLD)
        private val README = listOf(Look(PictureWindow.README_PHONE))

        private fun PictureStage.journal() {
            launch<MainActivity>()
            waitForText("Morning Fog Blend")
            loadsImages = true
        }

        private val SHOTS = listOf(
            Shot("journal", "full", Look.EVERY + FOLD) { journal() },
            Shot("journal", "empty", Look.BRIEF + Look.LARGE_TEXT) {
                launch<MainActivity>()
                waitForText("Nothing in the book yet")
            },
            Shot("journal", "backups-off", Look.BRIEF + Look.LARGE_TEXT) { journal() },
            Shot("coffee", "open", Look.EVERY + FOLD) {
                journal()
                tap("Hills of Lumen")
                waitForText("Your rating")
            },
            Shot("journal", "filters", Look.BRIEF) {
                journal()
                tapLabel("Filters")
                waitForText("Show only")
            },
            Shot("journal", "rating", Look.BRIEF) {
                journal()
                tap("Tried it yet?")
                waitForText("How was it?")
            },
            Shot("insights", "full", Look.EVERY + FOLD) {
                journal()
                tapLabel("Insights")
                waitForText("best")
            },
            Shot("insights", "few", Look.BRIEF) {
                launch<MainActivity>()
                waitForText("Blue Door Natural")
                tapLabel("Insights")
                waitForText("No clear favorite yet")
            },
            Shot("insights", "to-journal", Look.BRIEF) {
                journal()
                tapLabel("Insights")
                tapLabel("Ethiopia")
                waitForText("Showing: Ethiopia")
                loadsImages = true
            },
            Shot("settings", "top", Look.EVERY) {
                journal()
                tapLabel("Settings")
                waitForText("Appearance")
            },
            Shot("settings", "about", Look.BRIEF) {
                journal()
                tapLabel("Settings")
                waitForText("Appearance")
                scrollToEnd()
            },
            // The README's pictures (tools/screenshots).
            Shot("readme", "journal", README) { journal() },
            Shot("readme", "coffee", README) {
                journal()
                tap("Hills of Lumen")
                waitForText("Your rating")
            },
            Shot("readme", "search", README) {
                journal()
                type("honey")
                waitFor("only the matches") { rule.onAllNodesWithText("Morning Fog Blend").fetchSemanticsNodes().isEmpty() }
            },
            Shot("readme", "insights", README) {
                journal()
                tapLabel("Insights")
                waitForText("best")
            },
            Shot("readme", "journal-wide", listOf(Look(PictureWindow.README_TABLET))) {
                journal()
                tap("Hills of Lumen")
                waitForText("Your rating")
            },
            Shot("intro", "first", Look.BRIEF) {
                launch<MainActivity>()
                waitForText("Your personal coffee journal")
            },
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun shots(): List<Array<Any>> {
            PictureKit.assertNoStrays(SHOTS)
            return Shot.cases(SHOTS)
        }
    }
}
