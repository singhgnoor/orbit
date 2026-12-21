package com.gurnoor.orbit.backup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.gurnoor.orbit.R
import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.ui.components.ButtonStyle
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitSheet
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.components.SectionHeader
import com.gurnoor.orbit.ui.screens.settings.GroupDivider
import com.gurnoor.orbit.ui.screens.settings.SettingsGroup
import com.gurnoor.orbit.ui.screens.settings.SettingsRow
import com.gurnoor.orbit.ui.theme.OrbitTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** "today", "yesterday", "Sunday" within a week, else "12 Dec". */
fun backupWhen(ctx: Context, at: Instant, today: LocalDate = LocalDate.now()): String {
    val d = at.atZone(ZoneId.systemDefault()).toLocalDate()
    val days = ChronoUnit.DAYS.between(d, today)
    return when {
        days <= 0 -> ctx.getString(R.string.backup_today)
        days == 1L -> ctx.getString(R.string.backup_yesterday)
        days < 7 -> d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.UK)
        else -> d.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
    }
}

/** Settings → Backup. */
@Composable
fun BackupSettings(c: AppContainer) {
    val ctx = LocalContext.current
    val st by c.backup.state.collectAsState(initial = null)
    val s = st ?: return
    val scope = rememberCoroutineScope()
    var setup by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val folderPicker = rememberFolderPicker(c) { ok -> line = if (ok) null else ctx.getString(R.string.backup_cloud_refused) }

    SectionHeader(stringResource(R.string.backup_header))
    Spacer(Modifier.height(OrbitTheme.spacing.xs))
    SettingsGroup {
        if (!s.setUp) {
            SettingsRow(
                stringResource(R.string.backup_set_up), caption = stringResource(R.string.backup_set_up_caption),
                icon = OrbitIcons.Lock, onClick = { setup = true },
            )
        } else {
            SettingsRow(
                s.lastBackupAt?.let { stringResource(R.string.backup_last, backupWhen(ctx, it)) } ?: stringResource(R.string.backup_last_none),
                caption = stringResource(R.string.backup_caption), icon = OrbitIcons.Lock,
            )
            GroupDivider()
            SettingsRow(
                if (working) stringResource(R.string.backup_working) else stringResource(R.string.backup_now),
                icon = OrbitIcons.Check,
                onClick = {
                    if (working) return@SettingsRow
                    working = true; line = null
                    scope.launch {
                        line = when (c.backup.backUpNow()) {
                            is BackupManager.Result.Done -> ctx.getString(R.string.backup_done)
                            BackupManager.Result.FolderGone -> ctx.getString(R.string.backup_folder_gone)
                            BackupManager.Result.NotSetUp -> null
                            is BackupManager.Result.Failed -> ctx.getString(R.string.backup_failed)
                        }
                        working = false
                    }
                },
            )
            GroupDivider()
            SettingsRow(stringResource(R.string.backup_change_folder), caption = s.folder?.let { folderLabel(it) }, icon = OrbitIcons.Sliders, onClick = { folderPicker() })
        }
        GroupDivider()
        SettingsRow(stringResource(R.string.backup_restore), icon = OrbitIcons.Undo, onClick = { restore = true })
    }
    line?.let {
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(it, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
    }
    if (setup) BackupSetupSheet(c, onDismiss = { setup = false }, onDone = { setup = false; line = ctx.getString(R.string.backup_done) })
    if (restore) RestoreSheet(c, onDismiss = { restore = false })
}

/** "Documents/Orbit" from a tree URI like primary:Documents/Orbit. */
fun folderLabel(tree: Uri): String = runCatching {
    DocumentsContract.getTreeDocumentId(tree).substringAfter(':').ifBlank { "/" }
}.getOrDefault(tree.toString())

/** Opens the system folder picker at Documents; refuses anything but the phone's own storage. */
@Composable
private fun rememberFolderPicker(c: AppContainer, onResult: (Boolean) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!c.backup.isOnDevice(uri)) { onResult(false); return@rememberLauncherForActivityResult }
        scope.launch { c.backup.setFolder(uri); onResult(true) }
    }
    return { launcher.launch(BackupManager.SUGGESTED_FOLDER) }
}

