package dev.roastbook.app.ui.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.roastbook.app.R
import dev.roastbook.app.data.backup.NO_SPACE_ERROR
import dev.roastbook.app.data.prefs.UserSettings
import dev.roastbook.app.ui.theme.RoastbookTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The Settings screen as a person uses it: what each card shows and what each control changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SettingsScreenTest {
    // Effects run as soon as they are launched (the v1 rule's behavior). The backup card collects
    // DataStore flows that emit from other threads; under the v2 rule's queued default that
    // collection can lag the polling in eventually by more than its timeout.
    @OptIn(ExperimentalCoroutinesApi::class)
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = UnconfinedTestDispatcher())
    private val rig = SettingsRig()
    private val context get() = rig.context
    private fun str(id: Int, vararg args: Any) = context.getString(id, *args)

    private var backs = 0
    private var licenses = 0
    private var replays = 0
    /** Whether the reader download counts as running, for the notifications row. */
    private var downloading = false

    @After fun tearDown() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(false)
        rig.close()
    }

    private fun show() {
        compose.setContent {
            RoastbookTheme {
                SettingsScreen(onBack = { backs++ }, onLicenses = { licenses++ }, onReplayIntro = { replays++ }, vm = rig.vm, readerSection = {}, downloadActive = { downloading })
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int, vararg args: Any): SemanticsNodeInteraction = compose.onNodeWithText(str(id, *args))
    private fun plural(id: Int, n: Int) = context.resources.getQuantityString(id, n, n)
    /**
     * Waits for work that hops off the main thread (DataStore, zips, HTTP). ViewModel launches run on
     * the main looper, which only proceeds when the rule idles; poll between idles.
     */
    private fun eventually(timeoutMs: Long = 10_000, done: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            compose.waitForIdle()
            if (done()) return
            check(System.currentTimeMillis() < end) { "condition not met in $timeoutMs ms" }
            Thread.sleep(10)
        }
    }
    /**
     * Taps the control labeled [id] once it is enabled. The folder's name and the backup controls'
     * enabled state come from two separate DataStore collectors, so the name can show while the
     * controls are still disabled, and a tap on a disabled control is silently dropped.
     */
    private fun tapWhenEnabled(id: Int) {
        eventually { SemanticsProperties.Disabled !in compose.onNode(hasText(str(id))).fetchSemanticsNode().config }
        text(id).performScrollTo().performClick()
    }
    private fun waitForText(value: String) = eventually { compose.onAllNodes(hasText(value)).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().isEmpty()
    private val keyField get() = compose.onNode(hasSetTextAction() and hasText(str(R.string.settings_cloud_key_hint)))
    private val modelField get() = compose.onNode(hasSetTextAction() and hasText(str(R.string.settings_cloud_model)))

    /** Returns the picker the screen just launched with [result] as its answer (null = the person backed out). */
    private fun answerPicker(result: Uri?): Intent {
        val started = shadowOf(compose.activity).nextStartedActivityForResult
        shadowOf(compose.activity).receiveResult(started.intent, if (result != null) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            result?.let { Intent().setData(it) })
        compose.waitForIdle()
        return started.intent
    }

    // ---- Top bar ----

    @Test fun theBackArrowLeavesSettings() {
        show()
        compose.onNodeWithContentDescription(str(R.string.detail_back)).performClick()
        assertEquals(1, backs)
    }

    // ---- Backup ----

    @Test fun withNoFolderDailyBackupIsOffUnavailableAndSaysWhy() {
        show()
        text(R.string.settings_backup_folder_none).assertExists()
        text(R.string.settings_choose_folder).assertIsEnabled()
        text(R.string.settings_last_backup_never).assertExists()
        // Nothing is kept anywhere until there is a folder, and a folder never chosen isn't "off".
        assertTrue(gone(plural(R.plurals.settings_backup_keeps, dev.roastbook.app.data.backup.BackupState.DEFAULT_KEEP)))
        assertTrue(gone(str(R.string.settings_backup_off_gone)))
        text(R.string.settings_daily_backup).assertIsOff().assertIsNotEnabled()
        text(R.string.settings_daily_backup_needs_folder).assertExists()
        text(R.string.settings_back_up_now).assertIsNotEnabled()
    }

    @Test fun choosingAFolderInThePickerTurnsDailyBackupOn() {
        FolderDocumentsProvider.install(java.io.File(rig.scratch, "Coffee backups"))
        show()
        text(R.string.settings_choose_folder).performScrollTo().performClick()
        val picker = answerPicker(FolderDocumentsProvider.TREE)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, picker.action)
        waitForText("Coffee backups")
        text(R.string.settings_change_folder).assertExists()
        text(R.string.settings_daily_backup).assertIsOn().assertIsEnabled()
        text(R.string.settings_daily_backup_hint).assertExists()
        compose.onNodeWithText(plural(R.plurals.settings_backup_keeps, dev.roastbook.app.data.backup.BackupState.DEFAULT_KEEP)).assertExists()
        text(R.string.settings_back_up_now).assertIsEnabled()
        assertTrue(rig.backups.folderStillGranted(FolderDocumentsProvider.TREE.toString()))
    }

    @Test fun backingOutOfTheFolderPickerChangesNothing() {
        show()
        text(R.string.settings_choose_folder).performScrollTo().performClick()
        answerPicker(null)
        text(R.string.settings_choose_folder).assertExists()
        assertNull(runBlocking { rig.backupPrefs.current() }.folderUri)
    }

    @Test fun theDailySwitchTurnsScheduledBackupsOff() {
        FolderDocumentsProvider.install(java.io.File(rig.scratch, "Coffee backups"))
        rig.vm.folderPicked(FolderDocumentsProvider.TREE)
        show()
        waitForText("Coffee backups")
        tapWhenEnabled(R.string.settings_daily_backup)
        eventually { !runBlocking { rig.backupPrefs.current() }.scheduled }
        text(R.string.settings_daily_backup).assertIsOff()
    }

    /** Everything the card shows once backups went off: why, the way back, and nothing that claims they run. */
    private fun assertBackupsOffSays(line: Int) {
        waitForText(str(line))
        text(R.string.settings_backup_folder_none).assertExists()
        // The off line follows the preference at once; the card stops being busy a moment later.
        eventually { runCatching { text(R.string.settings_choose_folder).assertIsEnabled() }.isSuccess }
        text(R.string.settings_daily_backup).assertIsOff().assertIsNotEnabled()
        text(R.string.settings_daily_backup_needs_folder).assertExists()
        text(R.string.settings_back_up_now).assertIsNotEnabled()
        assertTrue(gone(plural(R.plurals.settings_backup_keeps, dev.roastbook.app.data.backup.BackupState.DEFAULT_KEEP)))
        assertTrue(gone(str(R.string.settings_backup_failing_daily)))
        assertTrue(gone(str(R.string.settings_backup_failed, str(R.string.error_backup_io))))
    }

    @Test fun aFolderWhoseAccessIsGoneTurnsBackupsOffAndSaysToChooseAFolder() {
        runBlocking { rig.backupPrefs.setFolder(SettingsRig.TREE.toString()) }
        show()
        assertBackupsOffSays(R.string.settings_backup_off_gone)
    }

    @Test fun aStorageAppThatDoesNotAnswerKeepsTheFolderEvenWhenABackupToItFails() {
        show()
        text(R.string.settings_choose_folder).performScrollTo().performClick()
        answerPicker(SettingsRig.TREE)
        // Opening Settings with the storage app silent says so and keeps backups on...
        waitForText(str(R.string.settings_backup_folder_unnamed))
        assertTrue(gone(str(R.string.settings_backup_off_gone)))
        // ...and so does a backup that then fails: it says so, and the folder stays for the next try.
        tapWhenEnabled(R.string.settings_back_up_now)
        waitForText(str(R.string.settings_backup_failed, str(R.string.error_backup_io)))
        text(R.string.settings_backup_folder_unnamed).assertExists()
        text(R.string.settings_daily_backup).assertIsOn()
        assertTrue(gone(str(R.string.settings_backup_off_gone)))
    }

    @Test fun aFolderThatRefusesTheFileTurnsBackupsOffAndChoosingAnotherTurnsThemOn() {
        val provider = FolderDocumentsProvider.install(java.io.File(rig.scratch, "Coffee backups"))
        provider.refuseRename = true
        rig.vm.folderPicked(FolderDocumentsProvider.TREE)
        show()
        waitForText("Coffee backups")
        tapWhenEnabled(R.string.settings_back_up_now)
        assertBackupsOffSays(R.string.settings_backup_off_refused)
        assertTrue(gone(str(R.string.settings_backup_off_gone)))
        // Choosing a folder clears the off line and turns daily backup back on.
        provider.refuseRename = false
        text(R.string.settings_choose_folder).performScrollTo().performClick()
        answerPicker(FolderDocumentsProvider.TREE)
        waitForText("Coffee backups")
        eventually { gone(str(R.string.settings_backup_off_refused)) }
        text(R.string.settings_daily_backup).assertIsOn()
    }

    @Test fun theLastBackupLineGivesWhenHowBigAndHowManyCoffees() {
        val at = System.currentTimeMillis() - 3 * DateUtils.DAY_IN_MILLIS
        runBlocking { rig.backupPrefs.recordSuccess(at, "roastbook-test.zip", 3L shl 20, 4) }
        show()
        val expected = str(
            R.string.settings_last_backup,
            DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
            SettingsViewModel.humanBytes(3L shl 20),
            context.resources.getQuantityString(R.plurals.coffees, 4, 4),
        )
        waitForText(expected)
        assertTrue(gone(str(R.string.settings_last_backup_never)))
    }

    @Test fun aBackupThatJustRanSaysJustNow() {
        runBlocking { rig.backupPrefs.recordSuccess(System.currentTimeMillis(), "roastbook-test.zip", 2048, 1) }
        show()
        waitForText(
            str(
                R.string.settings_last_backup, str(R.string.settings_last_backup_just_now),
                SettingsViewModel.humanBytes(2048), context.resources.getQuantityString(R.plurals.coffees, 1, 1),
            ),
        )
    }

    /** What daily runs left in the settings before the ViewModel starts: a last backup [days] ago, and failures since. */
    private fun failedSince(days: Int, error: String) {
        FolderDocumentsProvider.install(java.io.File(rig.scratch, "Coffee backups"))
        context.contentResolver.takePersistableUriPermission(FolderDocumentsProvider.TREE, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        runBlocking {
            rig.backupPrefs.setFolder(FolderDocumentsProvider.TREE.toString())
            rig.backupPrefs.recordSuccess(System.currentTimeMillis() - days * DateUtils.DAY_IN_MILLIS, "roastbook-old.zip", 2048, 1)
            rig.backupPrefs.recordError(error)
        }
    }

    @Test fun aFailureInTheLastDaysSaysNothing() {
        failedSince(days = 2, "offline")
        show()
        waitForText("Coffee backups")
        text(R.string.settings_daily_backup).assertIsOn()
        assertTrue(gone(str(R.string.settings_backup_failing_daily)))
    }

    @Test fun failuresThatGoOnForDaysAreShownUntilTheNextSuccessAndKeepBackupsOn() {
        failedSince(days = 3, "offline")
        show()
        waitForText(str(R.string.settings_backup_failing_daily))
        text(R.string.settings_daily_backup).assertIsOn()
        assertTrue(gone(str(R.string.settings_backup_off_gone)))
        runBlocking { rig.backupPrefs.recordSuccess(System.currentTimeMillis(), "roastbook-test.zip", 10, 1) }
        eventually { gone(str(R.string.settings_backup_failing_daily)) }
    }

    @Test fun aBackupThatRanOutOfSpaceSaysSoInsteadOfBlamingTheStorageApp() {
        failedSince(days = 5, NO_SPACE_ERROR + "ENOSPC")
        show()
        waitForText(str(R.string.settings_backup_failing_full_daily))
        assertTrue(gone(str(R.string.settings_backup_failing_daily)))
    }

    @Test fun withDailyBackupOffTheNoteDoesNotPromiseAnotherTry() {
        failedSince(days = 5, "offline")
        runBlocking { rig.backupPrefs.setScheduled(false) }
        show()
        waitForText(str(R.string.settings_backup_failing))
    }

    @Test fun backUpNowShowsProgressThenTheFailureWhenTheFolderIsUnreachable() {
        FolderDocumentsProvider.install(java.io.File(rig.scratch, "Coffee backups")).failWrites = true
        rig.vm.folderPicked(FolderDocumentsProvider.TREE)
        show()
        waitForText("Coffee backups")
        // Hold the photo capture lock so the backup waits at its first step, where it can be seen running.
        runBlocking { rig.graph.photos.captureLock.lock() }
        try {
            tapWhenEnabled(R.string.settings_back_up_now)
            waitForText(str(R.string.settings_backing_up))
            text(R.string.settings_change_folder).assertIsNotEnabled()
            text(R.string.settings_restore).assertIsNotEnabled()
            text(R.string.settings_daily_backup).assertIsNotEnabled()
        } finally {
            rig.graph.photos.captureLock.unlock()
        }
        eventually { rig.vm.ui.value.working == BackupUi.Working.NONE }
        waitForText(str(R.string.settings_backup_failed, str(R.string.error_backup_io)))
        // A failure that may pass keeps the folder and daily backup.
        text(R.string.settings_back_up_now).assertIsEnabled()
        text(R.string.settings_change_folder).assertIsEnabled()
        text(R.string.settings_daily_backup).assertIsOn()
        assertTrue(gone(str(R.string.settings_backup_off_gone)))
    }

    @Test fun backUpNowToTheChosenFolderSavesAZipAndShowsTheNewLastBackup() {
        val folder = java.io.File(rig.scratch, "Coffee backups")
        FolderDocumentsProvider.install(folder)
        runBlocking { rig.graph.insertCoffee(java.util.UUID.randomUUID().toString()) { copy(roaster = "Sable & Rye") } }
        show()
        text(R.string.settings_choose_folder).performScrollTo().performClick()
        answerPicker(FolderDocumentsProvider.TREE)
        // The folder's own name replaces "None chosen".
        waitForText("Coffee backups")
        tapWhenEnabled(R.string.settings_back_up_now)
        val one = context.resources.getQuantityString(R.plurals.coffees, 1, 1)
        eventually { folder.listFiles().orEmpty().any { it.name.endsWith(".zip") } && rig.vm.ui.value.message != null }
        val zip = folder.listFiles()!!.single()
        waitForText(str(R.string.settings_backup_done, one, SettingsViewModel.humanBytes(zip.length())))
        eventually { gone(str(R.string.settings_last_backup_never)) }
    }

    // ---- Restore ----

    private fun pickBackup(n: Int): android.net.Uri {
        val zip = rig.backupZip(n)
        show()
        text(R.string.settings_restore).performScrollTo().performClick()
        val uri = Uri.fromFile(zip)
        val picker = answerPicker(uri)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
        assertTrue(picker.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!.contains("application/zip"))
        return uri
    }

    @Test fun aPickedBackupAsksBeforeReplacingWithItsDateAndCounts() {
        pickBackup(n = 2)
        waitForText(str(R.string.settings_restore_title))
        val p = rig.vm.ui.value.pendingRestore!!
        val date = SettingsViewModel.backupMadeAt(p.manifest.createdAt)
        text(
            R.string.settings_restore_body, date,
            context.resources.getQuantityString(R.plurals.coffees, 2, 2), context.resources.getQuantityString(R.plurals.photos, 0, 0),
        ).assertExists()
    }

    /** The app's strings are English only, so the backup's date inside the sentence is English too. */
    @Test @Config(qualifiers = "de")
    fun theRestoreQuestionDatesTheBackupInEnglishOnAGermanDevice() = restoreDateIsEnglish()

    @Test @Config(qualifiers = "ar")
    fun theRestoreQuestionDatesTheBackupInEnglishOnAnArabicDevice() {
        // Only the date is checked here: the counts come from plurals, formatted by Android.
        val english = restoreQuestionShown()
        compose.onNode(hasText(english, substring = true)).assertExists()
    }

    private fun restoreDateIsEnglish() {
        val english = restoreQuestionShown()
        text(
            R.string.settings_restore_body, english,
            context.resources.getQuantityString(R.plurals.coffees, 2, 2), context.resources.getQuantityString(R.plurals.photos, 0, 0),
        ).assertExists()
    }

    /** Opens the restore question for a two-coffee backup; returns its date as an English reader expects it. */
    private fun restoreQuestionShown(): String {
        pickBackup(n = 2)
        waitForText(str(R.string.settings_restore_title))
        val created = rig.vm.ui.value.pendingRestore!!.manifest.createdAt
        return java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a", java.util.Locale.US)
            .format(java.time.Instant.ofEpochMilli(created).atZone(java.time.ZoneId.systemDefault()))
    }

    @Test fun confirmingTheRestoreReplacesTheLibraryAndSaysSo() {
        pickBackup(n = 2)
        waitForText(str(R.string.settings_restore_yes))
        runBlocking { rig.graph.insertCoffee(java.util.UUID.randomUUID().toString()) { copy(roaster = "Stillwick Roasters") } }
        text(R.string.settings_restore_yes).performClick()
        waitForText(str(R.string.settings_restore_done, context.resources.getQuantityString(R.plurals.coffees, 2, 2)))
        assertTrue(gone(str(R.string.settings_restore_title)))
        assertEquals(rig.seededIds.toSet(), runBlocking { rig.graph.dao.allIds() }.toSet())
    }

    @Test fun cancelingTheRestoreClosesTheDialogAndKeepsTheLibrary() {
        pickBackup(n = 1)
        waitForText(str(R.string.settings_restore_title))
        val extra = java.util.UUID.randomUUID().toString()
        runBlocking { rig.graph.insertCoffee(extra) { copy(roaster = "Northwind") } }
        text(R.string.detail_cancel).performClick()
        compose.waitForIdle()
        assertTrue(gone(str(R.string.settings_restore_title)))
        assertTrue(extra in runBlocking { rig.graph.dao.allIds() })
    }

    @Test fun aFileThatIsNotABackupIsRefusedInline() {
        show()
        text(R.string.settings_restore).performScrollTo().performClick()
        answerPicker(Uri.fromFile(rig.junkFile()))
        waitForText(str(R.string.settings_restore_failed, str(R.string.error_backup_bad_archive)))
        assertTrue(gone(str(R.string.settings_restore_title)))
    }

    // ---- Cloud AI ----

    @Test fun withNoKeyTheCardSaysBagsAreReadOnDeviceAndOffersOnlySave() {
        show()
        text(R.string.settings_cloud_key_none).assertExists()
        text(R.string.settings_cloud_save).assertIsNotEnabled()
        assertTrue(gone(str(R.string.settings_cloud_test)))
        assertTrue(gone(str(R.string.settings_cloud_remove)))
        assertTrue(compose.onAllNodes(hasSetTextAction() and hasText(str(R.string.settings_cloud_model))).fetchSemanticsNodes().isEmpty())
    }

    /**
     * The key field is a password field, so Android's autofill would offer saved passwords the
     * moment Tab reaches it, and its popup would take the keyboard. An API key is pasted from the
     * provider, never one of the person's passwords: the field is kept out of autofill.
     */
    @Test fun theKeyFieldIsNotAnAutofillTarget() {
        show()
        val config = keyField.fetchSemanticsNode().config
        assertEquals(ContentDataType.None, config.getOrElseNullable(SemanticsProperties.ContentDataType) { null })
    }

    @Test fun savingAKeyShowsItsLastFourCharactersAndClearsTheField() {
        show()
        keyField.performTextInput("FAKETestKey1234")
        text(R.string.settings_cloud_save).performScrollTo().assertIsEnabled().performClick()
        waitForText(str(R.string.settings_cloud_key_saved, "1234"))
        assertEquals("FAKETestKey1234", rig.graph.secrets.key)
        text(R.string.settings_cloud_save).assertIsNotEnabled()
        text(R.string.settings_cloud_test).assertExists()
        text(R.string.settings_cloud_remove).assertExists()
    }

    @Test fun testingAKeyShowsTestingThenTheResult() {
        runBlocking { rig.graph.secrets.setGeminiKey("FAKETestKey1234") }
        // The server holds its answer until the test has seen the in-flight state.
        val release = CountDownLatch(1)
        rig.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                release.await(10, TimeUnit.SECONDS)
                return MockResponse().setBody("""{"name":"models/x"}""")
            }
        }
        show()
        try {
            text(R.string.settings_cloud_test).performScrollTo().performClick()
            waitForText(str(R.string.settings_cloud_testing))
            text(R.string.settings_cloud_testing).assertIsNotEnabled()
        } finally {
            release.countDown()
        }
        waitForText(str(R.string.settings_cloud_test_ok, UserSettings.DEFAULT_GEMINI_MODEL))
        text(R.string.settings_cloud_test).assertIsEnabled()
    }

    @Test fun aRefusedKeyShowsTheKeyError() {
        runBlocking { rig.graph.secrets.setGeminiKey("FAKETestKey1234") }
        rig.server.enqueue(MockResponse().setResponseCode(403))
        show()
        text(R.string.settings_cloud_test).performScrollTo().performClick()
        waitForText(str(R.string.cloud_err_key))
    }

    /**
     * A refused key is said under its field (as in the other Merriment Labs apps): within 8dp below it,
     * as the field's own error, and gone once the field is edited.
     */
    @Test fun aRefusedKeySitsUnderItsFieldAndClearsOnEdit() {
        runBlocking { rig.graph.secrets.setGeminiKey("FAKETestKey1234") }
        rig.server.enqueue(MockResponse().setResponseCode(403))
        show()
        text(R.string.settings_cloud_test).performScrollTo().performClick()
        waitForText(str(R.string.cloud_err_key))
        val field = compose.onNode(hasSetTextAction() and hasText(str(R.string.settings_cloud_key_hint))).fetchSemanticsNode()
        val sentence = compose.onNodeWithText(str(R.string.cloud_err_key), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val gap = (sentence.top - field.boundsInRoot.bottom) / context.resources.displayMetrics.density
        assertTrue("the sentence sits right under the field: ${gap}dp", gap in -1f..8f)
        assertEquals(str(R.string.cloud_err_key), field.config[SemanticsProperties.Error])
        compose.onNode(hasSetTextAction() and hasText(str(R.string.settings_cloud_key_hint))).performTextInput("A")
        compose.waitForIdle()
        text(R.string.cloud_err_key).assertDoesNotExist()
    }

    /** The row's sentence for these parts, in the order the row names them. */
    private fun offLine(vararg parts: Int): String {
        val names = parts.map { str(it) }
        val list = when (names.size) {
            1 -> names[0]
            2 -> str(R.string.list_two, names[0], names[1])
            else -> str(R.string.list_three, names[0], names[1], names[2])
        }
        return str(R.string.settings_notifications_off, list)
    }

    private fun refuse(c: android.content.Context = context, forGood: Boolean = false) {
        dev.roastbook.app.ui.components.PermissionAsks.markAsked(c, android.Manifest.permission.POST_NOTIFICATIONS)
        if (forGood) c.getSharedPreferences("permission_asks", android.content.Context.MODE_PRIVATE).edit()
            .putBoolean(android.Manifest.permission.POST_NOTIFICATIONS + ".blocked", true).commit()
    }

    /**
     * After notifications were refused (as in the other Merriment Labs apps), Settings says what
     * can't show and offers the way back: Allow notifications while Android still asks, then Open Settings.
     */
    @Test fun afterARefusalSettingsSaysWhatCantShowAndOffersAllow() {
        refuse()
        showAsking()
        text(R.string.settings_notifications_off, str(R.string.notif_off_reminders)).performScrollTo().assertExists()
        text(R.string.settings_allow_notifications).performScrollTo().performClick()
        eventually { launched == listOf<Any?>(android.Manifest.permission.POST_NOTIFICATIONS) }
    }

    @Test fun refusedForGoodSettingsOffersOpenSettings() {
        refuse(forGood = true)
        show()
        text(R.string.settings_notifications_off, str(R.string.notif_off_reminders)).performScrollTo().assertExists()
        compose.onNode(hasText(str(R.string.permission_open_settings)), useUnmergedTree = true).assertExists()
    }

    @Test fun withNotificationsNeverAskedOrAllowedSettingsSaysNothing() {
        show()
        compose.onAllNodesWithText(str(R.string.settings_allow_notifications)).assertCountEquals(0)
    }

    /** "Not now" counts like a refusal here: the row names everything that now goes quiet. */
    @Test fun afterNotNowOnTheWeeklyCheckTheRowNamesRemindersAndTheUpdateNotice() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        showAsking()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.permission_not_now)).fetchSemanticsNodes().isNotEmpty() }
        text(R.string.permission_not_now).performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(offLine(R.string.notif_off_reminders, R.string.notif_off_update)).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("nothing was asked", launched.isEmpty())
    }

    /** Refused once, so both could show: the row at the top leaves the update notice to the sentence until it is answered. */
    @Test fun whileTheWeeklySentenceWaitsTheRowAtTheTopLeavesTheUpdateNoticeToIt() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        refuse()
        showAsking()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(offLine(R.string.notif_off_reminders)).assertExists()
        text(R.string.permission_not_now).performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(offLine(R.string.notif_off_reminders, R.string.notif_off_update)).fetchSemanticsNodes().isNotEmpty()
        }
        text(R.string.update_ask).assertDoesNotExist()
    }

    /** Android 12 has no question to ask: notifications off in Android's settings show the row with Open Settings. */
    @Test @Config(sdk = [31]) fun beforeAndroid13NotificationsTurnedOffShowTheRowWithOpenSettings() {
        for (c in listOf(context, compose.activity)) shadowOf(c.getSystemService(android.app.NotificationManager::class.java)).setNotificationsEnabled(false)
        runBlocking { rig.graph.userPrefs.setWeeklyUpdateCheck(true) }
        show()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(offLine(R.string.notif_off_reminders, R.string.notif_off_update)).fetchSemanticsNodes().isNotEmpty() }
        text(R.string.update_ask).assertDoesNotExist()
        text(R.string.permission_open_settings).performClick()
        val opened = shadowOf(compose.activity).nextStartedActivity
        assertEquals("the app's notification settings", android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened.action)
        assertEquals(context.packageName, opened.getStringExtra(android.provider.Settings.EXTRA_APP_PACKAGE))
    }

    @Test @Config(sdk = [31]) fun beforeAndroid13WithNotificationsOnNothingShows() {
        runBlocking { rig.graph.userPrefs.setWeeklyUpdateCheck(true) }
        show()
        compose.onAllNodesWithText(offLine(R.string.notif_off_reminders, R.string.notif_off_update)).assertCountEquals(0)
    }

    @Test fun aRunningDownloadIsNamedToo() {
        refuse()
        runBlocking { rig.graph.userPrefs.setWeeklyUpdateCheck(true) }
        downloading = true
        show()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(offLine(R.string.notif_off_reminders, R.string.notif_off_update, R.string.notif_off_download))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun withNothingThatNeedsNotificationsTheRowStaysAway() {
        refuse()
        runBlocking { rig.graph.userPrefs.setSecondLookEnabled(false) }
        show()
        compose.waitForIdle()
        compose.onAllNodesWithText(str(R.string.settings_allow_notifications)).assertCountEquals(0)
    }

    @Test fun removingTheKeyReturnsTheCardToNoKey() {
        runBlocking { rig.graph.secrets.setGeminiKey("FAKETestKey1234") }
        show()
        text(R.string.settings_cloud_key_saved, "1234").assertExists()
        text(R.string.settings_cloud_remove).performScrollTo().performClick()
        waitForText(str(R.string.settings_cloud_key_none))
        assertNull(rig.graph.secrets.key)
    }

    @Test fun theModelCanBeChangedOnceAKeyIsSaved() {
        runBlocking { rig.graph.secrets.setGeminiKey("FAKETestKey1234") }
        show()
        modelField.assertExists()
        // The Save action appears only when the name differs from the stored one.
        assertTrue(gone(str(R.string.detail_save)))
        modelField.performScrollTo().performTextReplacement("gemini-next-flash")
        text(R.string.detail_save).performScrollTo().performClick()
        eventually { runBlocking { rig.graph.userPrefs.current() }.geminiModel == "gemini-next-flash" }
        eventually { gone(str(R.string.detail_save)) }
    }

    @Test fun aBlankModelNameOffersNoSave() {
        runBlocking { rig.graph.secrets.setGeminiKey("FAKETestKey1234") }
        show()
        modelField.performScrollTo().performTextReplacement("  ")
        assertTrue(gone(str(R.string.detail_save)))
    }

    // ---- Reminders and photos ----

    @Test fun secondLookOffersItsIntervalsAndStoresTheChoice() {
        show()
        text(R.string.settings_second_look).performScrollTo().assertIsOn()
        compose.onNodeWithText(plural(R.plurals.settings_second_look_hint, UserSettings.DEFAULT_SECOND_LOOK_DAYS)).assertExists()
        UserSettings.SECOND_LOOK_CHOICES.forEach { compose.onNodeWithText(plural(R.plurals.settings_days, it)).assertExists() }
        compose.onNodeWithText(plural(R.plurals.settings_days, 10)).performScrollTo().performClick()
        eventually { runBlocking { rig.graph.userPrefs.current() }.secondLookDays == 10 }
        waitForText(plural(R.plurals.settings_second_look_hint, 10))
    }

    @Test fun turningSecondLookOffHidesTheIntervals() {
        show()
        text(R.string.settings_second_look).performScrollTo().performClick()
        eventually { !runBlocking { rig.graph.userPrefs.current() }.secondLookEnabled }
        eventually { gone(plural(R.plurals.settings_days, 3)) }
        text(R.string.settings_second_look).assertIsOff()
    }

    @Test fun savingBagPhotosToTheGalleryIsAStoredSwitch() {
        show()
        text(R.string.settings_save_squares).performScrollTo().assertIsOff().performClick()
        eventually { runBlocking { rig.graph.userPrefs.current() }.saveSquaresToPhotos }
        text(R.string.settings_save_squares).assertIsOn()
    }

    // ---- Appearance (the screen wires the section to the ViewModel) ----

    @Test fun theAppearanceControlsReachTheStoredSettings() {
        show()
        text(R.string.settings_theme_dark).performScrollTo().performClick()
        text(R.string.settings_high_contrast).performScrollTo().performClick()
        eventually {
            val s = runBlocking { rig.graph.userPrefs.current() }
            s.themeMode == dev.roastbook.app.data.prefs.ThemeMode.DARK && s.highContrast
        }
    }

    // ---- About ----

    private fun aboutRow(title: Int, subtitle: Int, kind: Int): SemanticsNodeInteraction {
        val description = str(kind, str(title), str(subtitle).removeSuffix("."))
        return compose.onNode(hasContentDescription(description)).performScrollTo()
    }
    /** The intro can be shown again from Settings, as a row that opens a screen in the app. */
    @Test fun theIntroCanBeShownAgainFromSettings() {
        show()
        aboutRow(R.string.settings_replay_intro, R.string.settings_replay_intro_hint, R.string.about_row).performClick()
        assertEquals(1, replays)
    }

    /** The size, line height and weight a text node is drawn with. */
    private fun style(node: SemanticsNodeInteraction): androidx.compose.ui.text.TextStyle {
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single().layoutInput.style
    }

    @Test fun theIntroRowSitsAboveTheAboutBlockSoTheHouseOrderStaysWhole() {
        show()
        // Positions, not clipped bounds: one of the two may sit below the window.
        val replay = compose.onNode(hasContentDescription(str(R.string.about_row, str(R.string.settings_replay_intro), str(R.string.settings_replay_intro_hint))))
            .performScrollTo().fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
        val about = compose.onNode(hasText(str(R.string.settings_about)) and androidx.compose.ui.test.isHeading()).fetchSemanticsNode().positionInRoot.y
        assertTrue("the intro row ends before the About label", replay <= about)
        // Help is followed by Contact with nothing between: one divider row apart at most.
        val contact = aboutContactRow().fetchSemanticsNode().positionInRoot.y
        val help = compose.onNode(hasContentDescription(str(R.string.about_opens_browser, str(R.string.about_help), str(R.string.about_help_hint))))
            .fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
        assertTrue("Contact comes right after Help", contact - help in 0f..4f)
    }

    @Test fun theAboutHeaderAndCopyrightUseTheHouseSizes() {
        show()
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        val title = style(compose.onNodeWithText(str(R.string.settings_version, version), useUnmergedTree = true).performScrollTo())
        assertEquals(16f, title.fontSize.value, 0.01f)
        assertEquals(androidx.compose.ui.text.font.FontWeight.Medium, title.fontWeight)
        assertEquals(14f, style(compose.onNodeWithText(str(R.string.app_subtitle), useUnmergedTree = true)).fontSize.value, 0.01f)
        val copyright = text(R.string.settings_copyright).performScrollTo()
        assertEquals(12f, style(copyright).fontSize.value, 0.01f)
        assertTrue("below the card's last row", copyright.fetchSemanticsNode().boundsInRoot.top >= aboutContactRow().fetchSemanticsNode().boundsInRoot.bottom)
    }

    private fun aboutContactRow() = compose.onNode(
        hasContentDescription(str(R.string.about_opens_email, str(R.string.about_contact), str(R.string.about_contact_address))),
    ).performScrollTo()

    @Test fun theAboutCardShowsTheVersionAndTheCopyrightLine() {
        show()
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        text(R.string.settings_version, version).assertExists()
        text(R.string.app_subtitle).assertExists()
        text(R.string.settings_copyright).assertExists()
    }

    @Test fun helpAndPrivacyOpenTheirPagesInTheBrowser() {
        show()
        aboutRow(R.string.about_help, R.string.about_help_hint, R.string.about_opens_browser).performClick()
        val help = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, help.action)
        assertEquals(str(R.string.support_url), help.dataString)
        aboutRow(R.string.settings_privacy_policy, R.string.about_privacy_hint, R.string.about_opens_browser).performClick()
        assertEquals(str(R.string.privacy_policy_url), shadowOf(compose.activity).nextStartedActivity.dataString)
    }

    /** On a laptop-class device a page opens as a normal browser tab, never inside the app. */
    @Test fun onALaptopHelpOpensAsANormalBrowserTab() {
        shadowOf(context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_PC, true)
        show()
        aboutRow(R.string.about_help, R.string.about_help_hint, R.string.about_opens_browser).performClick()
        val help = shadowOf(compose.activity).nextStartedActivity
        assertEquals(str(R.string.support_url), help.dataString)
        assertFalse(help.hasExtra(androidx.browser.customtabs.CustomTabsIntent.EXTRA_SESSION))
    }

    @Test fun withNoBrowserTheRowSaysWhichPageCouldNotOpen() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        show()
        aboutRow(R.string.about_help, R.string.about_help_hint, R.string.about_opens_browser).performClick()
        waitForText(str(R.string.about_no_browser, str(R.string.support_url)))
    }

    @Test fun contactWritesAnEmailWithTheVersionAsTheSubject() {
        show()
        aboutContactRow().performClick()
        val mail = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, mail.action)
        assertEquals("mailto:", mail.dataString)
        assertEquals(listOf(str(R.string.about_contact_address)), mail.getStringArrayExtra(Intent.EXTRA_EMAIL)!!.toList())
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        assertEquals(str(R.string.settings_version, version), mail.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test fun withNoEmailAppContactSaysWhereToWrite() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        show()
        aboutContactRow().performClick()
        waitForText(str(R.string.about_contact_no_app, ""))
    }

    @Test fun theSharedRowsComeFirstInTheirFixedOrderThenHelpAndContact() {
        show()
        val browser = R.string.about_opens_browser
        val rows = listOf(
            str(browser, str(R.string.about_maker), str(R.string.about_maker_hint)),
            str(browser, str(R.string.about_source), str(R.string.about_source_hint)),
            str(browser, str(R.string.settings_privacy_policy), str(R.string.about_privacy_hint).removeSuffix(".")),
            str(R.string.about_row, str(R.string.settings_licenses), str(R.string.about_licenses_hint)),
            str(browser, str(R.string.about_license), str(R.string.about_license_hint)),
            "${str(R.string.update_check)}, ${str(R.string.update_idle_off)}",
            str(browser, str(R.string.about_help), str(R.string.about_help_hint)),
            str(R.string.about_opens_email, str(R.string.about_contact), str(R.string.about_contact_address)),
        )
        // Scrolling moves the rows, so compare each pair after scrolling to the second of them.
        rows.zipWithNext().forEach { (a, b) ->
            compose.onNode(hasContentDescription(b)).performScrollTo()
            val ya = compose.onNode(hasContentDescription(a)).fetchSemanticsNode().positionInRoot.y
            val yb = compose.onNode(hasContentDescription(b)).fetchSemanticsNode().positionInRoot.y
            assertTrue("$a above $b", ya < yb)
        }
    }

    @Test fun sourceCodeAndLicenseOpenThePublicRepository() {
        show()
        aboutRow(R.string.about_source, R.string.about_source_hint, R.string.about_opens_browser).performClick()
        assertEquals(str(R.string.about_source_url), shadowOf(compose.activity).nextStartedActivity.dataString)
        aboutRow(R.string.about_license, R.string.about_license_hint, R.string.about_opens_browser).performClick()
        assertEquals(str(R.string.about_license_url), shadowOf(compose.activity).nextStartedActivity.dataString)
        aboutRow(R.string.about_maker, R.string.about_maker_hint, R.string.about_opens_browser).performClick()
        assertEquals(str(R.string.about_maker_url), shadowOf(compose.activity).nextStartedActivity.dataString)
    }

    /** The updates row: one button whose description is its title and its line. */
    private fun updateRow(line: Int = R.string.update_idle_off) =
        compose.onNode(hasContentDescription("${str(R.string.update_check)}, ${str(line)}")).performScrollTo()
    /** The switch at the row's end: its own stop, "Check weekly". */
    private fun weeklySwitch() = compose.onNode(hasContentDescription(str(R.string.update_weekly)))
    private fun waitForBar(message: String) = eventually { compose.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty() }
    /** Closes the bar, which can sit over the row once it is scrolled to the bottom edge. */
    private fun closeBar() {
        compose.onNode(hasContentDescription(str(R.string.action_close))).performClick()
        compose.waitForIdle()
    }

    @Test fun aNewerReleaseIsAnnouncedInTheMessageBarAndOpensOnlyFromViewRelease() {
        rig.server.enqueue(MockResponse().setBody("""{"tag_name":"v99.0.0"}"""))
        show()
        updateRow().performClick()
        waitForBar(str(R.string.update_available, "99.0.0"))
        updateRow().assertExists() // the line went back to explaining the row; the answer is only in the bar
        assertNull("nothing opens by itself", shadowOf(compose.activity).peekNextStartedActivity())
        text(R.string.update_view_release).performClick()
        assertEquals(dev.roastbook.app.update.UpdateChecker.RELEASES_PAGE, shadowOf(compose.activity).nextStartedActivity.dataString)
        assertEquals("/repos/jessejamesjohnston/roastbook/releases/latest", rig.server.takeRequest(5, TimeUnit.SECONDS)!!.path)
    }

    @Test fun theBarSaysSoWhenThisIsTheLatestNothingIsPublishedOrGitHubFailed() {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
        rig.server.enqueue(MockResponse().setBody("""{"tag_name":"v$version"}"""))
        rig.server.enqueue(MockResponse().setResponseCode(404))
        rig.server.enqueue(MockResponse().setResponseCode(500))
        show()
        updateRow().performClick()
        waitForBar(str(R.string.update_latest))
        closeBar()
        updateRow().performClick()
        waitForBar(str(R.string.update_no_release))
        closeBar()
        updateRow().performClick()
        waitForBar(str(R.string.update_failed))
        closeBar()
        eventually { compose.onAllNodesWithText(str(R.string.update_failed)).fetchSemanticsNodes().isEmpty() }
        assertNull("nothing opens without a newer release", shadowOf(compose.activity).peekNextStartedActivity())
    }

    @Test fun noConnectionSaysSoInTheBar() {
        rig.server.shutdown()
        show()
        updateRow().performClick()
        waitForBar(str(R.string.update_offline))
    }

    @Test fun theRowChecksAndNeverFlipsTheSwitchAndTheSwitchNeverChecks() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        rig.server.enqueue(MockResponse().setResponseCode(404))
        show()
        updateRow().performClick()
        waitForBar(str(R.string.update_no_release))
        closeBar()
        weeklySwitch().assertIsOff()
        assertEquals(1, rig.server.requestCount)
        weeklySwitch().performClick()
        eventually { runBlocking { rig.graph.userPrefs.current() }.weeklyUpdateCheck }
        updateRow(R.string.update_idle_on).assertExists()
        assertEquals("the switch asks GitHub nothing", 1, rig.server.requestCount)
    }

    /** However long GitHub takes (offline waits out the connect timeout), the line says the check is running. */
    @Test fun theLineSaysCheckingForTheWholeWait() {
        rig.server.enqueue(MockResponse().setResponseCode(500).setHeadersDelay(2, TimeUnit.SECONDS))
        show()
        updateRow().performClick()
        updateRow(R.string.update_checking).assertExists()
        Thread.sleep(1_200)
        compose.waitForIdle()
        updateRow(R.string.update_checking).assertExists()
        waitForBar(str(R.string.update_failed))
        updateRow().assertExists()
    }

    private lateinit var inputMode: androidx.compose.ui.input.InputModeManager

    /** The screen with a keyboard: Tab moves focus. */
    private fun showWithKeyboard() {
        compose.setContent {
            RoastbookTheme {
                inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
                SettingsScreen(onBack = {}, vm = rig.vm, readerSection = {}, downloadActive = { false })
            }
        }
        compose.runOnIdle { inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
    }

    private fun tab(from: SemanticsNodeInteraction) = from.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Tab) }
    private fun viewRelease() = compose.onNode(androidx.compose.ui.test.hasText(str(R.string.update_view_release)) and androidx.compose.ui.test.hasClickAction())
    private fun closeButton() = compose.onNode(hasContentDescription(str(R.string.action_close)))

    @Test fun withTheBarShowingItsButtonsAreTheNextTabStopsAfterTheRow() {
        rig.server.enqueue(MockResponse().setBody("""{"tag_name":"v99.0.0"}"""))
        showWithKeyboard()
        val row = updateRow()
        row.requestFocus()
        row.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Enter) }
        waitForBar(str(R.string.update_available, "99.0.0"))
        updateRow().assertIsFocused() // the bar took no focus
        tab(updateRow())
        viewRelease().assertIsFocused()
        tab(viewRelease())
        closeButton().assertIsFocused()
        tab(closeButton())
        weeklySwitch().assertIsFocused()
        assertNull("nothing opened", shadowOf(compose.activity).peekNextStartedActivity())
    }

    @Test fun closingTheBarFromTheKeyboardReturnsFocusToTheRow() {
        rig.server.enqueue(MockResponse().setResponseCode(404))
        showWithKeyboard()
        updateRow().requestFocus()
        updateRow().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Enter) }
        waitForBar(str(R.string.update_no_release))
        tab(updateRow())
        closeButton().assertIsFocused()
        closeButton().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Enter) }
        eventually { compose.onAllNodesWithText(str(R.string.update_no_release)).fetchSemanticsNodes().isEmpty() }
        updateRow().assertIsFocused()
    }

    @Test fun aSecondPressWhileCheckingIsIgnored() {
        rig.server.enqueue(MockResponse().setResponseCode(404).setHeadersDelay(1, TimeUnit.SECONDS))
        rig.server.enqueue(MockResponse().setResponseCode(404))
        show()
        updateRow().performClick()
        updateRow(R.string.update_checking).performClick()
        waitForBar(str(R.string.update_no_release))
        assertEquals(1, rig.server.requestCount)
    }

    @Test fun aSwitchThatWasOnBeforeShowsOn() {
        runBlocking { rig.graph.userPrefs.setWeeklyUpdateCheck(true) }
        show()
        weeklySwitch().performScrollTo().assertIsOn()
        updateRow(R.string.update_idle_on).assertExists()
    }

    @Test fun theWeeklyCheckStartsOffAndItsSwitchIsStoredAndArmsTheJob() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        show()
        weeklySwitch().performScrollTo().assertIsOff().performClick()
        eventually { runBlocking { rig.graph.userPrefs.current() }.weeklyUpdateCheck }
        weeklySwitch().assertIsOn()
        eventually {
            androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWork(dev.roastbook.app.update.WeeklyUpdateCheck.WORK_NAME).get()
                .any { it.state == androidx.work.WorkInfo.State.ENQUEUED }
        }
        assertEquals("turning it on asks GitHub nothing by itself", 0, rig.server.requestCount)
    }

    /** Permission requests the screen launched; each is answered "granted" at once. */
    private val launched = mutableListOf<Any?>()
    private val grantingRegistry = object : androidx.activity.result.ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I,
            options: androidx.core.app.ActivityOptionsCompat?,
        ) {
            launched += input
            dispatchResult(requestCode, true)
        }
    }

    /** Whether the Settings screen is shown; turning it off and on is leaving and coming back. */
    private var onSettings by androidx.compose.runtime.mutableStateOf(true)

    private fun showAsking() {
        compose.setContent {
            if (!onSettings) return@setContent
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.activity.compose.LocalActivityResultRegistryOwner provides object : androidx.activity.result.ActivityResultRegistryOwner {
                    override val activityResultRegistry = grantingRegistry
                },
            ) {
                RoastbookTheme { SettingsScreen(onBack = {}, vm = rig.vm, readerSection = {}, downloadActive = { downloading }) }
            }
        }
        compose.waitForIdle()
    }

    @Test fun theWeeklyCheckSaysWhyBeforeAndroidAsksForNotifications() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        showAsking()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("nothing asked while the reason shows", launched.isEmpty())
        fun box(id: Int) = compose.onNodeWithText(str(id)).fetchSemanticsNode().boundsInRoot
        val reason = box(R.string.update_ask)
        val notNow = box(R.string.permission_not_now)
        val go = box(R.string.permission_continue)
        assertTrue("actions under the reason", notNow.top >= reason.bottom && go.top >= reason.bottom)
        assertTrue("Not now, then Continue at the end", notNow.right <= go.left && kotlin.math.abs(notNow.center.y - go.center.y) < 2f)
        text(R.string.permission_continue).performScrollTo().performClick()
        eventually { launched == listOf<Any?>(android.Manifest.permission.POST_NOTIFICATIONS) }
        text(R.string.update_ask).assertDoesNotExist()
        eventually { runBlocking { rig.graph.userPrefs.current() }.weeklyUpdateCheck }
    }

    @Test fun notNowOnTheWeeklyReasonAsksNothingAndLeavesTheCheckOn() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        showAsking()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.permission_not_now)).fetchSemanticsNodes().isNotEmpty() }
        text(R.string.permission_not_now).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isEmpty() }
        assertTrue(launched.isEmpty())
        eventually { runBlocking { rig.graph.userPrefs.current() }.weeklyUpdateCheck }
    }

    @Test fun aSentenceLeftUnansweredShowsAgainOnTheNextVisit() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        showAsking()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isNotEmpty() }
        eventually { runBlocking { rig.graph.userPrefs.current() }.weeklyUpdateCheck }
        // The person leaves Settings without an answer, then comes back.
        compose.runOnIdle { onSettings = false }
        compose.waitForIdle()
        text(R.string.update_ask).assertDoesNotExist()
        compose.runOnIdle { onSettings = true }
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(launched.isEmpty())
    }

    /** After one refusal Android would still ask: a sentence left unanswered is back on the next visit. */
    @Test fun afterOneRefusalASentenceLeftUnansweredShowsAgainOnTheNextVisit() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        refuse()
        showAsking()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isNotEmpty() }
        eventually { runBlocking { rig.graph.userPrefs.current() }.weeklyUpdateCheck }
        compose.runOnIdle { onSettings = false }
        compose.waitForIdle()
        compose.runOnIdle { onSettings = true }
        compose.waitForIdle()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isNotEmpty() }
        // Answered with Not now, it stays answered across visits.
        text(R.string.permission_not_now).performScrollTo().performClick()
        compose.runOnIdle { onSettings = false }
        compose.waitForIdle()
        compose.runOnIdle { onSettings = true }
        compose.waitForIdle()
        text(R.string.update_ask).assertDoesNotExist()
        assertTrue(launched.isEmpty())
    }

    @Test fun afterNotNowTurningTheSwitchOffAndOnBringsTheSentenceBack() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        showAsking()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.permission_not_now)).fetchSemanticsNodes().isNotEmpty() }
        text(R.string.permission_not_now).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isEmpty() }
        weeklySwitch().performScrollTo().performClick()
        eventually { !runBlocking { rig.graph.userPrefs.current() }.weeklyUpdateCheck }
        text(R.string.update_ask).assertDoesNotExist()
        weeklySwitch().performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(str(R.string.update_ask)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(launched.isEmpty())
    }

    /**
     * One muted line under the Backup card says what Android's own backup carries; it must match the
     * rules file, so a change to what that backup includes fails here until the sentence follows.
     */
    @Test fun theBackupCardSaysWhatAndroidsOwnBackupCarries() {
        show()
        text(R.string.settings_android_backup_note).performScrollTo().assertExists()
        val rules = listOf(java.io.File("src/main/res/xml/data_extraction_rules.xml"), java.io.File("app/src/main/res/xml/data_extraction_rules.xml"))
            .first { it.isFile }.readText()
        val cloud = Regex("""<include domain="(\w+)" path="([^"]+)"""").findAll(rules.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>"))
            .map { "${it.groupValues[1]}:${it.groupValues[2]}" }.toList()
        assertEquals("the sentence describes these two folders", listOf("file:autobackup/", "file:datastore/"), cloud)
    }

    /** A settings toggle row: at least 56dp, a 16sp Medium title over a 14sp hint (as in the other Merriment Labs apps). */
    @Test fun aSwitchRowUsesTheHouseRowNumbers() {
        show()
        val row = text(R.string.settings_high_contrast).performScrollTo().fetchSemanticsNode()
        val density = context.resources.displayMetrics.density
        assertTrue("at least 56dp: ${row.size.height / density}", row.size.height / density >= 56f - 0.5f)
        val title = style(compose.onNodeWithText(str(R.string.settings_high_contrast), useUnmergedTree = true))
        assertEquals(16f, title.fontSize.value, 0.01f)
        assertEquals(androidx.compose.ui.text.font.FontWeight.Medium, title.fontWeight)
        assertEquals(14f, style(compose.onNodeWithText(str(R.string.settings_high_contrast_hint), useUnmergedTree = true)).fontSize.value, 0.01f)
    }

    /**
     * Where the page's column starts, from the back button, whose 48dp target sits at its start edge
     * (its semantics bounds are the 40dp circle, 4dp inside the target).
     */
    private fun columnStart(): Float {
        val back = compose.onNodeWithContentDescription(str(R.string.detail_back)).fetchSemanticsNode().boundsInRoot
        return back.left / context.resources.displayMetrics.density - 4f
    }

    /**
     * The house frame (as in the other Merriment Labs apps): one centered column at most 720dp wide with
     * its 24dp side padding inside, the back button and title in the same column, 16dp sides under 600dp.
     */
    @Test @Config(qualifiers = "w1280dp-h800dp")
    fun onALaptopTheColumnIsCenteredAndHoldsTheTitle() {
        show()
        assertEquals((1280f - 720f) / 2 + 24f, columnStart(), 1f)
        val title = compose.onNode(hasText(str(R.string.settings_title)) and androidx.compose.ui.test.isHeading()).fetchSemanticsNode().boundsInRoot
        val back = compose.onNodeWithContentDescription(str(R.string.detail_back)).fetchSemanticsNode().boundsInRoot
        assertTrue("the title follows the back button in the column", title.left >= back.right && title.left < back.right + 24 * context.resources.displayMetrics.density)
    }

    @Test @Config(qualifiers = "w360dp-h800dp")
    fun onAPhoneTheColumnHas16dpSides() {
        show()
        assertEquals(16f, columnStart(), 1f)
    }

    /**
     * At twice the text size on a 360dp phone, no text in Settings is cut off or runs past the window
     * (as in the other Merriment Labs apps).
     */
    @Test @Config(qualifiers = "w360dp-h640dp")
    fun atTwiceTheTextSizeNothingInSettingsIsCutOff() {
        compose.setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, fontScale = 2f),
            ) {
                RoastbookTheme { SettingsScreen(onBack = {}, vm = rig.vm, readerSection = {}, downloadActive = { downloading }) }
            }
        }
        compose.waitForIdle()
        val width = compose.onRoot().fetchSemanticsNode().size.width
        val cut = mutableListOf<String>()
        // Every text's own box, unclipped by the scroll: inside the window, and clear of every other text.
        val texts = compose.onAllNodes(androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isRoot()), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { node ->
                val text = node.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString() ?: return@mapNotNull null
                text to androidx.compose.ui.geometry.Rect(node.positionInRoot, node.size.let { androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) })
            }
        assertTrue("the whole page was measured: ${texts.size} texts", texts.size > 40)
        texts.forEach { (text, r) -> if (r.left < 0f || r.right > width + 1f) cut += "past the window: $text" }
        texts.forEachIndexed { i, (a, ra) ->
            texts.drop(i + 1).forEach { (b, rb) ->
                val overlap = ra.intersect(rb)
                if (overlap.width > 1f && overlap.height > 1f) cut += "overlap: $a / $b"
            }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun theLicensesRowOpensTheLicensesScreen() {
        show()
        aboutRow(R.string.settings_licenses, R.string.about_licenses_hint, R.string.about_row).performClick()
        assertEquals(1, licenses)
        assertFalse(shadowOf(compose.activity).peekNextStartedActivity() != null)
    }
}
