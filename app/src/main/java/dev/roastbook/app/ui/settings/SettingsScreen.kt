package dev.roastbook.app.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.shape.CircleShape
import dev.roastbook.app.ui.components.focusRing
import dev.roastbook.app.ui.components.initialFocus
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.roastbook.app.R
import dev.roastbook.app.ui.components.BarFocusOrder
import dev.roastbook.app.ui.components.BarMessage
import dev.roastbook.app.ui.components.MessageBar
import dev.roastbook.app.ui.components.NOTIFICATION_PERMISSION
import dev.roastbook.app.ui.components.rememberPermissionAsk
import dev.roastbook.app.update.UpdateCheckResult
import dev.roastbook.app.update.UpdateChecker
import dev.roastbook.app.util.ExternalLinks
import dev.roastbook.app.util.englishPlural

/** Settings: one card per topic (backup, cloud AI, on-device reader, reminders, photos, appearance), then About. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onLicenses: () -> Unit = {},
    onReplayIntro: () -> Unit = {},
    vm: SettingsViewModel = hiltViewModel(),
    // A slot so tests can render the screen without Hilt (the reader section builds its own ViewModel).
    readerSection: @Composable () -> Unit = { LocalReaderSection() },
    // Whether the reader download is running, for the notifications row (a slot for the same reason).
    downloadActive: @Composable () -> Boolean = { readerDownloadActive() },
) {
    val context = LocalContext.current
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    val settings by vm.settings.collectAsState()
    val ui by vm.ui.collectAsState()
    // One record of the notification ask, shared by the row at the top and About's Check weekly.
    val notifAsk = rememberPermissionAsk(NOTIFICATION_PERMISSION)
    val weeklyAsk = rememberWeeklyAsk(notifAsk)
    // The bottom message bar: the update check's answer shows here, never in a toast or a dialog.
    var bar by remember { mutableStateOf<BarMessage?>(null) }
    val barOrder = remember { BarFocusOrder() }
    val update by vm.update.collectAsState()
    val resources = LocalResources.current
    LaunchedEffect(update.answerId) {
        val answer = update.answer ?: return@LaunchedEffect
        bar = updateBarMessage(answer, resources) { url ->
            if (!ExternalLinks.open(context, url.toUri())) bar = BarMessage(resources.getString(R.string.about_no_browser, url))
        }
        vm.updateAnswerShown()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        // The bar sits above the system bars, as wide as the cards' column (720dp less its 24dp sides).
        snackbarHost = {
            MessageBar(bar, onDismiss = { bar = null }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 672.dp), order = barOrder)
        },
    ) { padding ->
        // One centered column, at most 720dp with its side padding inside (24dp, 16dp under 600dp):
        // the bar, the title and the cards share it, so nothing hugs the window's edge on a laptop.
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = if (maxWidth < 600.dp) 16.dp else 24.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = side).padding(top = 16.dp, bottom = 24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(modifier = Modifier.focusRing(CircleShape), onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.detail_back))
                        }
                        Text(
                            stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(start = 8.dp).semantics { heading() },
                        )
                    }
                    val pendingReminder by vm.anyPendingReminder.collectAsState()
                    NotificationsOffRow(
                        NotificationNeeds(
                            reminders = settings.secondLookEnabled || pendingReminder,
                            // Said once: while About's own sentence waits for an answer, it does the asking.
                            updateNotice = settings.weeklyUpdateCheck && !weeklyAsk.showing(settings.weeklyUpdateCheck),
                            download = downloadActive(),
                        ),
                        notifAsk,
                    )
                    BackupCard(vm)
                    CloudCard(vm, settings)
                    readerSection()
                    RemindersCard(vm, settings)
                    PhotosCard(vm, settings)
                    SettingsCard(title = stringResource(R.string.settings_appearance)) {
                        AppearanceSection(settings, onThemeMode = vm::setThemeMode, onHighContrast = vm::setHighContrast)
                    }
                    ReplayIntroCard(onReplayIntro)
                    AboutCard(
                        version, onLicenses, update = update, weeklyCheck = settings.weeklyUpdateCheck,
                        onCheckForUpdates = { vm.checkForUpdates(version) },
                        onWeeklyCheck = vm::setWeeklyUpdateCheck, notifAsk = notifAsk, weeklyAsk = weeklyAsk, barOrder = barOrder,
                    )
                }
            }
        }
    }

    ui.pendingRestore?.let { p ->
        val date = SettingsViewModel.backupMadeAt(p.manifest.createdAt)
        val coffees = englishPlural(R.plurals.coffees, p.manifest.coffees)
        val photos = englishPlural(R.plurals.photos, p.manifest.photos)
        AlertDialog(
            onDismissRequest = { vm.cancelRestore() },
            title = { Text(stringResource(R.string.settings_restore_title)) },
            text = { Text(stringResource(R.string.settings_restore_body, date, coffees, photos)) },
            confirmButton = { TextButton(modifier = Modifier.focusRing(CircleShape), onClick = { vm.confirmRestore() }) { Text(stringResource(R.string.settings_restore_yes)) } },
            dismissButton = { TextButton(modifier = Modifier.initialFocus().focusRing(CircleShape), onClick = { vm.cancelRestore() }) { Text(stringResource(R.string.detail_cancel)) } },
        )
    }
}

/**
 * The message bar's words for an update check's answer. A newer version carries "View release",
 * which hands [openPage] the fixed release address, never one taken from GitHub's answer.
 */
internal fun updateBarMessage(answer: UpdateCheckResult, resources: Resources, openPage: (String) -> Unit): BarMessage = when (answer) {
    is UpdateCheckResult.Available -> BarMessage(
        resources.getString(R.string.update_available, answer.version), resources.getString(R.string.update_view_release),
        onAction = { openPage(UpdateChecker.RELEASES_PAGE) },
    )
    UpdateCheckResult.UpToDate -> BarMessage(resources.getString(R.string.update_latest))
    UpdateCheckResult.NoRelease -> BarMessage(resources.getString(R.string.update_no_release))
    UpdateCheckResult.Offline -> BarMessage(resources.getString(R.string.update_offline))
    UpdateCheckResult.Failed -> BarMessage(resources.getString(R.string.update_failed))
}