@Composable
private fun BackupSetupSheet(c: AppContainer, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!c.backup.isOnDevice(uri)) { hint = ctx.getString(R.string.backup_cloud_refused); return@rememberLauncherForActivityResult }
        busy = true; hint = ctx.getString(R.string.backup_deriving)
        scope.launch {
            c.backup.setFolder(uri)
            c.backup.setPassphrase(pass.toCharArray())
            pass = ""; again = ""
            val r = c.backup.backUpNow()
            busy = false
            if (r is BackupManager.Result.Done) onDone() else hint = ctx.getString(R.string.backup_failed)
        }
    }
    OrbitSheet(onDismiss = { if (!busy) onDismiss() }) {
        Kicker(stringResource(R.string.backup_setup_kicker))
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(stringResource(R.string.backup_setup_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(stringResource(R.string.backup_setup_body), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        OrbitTextField(pass, { pass = it; hint = null }, stringResource(R.string.backup_pass_hint), visualTransformation = PasswordVisualTransformation(), secret = true, focusBorder = true)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        OrbitTextField(again, { again = it; hint = null }, stringResource(R.string.backup_pass_again), visualTransformation = PasswordVisualTransformation(), secret = true, focusBorder = true)
        Spacer(Modifier.height(OrbitTheme.spacing.sm))
        Text(stringResource(R.string.backup_pass_warning), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.xs))
        Text(stringResource(R.string.backup_folder_tip), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
        hint?.let {
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Text(it, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textPowder)
        }
        Spacer(Modifier.height(OrbitTheme.spacing.lg))
        OrbitButton(
            stringResource(R.string.backup_pick_folder),
            onClick = {
                when {
                    busy -> Unit
                    pass.length < 8 -> hint = ctx.getString(R.string.backup_pass_short)
                    pass != again -> hint = ctx.getString(R.string.backup_pass_mismatch)
                    else -> launcher.launch(BackupManager.SUGGESTED_FOLDER)
                }
            },
            modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, enabled = !busy,
        )
        Spacer(Modifier.height(OrbitTheme.spacing.md))
    }
}

/** Restore, from Settings or onboarding. Pick a file, passphrase if needed, confirm once, restart. */
@Composable
fun RestoreSheet(c: AppContainer, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<Uri?>(null) }
    var pass by remember { mutableStateOf("") }
    var needPass by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf<BackupManager.Opened.Ready?>(null) }
    val inFolder by androidx.compose.runtime.produceState(emptyList<BackupManager.Child>()) { value = c.backup.backupsInFolder() }

    fun tryOpen(uri: Uri, passphrase: CharArray?) {
        busy = true; line = ctx.getString(R.string.restore_opening)
        scope.launch {
            val r = c.backup.open(uri, passphrase)
            busy = false; line = null
            when (r) {
                is BackupManager.Opened.Ready -> { ready = r; needPass = false; pass = "" }
                BackupManager.Opened.NeedsPassphrase -> needPass = true
                BackupManager.Opened.WrongPassphrase -> { needPass = true; line = ctx.getString(R.string.restore_wrong) }
                BackupManager.Opened.Damaged -> line = ctx.getString(R.string.restore_damaged)
                BackupManager.Opened.NotABackup -> line = ctx.getString(R.string.restore_not_backup)
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { file = uri; ready?.let(c.backup::discard); ready = null; tryOpen(uri, null) }
    }

    OrbitSheet(onDismiss = { if (!busy) { ready?.let(c.backup::discard); onDismiss() } }) {
        Kicker(stringResource(R.string.restore_kicker))
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
        Text(stringResource(R.string.restore_title), style = OrbitTheme.type.titleMd, color = OrbitTheme.colors.textPrimary)
        Spacer(Modifier.height(OrbitTheme.spacing.md))
        val r = ready
        if (r == null) {
            if (inFolder.isNotEmpty() && file == null) {
                Text(stringResource(R.string.restore_from_folder), style = OrbitTheme.type.caption, color = OrbitTheme.colors.textSecondary)
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                SettingsGroup {
                    inFolder.take(5).forEachIndexed { i, ch ->
                        if (i > 0) GroupDivider()
                        SettingsRow(ch.name, mono = false, onClick = { file = ch.uri; tryOpen(ch.uri, null) })
                    }
                }
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
            }
            OrbitButton(stringResource(R.string.restore_pick), onClick = { if (!busy) picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
            if (needPass && file != null) {
                Spacer(Modifier.height(OrbitTheme.spacing.md))
                Text(stringResource(R.string.restore_pass_body), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                OrbitTextField(pass, { pass = it }, stringResource(R.string.backup_pass_hint), visualTransformation = PasswordVisualTransformation(), secret = true, focusBorder = true,
                    onDone = { file?.let { if (pass.isNotEmpty() && !busy) tryOpen(it, pass.toCharArray()) } })
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                OrbitButton(stringResource(R.string.restore_open), onClick = { file?.let { if (pass.isNotEmpty() && !busy) tryOpen(it, pass.toCharArray()) } },
                    modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, enabled = !busy)
            }
        } else {
            Text(
                r.createdAt?.let { stringResource(R.string.restore_ready, backupWhen(ctx, it) + " · " + it.atZone(ZoneId.systemDefault()).toLocalTime().withNano(0).withSecond(0)) }
                    ?: stringResource(R.string.restore_ready_undated),
                style = OrbitTheme.type.bodyStrong, color = OrbitTheme.colors.textPrimary,
            )
            if (r.hasLocalData) {
                Spacer(Modifier.height(OrbitTheme.spacing.xs))
                Text(stringResource(R.string.restore_replace_q), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
            Spacer(Modifier.height(OrbitTheme.spacing.md))
            OrbitButton(
                stringResource(if (r.hasLocalData) R.string.restore_confirm else R.string.restore_confirm_fresh),
                onClick = {
                    if (busy) return@OrbitButton
                    busy = true; line = ctx.getString(R.string.restore_restarting)
                    scope.launch {
                        if (c.backup.restore(r)) BackupManager.restartApp(ctx.findActivity() ?: ctx)
                        else { busy = false; line = ctx.getString(R.string.restore_safety_failed) }
                    }
                },
                modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, enabled = !busy,
            )
            CalmLink(stringResource(R.string.restore_not_now), { c.backup.discard(r); ready = null; onDismiss() }, Modifier.fillMaxWidth())
        }
        line?.let {
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Column { Text(it, style = OrbitTheme.type.caption, color = OrbitTheme.colors.textPowder) }
        }
        Spacer(Modifier.height(OrbitTheme.spacing.md))
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

