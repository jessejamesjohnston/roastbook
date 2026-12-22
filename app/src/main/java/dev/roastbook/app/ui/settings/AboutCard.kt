package dev.roastbook.app.ui.settings

import dev.roastbook.app.ui.components.focusRing
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.roastbook.app.R
import dev.roastbook.app.util.ExternalLinks
import dev.roastbook.app.ui.components.BarFocusOrder
import dev.roastbook.app.ui.components.NOTIFICATION_PERMISSION
import dev.roastbook.app.ui.components.NotificationReason
import dev.roastbook.app.ui.components.PermissionAsk
import dev.roastbook.app.ui.components.PermissionAskState
import dev.roastbook.app.ui.components.PermissionAsks
import dev.roastbook.app.ui.components.rememberPermissionAsk
import dev.roastbook.app.ui.theme.RowTitleStyle

/**
 * The About card and the copyright line under it. Its rows are the ones every Merriment Labs app
 * has, in this order: the app and its version, the maker, source code, privacy, open-source notices,
 * the license, the update check, help and contact. A page opens the way [ExternalLinks] decides (an
 * in-app browser tab, or the browser on a laptop) and contact starts an email; when nothing on the
 * device can open one, an inline line says so.
 */
@Composable
internal fun AboutCard(
    version: String,
    onLicenses: () -> Unit,
    update: UpdateUi = UpdateUi(),
    weeklyCheck: Boolean = false,
    onCheckForUpdates: () -> Unit = {},
    onWeeklyCheck: (Boolean) -> Unit = {},
    // The message bar's place in the Tab order, right after the updates row.
    barOrder: BarFocusOrder? = null,
    // Shared with Settings' notifications row, so a Not now here shows there at once.
    notifAsk: PermissionAskState = rememberPermissionAsk(NOTIFICATION_PERMISSION),
    // Shared with the same row, which leaves the update notice to the sentence while it waits here.
    weeklyAsk: WeeklyAskState = rememberWeeklyAsk(notifAsk),
) {
    val context = LocalContext.current
    // An inline line under a row when nothing on the device can open its page or email.
    // (string, its argument): kept as ids so the line follows a language or configuration change.
    var aboutMessage by remember { mutableStateOf<Pair<Int, String>?>(null) }
    fun openPage(url: String) {
        aboutMessage = null
        val opened = ExternalLinks.open(context, url.toUri())
        if (!opened) aboutMessage = R.string.about_no_browser to url
    }
    // Turning on the weekly check asks for the notification permission it needs to tell anyone
    // anything (Android 13+), unless Android would no longer show its question. The switch turns on
    // whatever the answer.
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> notifAsk.answered(granted) }
    fun setWeekly(on: Boolean) {
        onWeeklyCheck(on)
        weeklyAsk.switched(on)
    }

    RowsCard(title = stringResource(R.string.settings_about)) {
        AboutHeader(stringResource(R.string.settings_version, version), stringResource(R.string.app_subtitle))
        RowDivider()
        val makerUrl = stringResource(R.string.about_maker_url)
        AboutRow(Icons.Outlined.Person, stringResource(R.string.about_maker), stringResource(R.string.about_maker_hint),
            AboutRowKind.BROWSER) { openPage(makerUrl) }
        RowDivider()
        val sourceUrl = stringResource(R.string.about_source_url)
        AboutRow(Icons.Outlined.Code, stringResource(R.string.about_source), stringResource(R.string.about_source_hint),
            AboutRowKind.BROWSER) { openPage(sourceUrl) }
        RowDivider()
        // The policy is one tap away inside the app, not only on the website.
        val privacyUrl = stringResource(R.string.privacy_policy_url)
        AboutRow(Icons.Outlined.Shield, stringResource(R.string.settings_privacy_policy), stringResource(R.string.about_privacy_hint),
            AboutRowKind.BROWSER) { openPage(privacyUrl) }
        RowDivider()
        AboutRow(Icons.Outlined.Description, stringResource(R.string.settings_licenses), stringResource(R.string.about_licenses_hint),
            AboutRowKind.IN_APP, onLicenses)
        RowDivider()
        val licenseUrl = stringResource(R.string.about_license_url)
        AboutRow(Icons.Outlined.Gavel, stringResource(R.string.about_license), stringResource(R.string.about_license_hint),
            AboutRowKind.BROWSER) { openPage(licenseUrl) }
        RowDivider()
        // One row, two targets: the row checks now, the switch at its end checks weekly; the answer goes to the message bar.
        TwoTargetSwitchRow(
            icon = Icons.Outlined.SystemUpdate,
            title = stringResource(R.string.update_check),
            subtitle = stringResource(
                when {
                    update.checking -> R.string.update_checking
                    weeklyCheck -> R.string.update_idle_on
                    else -> R.string.update_idle_off
                },
            ),
            // A second press while a check runs does nothing.
            onClick = { if (!update.checking) onCheckForUpdates() },
            checked = weeklyCheck,
            onCheckedChange = ::setWeekly,
            switchLabel = stringResource(R.string.update_weekly),
            barOrder = barOrder,
        )
        if (weeklyAsk.showing(weeklyCheck)) {
            WeeklyAsk(
                onNotNow = { weeklyAsk.answered(); notifAsk.decline(NotificationReason.UPDATE) },
                onContinue = {
                    weeklyAsk.answered()
                    notifAsk.markAsked()
                    notifPermission.launch(NOTIFICATION_PERMISSION)
                },
            )
        }
        RowDivider()
        val supportUrl = stringResource(R.string.support_url)
        AboutRow(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(R.string.about_help), stringResource(R.string.about_help_hint),
            AboutRowKind.BROWSER) { openPage(supportUrl) }
        RowDivider()
        val address = stringResource(R.string.about_contact_address)
        val subject = stringResource(R.string.settings_version, version)
        AboutRow(Icons.Outlined.Email, stringResource(R.string.about_contact), address, AboutRowKind.EMAIL) {
            aboutMessage = null
            if (!ExternalLinks.email(context, address, subject)) aboutMessage = R.string.about_contact_no_app to ""
        }
        aboutMessage?.let { (res, arg) ->
            Text(
                stringResource(res, arg), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    // Below the card, outside it, like every Merriment Labs app; TalkBack reads it after the last row.
    Text(
        stringResource(R.string.settings_copyright), style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp),
    )
}

/**
 * Getting started: the intro again. Its own section above About, so the About block keeps the
 * family's fixed rows and order.
 */
@Composable
internal fun ReplayIntroCard(onReplayIntro: () -> Unit) {
    RowsCard(title = stringResource(R.string.settings_getting_started)) {
        AboutRow(Icons.Outlined.School, stringResource(R.string.settings_replay_intro), stringResource(R.string.settings_replay_intro_hint),
            AboutRowKind.IN_APP, onReplayIntro)
    }
}

/**
 * Check weekly's sentence, shown under the row before Android's own question, so the reason is read
 * before the system asks.
 *
 * Turning the switch on shows it while Android would still ask, as often as the switch is turned on.
 * Left unanswered (the person went away from Settings), it shows again on every visit while the switch
 * is on and Android would still ask; Not now or Continue answers it, and after Not now it waits for the
 * switch to be turned on again. A switch carried over on from an earlier version shows it while Android
 * has never asked.
 */
internal class WeeklyAskState(private val context: Context, private val ask: PermissionAskState, answeredHere: MutableState<Boolean>) {
    private var answeredHere by answeredHere
    private var pending by mutableStateOf(PermissionAsks.pending(context, NotificationReason.UPDATE))

    /** Whether the sentence is on the page, waiting for an answer. */
    fun showing(weeklyCheck: Boolean): Boolean {
        val askable = Build.VERSION.SDK_INT >= 33 && (ask.value == PermissionAsk.FIRST_ASK || ask.value == PermissionAsk.ASK_AGAIN)
        val carriedOver = ask.value == PermissionAsk.FIRST_ASK && !ask.declined && !ask.declined(NotificationReason.UPDATE)
        return weeklyCheck && askable && !answeredHere && (pending || carriedOver)
    }

    fun switched(on: Boolean) {
        keepPending(on)
        answeredHere = false
        if (on) ask.refresh()
    }

    fun answered() {
        answeredHere = true
        keepPending(false)
    }

    private fun keepPending(on: Boolean) { pending = on; PermissionAsks.setPending(context, NotificationReason.UPDATE, on) }
}

@Composable
internal fun rememberWeeklyAsk(notifAsk: PermissionAskState): WeeklyAskState {
    val context = LocalContext.current
    val answeredHere = rememberSaveable { mutableStateOf(false) }
    return remember(context, notifAsk) { WeeklyAskState(context, notifAsk, answeredHere) }
}

/** The sentence before Android's notification question, with Not now and Continue at its end. */
@Composable
private fun WeeklyAsk(onNotNow: () -> Unit, onContinue: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, bottom = 8.dp)) {
        Text(stringResource(R.string.update_ask), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = onNotNow, modifier = Modifier.focusRing(CircleShape)) { Text(stringResource(R.string.permission_not_now)) }
            Button(onClick = onContinue, modifier = Modifier.focusRing(CircleShape, onFill = true)) { Text(stringResource(R.string.permission_continue)) }
        }
    }
}

