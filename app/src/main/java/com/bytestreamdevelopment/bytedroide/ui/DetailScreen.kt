package com.bytestreamdevelopment.bytedroide.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import com.bytestreamdevelopment.bytedroide.install.ApkShare
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bytestreamdevelopment.bytedroide.data.AppEntry
import com.bytestreamdevelopment.bytedroide.data.BetaMode
import com.bytestreamdevelopment.bytedroide.data.InstallState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(entry: AppEntry?, task: Task?, state: UiState, vm: StoreViewModel, snackbar: SnackbarHostState) {
    var shareOpen by rememberSaveable { mutableStateOf(false) }
    if (shareOpen && entry != null) ShareDialog(entry, vm) { shareOpen = false }
    Scaffold(
        topBar = {
            BackTopBar(entry?.app?.name ?: "", onBack = { vm.back() }) {
                if (entry != null) {
                    IconButton(onClick = { shareOpen = true }) { Icon(Icons.Default.Share, "Teilen") }
                }
                if (entry?.app?.canManage == true && state.user?.isDeveloper == true) {
                    IconButton(onClick = { vm.navigate(Screen.DevApp(entry.app.fullName)) }) {
                        Icon(Icons.Default.Create, "App verwalten")
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (entry == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (state.loadedOnce) "App nicht (mehr) im Katalog" else "Lädt …")
            }
            return@Scaffold
        }
        val app = entry.app
        val context = LocalContext.current
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(entry, 76.dp)
                Spacer(Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.name, style = MaterialTheme.typography.headlineSmall)
                    Text(app.owner, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    val sub = listOfNotNull(
                        app.category.ifBlank { null },
                        if (app.beta.available) "Beta verfügbar" else null,
                    ).joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Text(sub, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { AppBadges(app) }
                }
            }

            // Kennzahlen wie im Play Store: Bewertung | Downloads | Größe | Preis
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val stats = listOf(
                    (if (app.ratingCount > 0) "%.1f ★".format(app.ratingAverage) else "–") to
                        (if (app.ratingCount > 0) "${app.ratingCount} Bewertung${if (app.ratingCount != 1) "en" else ""}"
                        else "Keine Bewertungen"),
                    app.downloadsLabel.ifBlank { "Neu" } to "Downloads",
                    Formatter.formatShortFileSize(context, app.release.apk.size) to "Größe",
                    (if (app.isPaid) app.price else if (app.access == com.bytestreamdevelopment.bytedroide.data.Access.Code) "🔒 Code" else "Kostenlos") to "Preis",
                )
                stats.forEachIndexed { i, (value, label) ->
                    if (i > 0) VerticalDivider(Modifier.height(28.dp))
                    Column(
                        Modifier.padding(horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(value, style = MaterialTheme.typography.titleSmall)
                        Text(label, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(statusText(entry, task), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionButton(entry, task, vm, Modifier.weight(1f))
                if (entry.state is InstallState.UpdateAvailable && task == null && app.unlocked) {
                    OutlinedButton(onClick = { vm.open(entry) }, modifier = Modifier.weight(1f)) { Text("Öffnen") }
                }
                if (entry.state !is InstallState.NotInstalled && task == null) {
                    OutlinedButton(onClick = { vm.uninstall(entry) }, modifier = Modifier.weight(1f)) {
                        Text("Deinstallieren")
                    }
                }
            }
            if (!app.unlocked && app.isPaid) {
                TextButton(onClick = { vm.requestRedeem(app.fullName) }) { Text("Ich habe einen Gutschein-Code") }
            }

            ScreenshotGallery(app.screenshots)

            if (app.description.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Über diese App", style = MaterialTheme.typography.titleLarge)
                    Text(app.description, style = MaterialTheme.typography.bodyMedium)
                }
            }

            BetaCard(entry, state, vm)

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoRow(if (app.isBetaRelease) "Beta-Version" else "Neueste Version", version(app.release.tag))
                    InfoRow("Veröffentlicht", formatDate(app.release.publishedAt))
                    InfoRow("Größe", Formatter.formatShortFileSize(context, app.release.apk.size))
                    InfoRow("Entwickler", app.owner)
                    if (app.isPaid) InfoRow("Preis", app.price)
                    when (val s = entry.state) {
                        is InstallState.UpToDate -> InfoRow("Installiert", s.installedVersion)
                        is InstallState.UpdateAvailable -> InfoRow("Installiert", s.installedVersion)
                        InstallState.NotInstalled -> Unit
                    }
                    entry.packageName?.let { InfoRow("Paket", it) }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Neuigkeiten – ${app.release.name}", style = MaterialTheme.typography.titleMedium)
                HorizontalDivider()
                Text(
                    app.release.notes.ifBlank { "Keine Release-Notizen." },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            ReviewsSection(app, state, vm)

            if (!app.canManage) ContactCard(entry, state, vm)

            FlowRow {
                if (app.homepage.isNotBlank()) TextButton(onClick = { vm.openUrl(app.homepage) }) { Text("Webseite") }
                if (app.htmlUrl.isNotBlank() && app.htmlUrl != app.homepage) {
                    TextButton(onClick = { vm.openUrl(app.htmlUrl) }) { Text("Quellcode") }
                }
                if (app.release.htmlUrl.isNotBlank()) {
                    TextButton(onClick = { vm.openUrl(app.release.htmlUrl) }) { Text("Release im Browser") }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BetaCard(entry: AppEntry, state: UiState, vm: StoreViewModel) {
    val app = entry.app
    val beta = app.beta
    if (beta.mode == BetaMode.Off || (!beta.available && !beta.joined)) return
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("🧪 Beta-Programm", style = MaterialTheme.typography.titleMedium)
            if (beta.joined) {
                Text(
                    "Du bist Beta-Tester und bekommst Vorabversionen" +
                        (if (beta.version.isNotBlank()) " (aktuell ${version(beta.version)})" else "") +
                        ". Sie können Fehler enthalten.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = { vm.setBeta(app, false) }, enabled = !state.busy) { Text("Beta verlassen") }
                Hint("Nach dem Verlassen bekommst du wieder die stabile Version, sobald sie neuer ist.")
            } else if (beta.mode == BetaMode.Open) {
                Text(
                    "Teste neue Funktionen vor allen anderen" +
                        (if (beta.version.isNotBlank()) " – aktuell Version ${version(beta.version)}" else "") + ".",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = { vm.setBeta(app, true) }, enabled = !state.busy) { Text("Beta-Tester werden") }
            } else {
                Text("Das Beta-Programm ist nur auf Einladung des Entwicklers.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactCard(entry: AppEntry, state: UiState, vm: StoreViewModel) {
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    val open = { k: String ->
        if (state.user == null) {
            vm.toast("Zum Schreiben bitte anmelden")
            vm.navigate(Screen.Account)
        } else {
            kind = k
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Fehler gefunden oder Feedback?", style = MaterialTheme.typography.titleMedium)
            Hint("Schreib dem Entwickler direkt – er bekommt eine Benachrichtigung und kann dir antworten.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { open("bug") }) { Text("🐞 Fehler melden") }
                OutlinedButton(onClick = { open("feedback") }) { Text("💡 Feedback") }
                OutlinedButton(onClick = { open("question") }) { Text("❓ Frage") }
            }
        }
    }
    kind?.let { k -> ContactDeveloperDialog(entry, k, vm) { kind = null } }
}

@Composable
private fun ShareDialog(entry: AppEntry, vm: StoreViewModel, onDismiss: () -> Unit) {
    val app = entry.app
    val apk = ApkShare.canShareApk(app)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${app.name} teilen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (apk) {
                    Text(
                        "Per Quick Share, Bluetooth oder Messenger an Personen in der Nähe senden – " +
                            "auch ohne Internet beim Empfänger." +
                            if (entry.state is InstallState.NotInstalled) "" else " Es wird deine installierte Version geteilt.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { onDismiss(); vm.shareApk(entry) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("App-Datei teilen (Quick Share)")
                    }
                } else {
                    Text(
                        if (app.isPaid) "Kauf-Apps können nur als Link geteilt werden." else
                            "Diese App braucht einen Freischalt-Code und kann nur als Link geteilt werden.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                OutlinedButton(onClick = { onDismiss(); vm.shareLink(app) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Link teilen")
                }
                if (apk) {
                    Hint("Der Empfänger muss die Installation aus unbekannten Quellen erlauben. Updates bekommt er, " +
                        "wenn er ByteDroide installiert.")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}
