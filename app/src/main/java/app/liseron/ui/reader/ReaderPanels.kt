package app.liseron.ui.reader

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.liseron.data.FontChoice
import app.liseron.data.Highlight
import app.liseron.data.ReaderSettings
import app.liseron.data.ReaderTheme
import app.liseron.epub.ReplaceRule
import kotlinx.coroutines.delay

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}


// ------------------------------------------------------------------------ search & replace

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplaceSheet(vm: ReaderViewModel, rules: List<ReplaceRule>, prefill: String?, onDismiss: () -> Unit) {
    val book by vm.book.collectAsState()
    var editing by remember { mutableStateOf<ReplaceRule?>(prefill?.let { ReplaceRule(find = it, replace = "") }) }
    var confirmApply by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/epub+zip")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.let { vm.exportModified(it) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.9f).padding(horizontal = 20.dp)) {
            Text("Rechercher & remplacer", style = MaterialTheme.typography.titleLarge)
            Text(
                "Les remplacements s'appliquent à tout le livre (texte, sommaire, recherche) sans toucher au fichier d'origine. " +
                    "Ils sont appliqués simultanément : vous pouvez par exemple échanger deux prénoms.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rules.isEmpty()) item {
                    Text("Aucune règle pour ce livre.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
                }
                items(rules, key = { it.id }) { r ->
                    Card(
                        onClick = { editing = r },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(r.find) }
                                        append("  →  ")
                                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)) {
                                            append(r.replace.ifEmpty { "∅ (supprimer)" })
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    listOfNotNull(
                                        if (r.matchCase) "respecter la casse" else "ignorer la casse",
                                        if (r.wholeWord) "mot entier" else "partout",
                                        if (r.preserveCase) "adapter la casse" else null,
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = r.enabled, onCheckedChange = { en -> vm.setRules(rules.map { if (it.id == r.id) it.copy(enabled = en) else it }) })
                            IconButton(onClick = { vm.setRules(rules.filter { it.id != r.id }) }) { Icon(Icons.Filled.Delete, "Supprimer") }
                        }
                    }
                }
            }
            Button(onClick = { editing = ReplaceRule(find = "", replace = "") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Nouvelle règle")
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { exportLauncher.launch("${book?.title ?: "livre"} (modifié).epub") },
                    enabled = rules.any { it.enabled }, modifier = Modifier.weight(1f),
                ) { Text("Exporter l'EPUB") }
                OutlinedButton(onClick = { confirmApply = true }, enabled = rules.any { it.enabled }, modifier = Modifier.weight(1f)) {
                    Text("Appliquer au fichier")
                }
            }
        }
    }

    editing?.let { rule ->
        RuleEditorDialog(
            vm = vm,
            initial = rule,
            onDismiss = { editing = null },
            onSave = { saved ->
                val exists = rules.any { it.id == saved.id }
                vm.setRules(if (exists) rules.map { if (it.id == saved.id) saved else it } else rules + saved)
                editing = null
            },
        )
    }

    if (confirmApply) {
        AlertDialog(
            onDismissRequest = { confirmApply = false },
            title = { Text("Appliquer au fichier ?") },
            text = { Text("Le texte du livre stocké dans l'application sera réécrit avec ces remplacements, et les règles seront supprimées. Le fichier d'origine sur votre appareil n'est pas modifié.") },
            confirmButton = { TextButton(onClick = { vm.applyRulesPermanently(); confirmApply = false; onDismiss() }) { Text("Appliquer") } },
            dismissButton = { TextButton(onClick = { confirmApply = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun RuleEditorDialog(vm: ReaderViewModel, initial: ReplaceRule, onDismiss: () -> Unit, onSave: (ReplaceRule) -> Unit) {
    var find by remember { mutableStateOf(initial.find) }
    var replace by remember { mutableStateOf(initial.replace) }
    var matchCase by remember { mutableStateOf(initial.matchCase) }
    var wholeWord by remember { mutableStateOf(initial.wholeWord) }
    var preserveCase by remember { mutableStateOf(initial.preserveCase) }
    var count by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val candidate = initial.copy(find = find, replace = replace, matchCase = matchCase, wholeWord = wholeWord, preserveCase = preserveCase)

    LaunchedEffect(find, matchCase, wholeWord) {
        count = null
        if (find.isEmpty()) return@LaunchedEffect
        delay(300)
        count = vm.countMatches(candidate)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.find.isEmpty() && initial.replace.isEmpty()) "Nouvelle règle" else "Modifier la règle") },
        text = {
            Column {
                OutlinedTextField(find, { find = it }, label = { Text("Rechercher") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(replace, { replace = it }, label = { Text("Remplacer par") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    when {
                        find.isEmpty() -> " "
                        count == null -> "Comptage…"
                        else -> "${count!!.first} occurrence(s) dans ${count!!.second} chapitre(s)"
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                CheckRow("Mot entier uniquement", wholeWord) { wholeWord = it }
                CheckRow("Respecter la casse", matchCase) { matchCase = it }
                CheckRow("Adapter la casse (JOHN → MARTIN)", preserveCase) { preserveCase = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(candidate) }, enabled = find.isNotEmpty()) {
                Icon(Icons.Filled.Check, null); Spacer(Modifier.width(4.dp)); Text("Enregistrer")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun NoteDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var note by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter une note") },
        text = { OutlinedTextField(note, { note = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onSave(note) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
