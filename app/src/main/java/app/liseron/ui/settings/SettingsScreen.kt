package app.liseron.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Download
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.liseron.data.StorageAccess
import app.liseron.AppContainer
import app.liseron.persistFolderAccess
import app.liseron.data.AppTheme
import app.liseron.ui.reader.SwitchRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val s by container.settings.app.collectAsState()
    val update = container.settings::updateApp
    val scan by container.library.scan.collectAsState()

    // All files access is granted in Android's own settings screen: re-check whenever we come back.
    var allFiles by remember { mutableStateOf(StorageAccess.isGranted(context)) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) allFiles = StorageAccess.isGranted(context) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allFiles = StorageAccess.isGranted(context)
    }
    val downloadsFolder = remember { Uri.fromFile(StorageAccess.downloads).toString() }
    var confirmOrganize by remember { mutableStateOf(false) }

    val pickOrganizeFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.persistFolderAccess(uri)
        // The destination is analysed too, so the moved books stay in sync with the library.
        update { it.copy(organizeFolder = uri.toString(), folders = (it.folders + uri.toString()).distinct()) }
    }

    val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.persistFolderAccess(uri)
        update { it.copy(folders = (it.folders + uri.toString()).distinct()) }
        container.scan(listOf(uri.toString()))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Paramètres") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Header("Apparence")
            Row {
                AppTheme.entries.forEach { t ->
                    FilterChip(selected = s.appTheme == t, onClick = { update { it.copy(appTheme = t) } }, label = { Text(t.label) },
                        modifier = Modifier.padding(end = 8.dp))
                }
            }
            SwitchRow("Couleurs dynamiques (Material You)", s.dynamicColor) { v -> update { it.copy(dynamicColor = v) } }

            Header("Navigation")
            SwitchRow("Toucher à gauche/droite pour tourner les pages", s.tapPagination) { v -> update { it.copy(tapPagination = v) } }
            SwitchRow("Tourner les pages avec les touches de volume", s.volumeKeys) { v -> update { it.copy(volumeKeys = v) } }
            SwitchRow("Animation des pages", s.pageAnimation) { v -> update { it.copy(pageAnimation = v) } }

            Header("Lecture")
            SwitchRow("Plein écran", s.fullscreen) { v -> update { it.copy(fullscreen = v) } }
            SwitchRow("Garder l'écran allumé", s.keepScreenOn) { v -> update { it.copy(keepScreenOn = v) } }
            SwitchRow("Césure des mots", s.hyphenate) { v -> update { it.copy(hyphenate = v) } }

            Header("Dossiers analysés")
            if (s.folders.isEmpty()) {
                Text("Aucun dossier. Les EPUB des dossiers ajoutés sont importés automatiquement.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            s.folders.forEach { f ->
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Folder, null) },
                    headlineContent = { Text(folderName(f)) },
                    trailingContent = {
                        IconButton(onClick = {
                            update { it.copy(folders = it.folders - f, organizeFolder = it.organizeFolder.takeIf { o -> o != f }) }
                            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(f), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                        }) { Icon(Icons.Filled.Delete, "Retirer") }
                    },
                )
            }
            TextButton(onClick = { addFolder.launch(null) }) { Icon(Icons.Filled.Add, null); Text("  Ajouter un dossier") }
            if (allFiles && downloadsFolder !in s.folders) {
                TextButton(onClick = {
                    update { it.copy(folders = it.folders + downloadsFolder) }
                    container.scan(listOf(downloadsFolder))
                }) { Icon(Icons.Filled.Download, null); Text("  Ajouter le dossier Téléchargements") }
            }
            SwitchRow("Accès à tous les fichiers", allFiles) {
                if (StorageAccess.usesSettingsScreen) runCatching { context.startActivity(StorageAccess.settingsIntent(context)) }
                else if (!allFiles) legacyPermission.launch(StorageAccess.legacyPermissions)
            }
            Text(
                "Permet d'ajouter le dossier Téléchargements (refusé par le sélecteur d'Android) et de trouver les EPUB partout sur le téléphone.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (allFiles) {
                SwitchRow("Analyser tout le stockage", s.scanAllStorage) { v ->
                    update { it.copy(scanAllStorage = v) }
                    if (v) container.scan()
                }
            }
            SwitchRow("Analyser les dossiers au démarrage", s.scanOnStart) { v -> update { it.copy(scanOnStart = v) } }

            Header("Rangement")
            ListItem(
                leadingContent = { Icon(Icons.Filled.DriveFileMove, null) },
                headlineContent = { Text("Dossier de rangement") },
                supportingContent = { Text(s.organizeFolder?.let(::folderName) ?: "Aucun — touchez pour choisir") },
                modifier = Modifier.clickable { pickOrganizeFolder.launch(null) },
            )
            Button(
                onClick = { confirmOrganize = true },
                enabled = s.organizeFolder != null && !scan.running,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (scan.running) "En cours…" else "Ranger maintenant") }
            scan.message?.takeIf { !scan.running }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
            SwitchRow("Ranger automatiquement les nouveaux EPUB", s.autoOrganize && s.organizeFolder != null) { v ->
                if (s.organizeFolder != null) update { it.copy(autoOrganize = v) }
            }
            Text(
                "Déplace (sans copier) les fichiers EPUB trouvés dans les dossiers analysés vers le dossier de rangement.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(Modifier.padding(vertical = 20.dp))
            val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            Text("Liseron $version", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp))
        }
    }

    if (confirmOrganize && s.organizeFolder != null) {
        OrganizeConfirm(
            destination = s.organizeFolder!!,
            onConfirm = { confirmOrganize = false; container.library.organize(s.organizeFolder!!, s.folders) },
            onDismiss = { confirmOrganize = false },
        )
    }
}

@Composable
private fun OrganizeConfirm(destination: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ranger les EPUB ?") },
        text = { Text("Tous les fichiers EPUB des dossiers analysés seront déplacés vers « ${folderName(destination)} ». Les fichiers déjà dans ce dossier ne bougent pas.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Déplacer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** "primary:Download/Entrants" -> "Download/Entrants", other volumes -> "Carte SD › path". */
private fun folderName(uri: String): String = runCatching {
    val parsed = Uri.parse(uri)
    if (parsed.scheme == "file") {
        val path = parsed.path.orEmpty()
        val root = android.os.Environment.getExternalStorageDirectory().absolutePath
        return@runCatching if (path.startsWith(root)) path.removePrefix(root).trimStart('/').ifEmpty { "/" } else path
    }
    val id = DocumentsContract.getTreeDocumentId(Uri.parse(uri))
    val volume = id.substringBefore(':')
    val path = id.substringAfter(':', "").ifEmpty { "/" }
    if (volume == "primary") path else "Carte SD › $path"
}.getOrDefault(uri)

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
}
