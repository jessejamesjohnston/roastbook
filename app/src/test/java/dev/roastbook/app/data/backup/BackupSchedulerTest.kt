package dev.roastbook.app.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.roastbook.app.testutil.TestGraph
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The daily Tier 1 job: armed only with a folder and the switch on, and what one run does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BackupSchedulerTest {
    private lateinit var g: TestGraph
    private val context: Context get() = g.context
    private lateinit var prefs: BackupPrefs
    private lateinit var backups: BackupManager

    private val factory = object : WorkerFactory() {
        override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
            BackupWorker(appContext, workerParameters, backups, prefs)
    }

    /** A tree no provider serves: the folder the person picked, now unreachable. */
    private val unreachableTree = "content://com.example.nowhere/tree/backups"

    @Before fun setUp() {
        g = TestGraph()
        prefs = BackupPrefs(androidx.datastore.preferences.core.PreferenceDataStoreFactory.create { File(context.filesDir, "backup-${UUID.randomUUID()}.preferences_pb") })
        backups = BackupManager(context, g.db, g.photos, prefs)
    }

    @After fun tearDown() { g.close() }

    private fun dailyWork(): List<WorkInfo> = WorkManager.getInstance(context).getWorkInfosForUniqueWork(BackupScheduler.WORK_NAME).get()

    private fun grant(uri: String) = context.contentResolver.takePersistableUriPermission(
        Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    )

    private fun worker(attempt: Int = 0) = TestListenableWorkerBuilder<BackupWorker>(context).setWorkerFactory(factory).setRunAttemptCount(attempt).build()

    // --- scheduling ---

    @Test fun aFolderWithTheSwitchOnArmsADailyJobThatWaitsForBattery() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        BackupScheduler(context).sync(BackupState(folderUri = unreachableTree, scheduled = true))
        val info = dailyWork().single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(TimeUnit.HOURS.toMillis(24), info.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(TimeUnit.HOURS.toMillis(4), info.periodicityInfo!!.flexIntervalMillis)
        assertTrue(info.constraints.requiresBatteryNotLow())
    }

    @Test fun aFailedRunWaitsHalfAnHourThenAnHour() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        BackupScheduler(context).sync(BackupState(folderUri = unreachableTree, scheduled = true))
        val spec = androidx.work.impl.WorkManagerImpl.getInstance(context).workDatabase.workSpecDao().getWorkSpec(dailyWork().single().id.toString())!!
        assertEquals(androidx.work.BackoffPolicy.EXPONENTIAL, spec.backoffPolicy)
        assertEquals(TimeUnit.MINUTES.toMillis(30), spec.backoffDelayDuration)
    }

    @Test fun syncingAgainKeepsTheArmedJob() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val scheduler = BackupScheduler(context)
        scheduler.sync(BackupState(folderUri = unreachableTree, scheduled = true))
        val first = dailyWork().single().id
        scheduler.sync(BackupState(folderUri = unreachableTree, scheduled = true))
        assertEquals("the day's slot is not reset by every app start", first, dailyWork().single().id)
    }

    @Test fun switchingOffOrClearingTheFolderCancelsTheJob() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val scheduler = BackupScheduler(context)
        scheduler.sync(BackupState(folderUri = unreachableTree, scheduled = true))
        scheduler.sync(BackupState(folderUri = unreachableTree, scheduled = false))
        assertEquals(WorkInfo.State.CANCELLED, dailyWork().single().state)

        scheduler.sync(BackupState(folderUri = unreachableTree, scheduled = true))
        scheduler.sync(BackupState(folderUri = null, scheduled = true))
        assertTrue(dailyWork().all { it.state == WorkInfo.State.CANCELLED })
    }

    // --- one run ---

    @Test fun aRunWithNoFolderDoesNothing() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertNull(prefs.current().lastError)
        assertNull(prefs.current().lastBackupAt)
    }

    /** A picked folder a provider serves over a plain directory, granted as the picker would. */
    private fun usableFolder(): String {
        val tree = DirectoryDocumentsProvider.install(File(context.cacheDir, "picked-${UUID.randomUUID()}")).toString()
        runBlocking { prefs.setFolder(tree) }
        grant(tree)
        return tree
    }

    private fun assertBackupsOff(why: BackupOff) = runBlocking {
        val s = prefs.current()
        assertNull("the folder is forgotten", s.folderUri)
        assertFalse("daily backup is off", s.scheduled)
        assertEquals(why, s.off)
        assertNull(s.lastError)
    }

    @Test fun aRunAfterTheFolderGrantWasRevokedTurnsBackupsOff() = runBlocking {
        prefs.setFolder(unreachableTree)
        assertEquals(ListenableWorker.Result.failure(), worker().doWork())
        assertBackupsOff(BackupOff.FOLDER_GONE)
    }

    private fun assertKeptForTheNextTry(what: String, folder: String) = runBlocking {
        val s = prefs.current()
        assertEquals("$what: the folder is kept", folder, s.folderUri)
        assertTrue("$what: daily backup stays on", s.scheduled)
        assertNull(what, s.off)
        assertTrue("$what: the failure is recorded", s.lastError != null)
    }

    @Test fun whateverPassesKeepsTheFolderHoweverOftenItFailsAndTheNextRunBacksUp() = runBlocking {
        for (trouble in DirectoryDocumentsProvider.Trouble.entries) {
            val tree = usableFolder()
            DirectoryDocumentsProvider.trouble = trouble
            repeat(10) { day ->
                assertEquals("$trouble, day $day", ListenableWorker.Result.retry(), worker(attempt = 0).doWork())
                assertEquals("$trouble, day $day", ListenableWorker.Result.retry(), worker(attempt = 1).doWork())
                assertEquals("$trouble, day $day", ListenableWorker.Result.failure(), worker(attempt = 2).doWork())
            }
            assertKeptForTheNextTry("$trouble", tree)

            DirectoryDocumentsProvider.trouble = null
            assertEquals("$trouble, over", ListenableWorker.Result.success(), worker().doWork())
            assertNull("$trouble, over", prefs.current().lastError)
        }
    }

    @Test fun aFinishedBackupThatDoesNotShowItsNameYetIsNotDeleted() = runBlocking {
        usableFolder()
        DirectoryDocumentsProvider.trouble = DirectoryDocumentsProvider.Trouble.SLOW_TO_SHOW
        assertEquals(ListenableWorker.Result.retry(), worker().doWork())
        assertNull("not counted as a backup until it shows", prefs.current().lastBackupAt)
        val zip = DirectoryDocumentsProvider.dir.listFiles()!!.single()
        assertTrue(zip.name, BackupManager.OUR_ZIP.matches(zip.name))
        assertTrue("complete", backups.inspect { zip.inputStream() }.manifest.files.isNotEmpty())
    }

    @Test fun aStorageAppThatIsMissingForAMomentKeepsTheFolder() = runBlocking {
        prefs.setFolder(unreachableTree)
        grant(unreachableTree)
        assertEquals(ListenableWorker.Result.retry(), worker().doWork())
        assertKeptForTheNextTry("no provider", unreachableTree)
    }

    @Test fun aCloudFolderThatIsNotFoundIsKept() = runBlocking {
        // Deleted, or not synced back yet: the storage app gives the same answer.
        val tree = usableFolder()
        DirectoryDocumentsProvider.dir.deleteRecursively()
        assertEquals(ListenableWorker.Result.retry(), worker().doWork())
        assertKeptForTheNextTry("not found", tree)
    }

    @Test fun aRunWhoseFileNameIsRefusedTurnsBackupsOffWithoutRetrying() = runBlocking {
        usableFolder()
        DirectoryDocumentsProvider.refuseRename = true
        assertEquals(ListenableWorker.Result.failure(), worker(attempt = 0).doWork())
        assertBackupsOff(BackupOff.FOLDER_REFUSED)
    }

    @Test fun aSuccessfulBackupClearsWhatFailedOnesLeftBehindButNoneFromToday() = runBlocking {
        usableFolder()
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        val dir = DirectoryDocumentsProvider.dir
        val old = listOf("roastbook-20200101-000000.zip.tmp", "roastbook-20200101-000000-2.zip.tmp", "roastbook-20200102-000000.zip.tmp.bin")
        val kept = listOf(
            "roastbook-$stamp-9.zip.tmp", "roastbook-20200101-000000.zip", "notes.zip.tmp",
            "roastbook-20200101-000000.zip.tmp - keep.zip", "roastbook-20200101-000000.zip.tmp notes.txt", "my roastbook-20200101-000000.zip.tmp",
        )
        (old + kept).forEach { File(dir, it).writeText("x") }
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        val left = dir.list()!!.toSet()
        assertEquals(emptySet<String>(), left intersect old.toSet())
        assertEquals(kept.toSet(), left intersect kept.toSet())
    }
}