/** A section whose card is made of tappable rows that run edge to edge (the ripple fills the row). */
@Composable
private fun RowsCard(title: String, content: @Composable () -> Unit) {
    SectionLabel(title)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
        content()
    }
}

private enum class AboutRowKind { BROWSER, EMAIL, IN_APP }

/**
 * An About row: a leading outline icon, title and subtitle, and a trailing sign of where it goes
 * (an arrow out of the app for a web page or an email, a chevron for a screen inside the app).
 * TalkBack reads "title, subtitle, opens in browser" (or "opens email"), or "title, subtitle,
 * button" for a screen inside the app.
 */
@Composable
private fun AboutRow(icon: ImageVector, title: String, subtitle: String, kind: AboutRowKind, onClick: () -> Unit) {
    // A subtitle that is a sentence ends in a period; drop it so the spoken list doesn't read ".,".
    val spoken = subtitle.removeSuffix(".")
    val description = when (kind) {
        AboutRowKind.BROWSER -> stringResource(R.string.about_opens_browser, title, spoken)
        AboutRowKind.EMAIL -> stringResource(R.string.about_opens_email, title, spoken)
        AboutRowKind.IN_APP -> stringResource(R.string.about_row, title, spoken)
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .focusRing().clickable(role = if (kind == AboutRowKind.IN_APP) Role.Button else null, onClick = onClick)
            // The children's own text is replaced by one description; click and role stay on the row.
            .clearAndSetSemantics { contentDescription = description }
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = muted, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = RowTitleStyle, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        Spacer(Modifier.width(8.dp))
        when (kind) {
            AboutRowKind.IN_APP ->
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = muted, modifier = Modifier.size(24.dp))
            // At the row's 8dp end padding; the updates switch sits further in so their drawn edges meet.
            AboutRowKind.BROWSER, AboutRowKind.EMAIL ->
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = muted, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun RowDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** The app icon, then "Roastbook <version>" and the one-line description. */
@Composable
private fun AboutHeader(title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(colorResource(R.color.ic_launcher_background))) {
            // The launcher shows the middle 72 of the foreground's 108 units; scaling by 1.5 shows the same.
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = 1.5f, scaleY = 1.5f))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(title, style = RowTitleStyle)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
