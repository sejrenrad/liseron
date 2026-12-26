package app.liseron.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.liseron.data.Flow
import app.liseron.data.FontChoice
import app.liseron.data.Highlight
import app.liseron.data.ReaderSettings
import app.liseron.data.ReaderTheme
import app.liseron.data.TextAlign
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

// ------------------------------------------------------------------------ display settings card

@Composable
fun DisplaySettingsCard(settings: ReaderSettings, onChange: ((ReaderSettings) -> ReaderSettings) -> Unit, modifier: Modifier = Modifier) {
    var more by rememberSaveable { mutableStateOf(false) }
    val s = settings
    Card(
        shape = RoundedCornerShape(4.dp),
        elevation = CardDefaults.cardElevation(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.width(280.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {},
    ) {
        Column(Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SettingHeader("Flux")
                Row(Modifier.padding(top = 8.dp)) {
                    FlowButton(Icons.Filled.AutoMode, Flow.AUTO.label, s.flow == Flow.AUTO) { onChange { it.copy(flow = Flow.AUTO) } }
                    FlowButton(Icons.AutoMirrored.Filled.MenuBook, Flow.PAGED.label, s.flow == Flow.PAGED) { onChange { it.copy(flow = Flow.PAGED) } }
                    FlowButton(Icons.Filled.SwapVert, Flow.SCROLLED.label, s.flow == Flow.SCROLLED) { onChange { it.copy(flow = Flow.SCROLLED) } }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.BrightnessLow, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                ClassicSlider(
                    value = if (s.brightness < 0) 0.5f else s.brightness,
                    onValueChange = { v -> onChange { it.copy(brightness = v.coerceAtLeast(0.01f)) } },
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                IconButton(onClick = { onChange { it.copy(brightness = if (it.brightness < 0) 0.5f else -1f) } }) {
                    Icon(Icons.Filled.BrightnessAuto, "Luminosité automatique", tint = selectedTint(s.brightness < 0))
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Column(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
                SettingHeader("Thème", Modifier.padding(horizontal = 24.dp))
                Row(Modifier.padding(horizontal = 22.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReaderTheme.entries.forEach { t ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(Color(t.bg))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .clickable { onChange { it.copy(theme = t) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (s.theme == t) Icon(Icons.Filled.Check, t.label, tint = Color(t.fg), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            StepperRow("Taille du texte", "${s.textSize} %",
                onDec = { onChange { it.copy(textSize = (it.textSize - 10).coerceAtLeast(80)) } },
                onInc = { onChange { it.copy(textSize = (it.textSize + 10).coerceAtMost(260)) } })
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SettingHeader("Alignement du texte")
                    SettingValue(s.textAlign.label)
                }
                IconButton(onClick = { onChange { it.copy(textAlign = if (it.textAlign == TextAlign.START) TextAlign.ORIGINAL else TextAlign.START) } }) {
                    Icon(Icons.AutoMirrored.Filled.FormatAlignLeft, "Début", tint = selectedTint(s.textAlign == TextAlign.START))
                }
                IconButton(onClick = { onChange { it.copy(textAlign = if (it.textAlign == TextAlign.JUSTIFY) TextAlign.ORIGINAL else TextAlign.JUSTIFY) } }) {
                    Icon(Icons.Filled.FormatAlignJustify, "Justifié", tint = selectedTint(s.textAlign == TextAlign.JUSTIFY))
                }
            }
            IconButton(onClick = { more = !more }, modifier = Modifier.fillMaxWidth()) {
                Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (more) "Moins" else "Plus")
            }
            if (more) {
                StepperRow("Marges", "${s.margin}",
                    onDec = { onChange { it.copy(margin = (it.margin - 1).coerceAtLeast(0)) } },
                    onInc = { onChange { it.copy(margin = (it.margin + 1).coerceAtMost(10)) } })
                StepperRow("Interligne", "${(s.lineSpacing * 100).roundToInt()} %",
                    onDec = { onChange { it.copy(lineSpacing = ((it.lineSpacing * 10).roundToInt() - 1).coerceAtLeast(13) / 10f) } },
                    onInc = { onChange { it.copy(lineSpacing = ((it.lineSpacing * 10).roundToInt() + 1).coerceAtMost(20) / 10f) } })
                var fontMenu by remember { mutableStateOf(false) }
                Box(Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).clickable { fontMenu = true }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(s.font.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Icon(Icons.Filled.ArrowDropDown, null)
                    }
                    DropdownMenu(fontMenu, onDismissRequest = { fontMenu = false }) {
                        FontChoice.entries.forEach { f ->
                            DropdownMenuItem(text = { Text(f.label) }, onClick = { onChange { it.copy(font = f) }; fontMenu = false })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun selectedTint(selected: Boolean) = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun SettingHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = modifier)
}

@Composable
private fun SettingValue(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FlowButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val tint = selectedTint(selected)
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint)
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun StepperRow(title: String, value: String, onDec: () -> Unit, onInc: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SettingHeader(title)
            SettingValue(value)
        }
        IconButton(onClick = onDec) { Icon(Icons.Filled.Remove, "Diminuer") }
        IconButton(onClick = onInc) { Icon(Icons.Filled.Add, "Augmenter") }
    }
}

// ------------------------------------------------------------------------ contents drawer (right side)

@Composable
fun ReaderDrawer(vm: ReaderViewModel, onClose: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer))
        PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Sommaire", maxLines = 1) })
            Tab(tab == 1, { tab = 1 }, text = { Text("Signets", maxLines = 1) })
            Tab(tab == 2, { tab = 2 }, text = { Text("Annotations", maxLines = 1) })
        }
        when (tab) {
            0 -> ContentsTab(vm, onClose)
            1 -> BookmarksTab(vm, onClose)
            else -> AnnotationsTab(vm, onClose)
        }
    }
}

@Composable
private fun ContentsTab(vm: ReaderViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val toc = state.toc
    if (toc.isEmpty()) { Empty("Pas de table des matières."); return }
    val parents = remember(toc) {
        IntArray(toc.size) { i -> (i - 1 downTo 0).firstOrNull { toc[it].depth < toc[i].depth } ?: -1 }
    }
    val hasChildren = remember(toc) { BooleanArray(toc.size) { i -> i + 1 < toc.size && toc[i + 1].depth > toc[i].depth } }
    val expanded = remember(toc) {
        val open = mutableSetOf<Int>()
        var p = parents.getOrElse(state.tocIndex) { -1 }
        while (p >= 0) { open += p; p = parents[p] }
        open.toList().toMutableStateList()
    }
    val visible = toc.indices.filter { i ->
        var p = parents[i]
        var ok = true
        while (p >= 0) { if (p !in expanded) { ok = false; break }; p = parents[p] }
        ok
    }
    val listState = rememberLazyListState((visible.indexOf(state.tocIndex) - 4).coerceAtLeast(0))
    LazyColumn(state = listState) {
        items(visible, key = { it }) { i ->
            val e = toc[i]
            val current = i == state.tocIndex
            Row(
                Modifier.fillMaxWidth().clickable { vm.goToToc(e); onClose() }
                    .background(if (current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .padding(start = (16 + e.depth * 16).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    e.title, Modifier.weight(1f).padding(vertical = 14.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (hasChildren[i]) {
                    val open = i in expanded
                    IconButton(onClick = { if (open) expanded.remove(i) else expanded.add(i) }) {
                        Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (open) "Réduire" else "Développer")
                    }
                } else Spacer(Modifier.width(16.dp))
            }
        }
    }
}

@Composable
private fun BookmarksTab(vm: ReaderViewModel, onClose: () -> Unit) {
    val annotations by vm.annotations.collectAsState()
    if (annotations.bookmarks.isEmpty()) { Empty("Aucun signet ajouté."); return }
    val df = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    LazyColumn {
        items(annotations.bookmarks, key = { it.id }) { b ->
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clickable { vm.goTo(b.chapter, b.offset); onClose() }.padding(start = 16.dp, top = 10.dp, bottom = 10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(b.snippet.ifBlank { b.chapterTitle }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("%.0f %% • %s • %s".format(b.fraction * 100, b.chapterTitle, df.format(Date(b.createdAt))),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Actions") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Supprimer") }, onClick = { menu = false; vm.deleteBookmark(b) })
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnotationsTab(vm: ReaderViewModel, onClose: () -> Unit) {
    val annotations by vm.annotations.collectAsState()
    val book by vm.book.collectAsState()
    val context = LocalContext.current
    if (annotations.highlights.isEmpty()) { Empty("Aucun surlignage ajouté."); return }
    var showNote by remember { mutableStateOf<Highlight?>(null) }
    var confirmDelete by remember { mutableStateOf<Highlight?>(null) }
    LazyColumn {
        item {
            TextButton(onClick = {
                shareText(context, buildString {
                    append(book?.title).append(" — ").append(book?.authorLine).append("\n\n")
                    annotations.highlights.forEach { h ->
                        append("« ").append(h.text.trim()).append(" »\n")
                        h.note?.let { append("Note : ").append(it).append('\n') }
                        append("(").append(h.chapterTitle).append(")\n\n")
                    }
                })
            }, modifier = Modifier.padding(start = 8.dp)) { Text("Tout partager") }
        }
        items(annotations.highlights, key = { it.id }) { h ->
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clickable { vm.goTo(h.chapter, h.start); onClose() }.padding(start = 16.dp, top = 10.dp, bottom = 10.dp)) {
                Box(Modifier.width(4.dp).heightIn(min = 44.dp).background(HIGHLIGHT_COLORS[h.color.coerceIn(0, 3)]))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(h.text.trim(), style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    h.note?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                    Text(h.chapterTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Actions") }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        if (h.note != null) DropdownMenuItem(text = { Text("Voir la note") }, onClick = { menu = false; showNote = h })
                        DropdownMenuItem(text = { Text("Supprimer") }, onClick = { menu = false; confirmDelete = h })
                    }
                }
            }
        }
    }
    showNote?.let { h ->
        AlertDialog(
            onDismissRequest = { showNote = null },
            title = { Text("Vos notes") },
            text = { Text(h.note.orEmpty(), modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { showNote = null }) { Text("Fermer") } },
        )
    }
    confirmDelete?.let { h ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Supprimer le surlignage") },
            text = { Text("Voulez-vous vraiment supprimer ce surlignage ?") },
            confirmButton = { TextButton(onClick = { vm.deleteHighlight(h.id); confirmDelete = null }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
}

// ------------------------------------------------------------------------ full screen search

@Composable
fun ReaderSearch(vm: ReaderViewModel, recent: List<String>, onClearRecent: () -> Unit, onClose: () -> Unit) {
    val search by vm.search.collectAsState()
    var query by remember { mutableStateOf(search.query) }
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { if (search.results.isEmpty()) runCatching { delay(150); focus.requestFocus() } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
                    TextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text("Rechercher") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { vm.search(query) }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                    )
                    if (query.isNotEmpty()) IconButton(onClick = { query = ""; vm.clearSearch() }) { Icon(Icons.Filled.Close, "Effacer") }
                }
            }
            if (search.running) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (search.query.isEmpty() && search.results.isEmpty()) {
                LazyColumn {
                    items(recent) { r ->
                        Row(
                            Modifier.fillMaxWidth().clickable { query = r; vm.search(r) }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(r, Modifier.padding(start = 24.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (recent.isNotEmpty()) item {
                        TextButton(onClick = onClearRecent, modifier = Modifier.padding(start = 8.dp)) { Text("Effacer l'historique") }
                    }
                }
            } else {
                if (search.done && search.results.isEmpty()) Empty("Aucun résultat")
                else if (search.running && search.results.isEmpty()) Empty("Recherche…")
                val accent = MaterialTheme.colorScheme.primary
                LazyColumn(Modifier.padding(4.dp)) {
                    search.results.forEachIndexed { i, r ->
                        if (i == 0 || search.results[i - 1].chapterTitle != r.chapterTitle) {
                            item(key = "h$i") {
                                Text(r.chapterTitle, style = MaterialTheme.typography.labelLarge, color = accent, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp, end = 12.dp))
                            }
                        }
                        item(key = "r$i") {
                            Card(
                                onClick = { onClose(); vm.openSearchResult(r) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier.fillMaxWidth().padding(4.dp),
                            ) {
                                Text(
                                    buildAnnotatedString {
                                        append("…"); append(r.before)
                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, background = accent.copy(alpha = 0.18f))) { append(r.match) }
                                        append(r.after); append("…")
                                    },
                                    style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------ floating selection toolbar

/**
 * Toolbar shown above (or below) a selection or a tapped highlight: Copy / Share / Search / more,
 * highlight colors with an underline toggle, then the note of the highlight.
 */
@Composable
fun SelectionToolbar(
    rect: Box?,
    highlight: Highlight?,
    isSelection: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onWebSearch: () -> Unit,
    onColor: (Int) -> Unit,
    onUnderline: () -> Unit,
    onNote: (String?) -> Unit,
    onSearchInBook: () -> Unit,
    onReplace: () -> Unit,
    onDelete: () -> Unit,
) {
    var overflow by remember(highlight?.id, isSelection) { mutableStateOf(false) }
    var editNote by remember { mutableStateOf(false) }
    Layout(
        content = {
            Card(
                shape = RoundedCornerShape(4.dp),
                elevation = CardDefaults.cardElevation(6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.width(300.dp)) {
                    if (overflow) {
                        ToolbarAction("Retour", Icons.AutoMirrored.Filled.ArrowBack) { overflow = false }
                        HorizontalDivider()
                        ToolbarAction("Rechercher dans le livre") { onSearchInBook() }
                        ToolbarAction("Remplacer partout…") { onReplace() }
                        if (highlight != null) ToolbarAction("Supprimer le surlignage") { onDelete() }
                    } else {
                        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                            val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp)
                            TextButton(onClick = onCopy, contentPadding = pad, modifier = Modifier.weight(1f)) { Text("Copier", maxLines = 1) }
                            TextButton(onClick = onShare, contentPadding = pad, modifier = Modifier.weight(1f)) { Text("Partager", maxLines = 1) }
                            TextButton(onClick = onWebSearch, contentPadding = pad, modifier = Modifier.weight(1.2f)) { Text("Rechercher", maxLines = 1) }
                            IconButton(onClick = { overflow = true }) { Icon(Icons.Filled.MoreVert, "Plus d'actions") }
                        }
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                                HIGHLIGHT_COLORS.forEachIndexed { i, c ->
                                    Box(
                                        Modifier.padding(horizontal = 4.dp).size(30.dp).clip(CircleShape).background(c).clickable { onColor(i) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (highlight?.color == i) Icon(Icons.Filled.Check, null, tint = Color.Black.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            VerticalDivider()
                            IconButton(onClick = onUnderline) {
                                Icon(Icons.Filled.FormatUnderlined, "Souligner",
                                    tint = if (highlight?.underline == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (highlight != null) {
                            HorizontalDivider()
                            Text(
                                highlight.note ?: "Touchez pour ajouter une note",
                                fontSize = 15.sp,
                                color = if (highlight.note == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState())
                                    .clickable { editNote = true }.padding(12.dp),
                            )
                        }
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val margin = 12.dp.roundToPx()
        val gap = 28.dp.roundToPx() // leave room for the selection handles
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val p = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (w - 2 * margin).coerceAtLeast(0)))
        layout(w, h) {
            var x = (w - p.width) / 2
            var y = (h - p.height) / 2
            if (rect != null) {
                val top = (rect.top * h).toInt()
                val bottom = (rect.bottom * h).toInt()
                val cx = ((rect.left + rect.right) / 2 * w).toInt()
                y = when {
                    top - 8 - p.height >= margin -> top - 8 - p.height
                    bottom + gap + p.height <= h - margin -> bottom + gap
                    else -> (h - p.height) / 2
                }
                x = (cx - p.width / 2).coerceIn(margin, (w - margin - p.width).coerceAtLeast(margin))
            }
            p.place(x, y)
        }
    }
    if (editNote && highlight != null) {
        NoteDialog(initial = highlight.note.orEmpty(), onDismiss = { editNote = false }, onSave = { onNote(it); editNote = false })
    }
}

@Composable
private fun ToolbarAction(label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null); Spacer(Modifier.width(16.dp)) }
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A plain Android-style seek bar: thin track and a round thumb. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ClassicSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val colors = androidx.compose.material3.SliderDefaults.colors(
        thumbColor = color, activeTrackColor = color, inactiveTrackColor = color.copy(alpha = 0.3f),
    )
    Slider(
        value = value, onValueChange = onValueChange, valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished, colors = colors, modifier = modifier,
        thumb = { Box(Modifier.size(18.dp).clip(CircleShape).background(color)) },
        track = { state ->
            androidx.compose.material3.SliderDefaults.Track(
                sliderState = state, colors = colors, modifier = Modifier.height(3.dp),
                thumbTrackGapSize = 0.dp, drawStopIndicator = null,
            )
        },
    )
}
