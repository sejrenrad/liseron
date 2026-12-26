package app.liseron.ui.library

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.Box
import app.liseron.AppContainer
import app.liseron.persistFolderAccess
import app.liseron.ui.secretLongPress
import app.liseron.ui.stats.readingSummary
import app.liseron.data.Book
import app.liseron.data.ReadStatus
import app.liseron.data.SortOrder
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

enum class Section(val label: String, val icon: ImageVector) {
    BOOKS("Bibliothèque", Icons.AutoMirrored.Filled.MenuBook),
    AUTHORS("Auteurs", Icons.Filled.Person),
    SERIES("Séries", Icons.Outlined.CollectionsBookmark),
    FAVORITES("Favoris", Icons.Filled.Favorite),
}

enum class StatusFilter(val label: String) { ALL("Tous"), READING("En cours"), UNREAD("Non lus"), FINISHED("Terminés") }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    container: AppContainer,
    hiddenMode: Boolean,
    onOpenBook: (String) -> Unit,
    onOpenHidden: () -> Unit,
    onSettings: () -> Unit,
    onStats: () -> Unit,
    /** Secret gesture on a cover: move the book to the hidden library (after unlocking). */
    onHideBook: (String) -> Unit,
    onChangeLock: () -> Unit,
    onRemoveLock: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val repo = container.library
    val allBooks by repo.books.collectAsState()
    val settings by container.settings.app.collectAsState()
    val scan by repo.scan.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val drawer = rememberDrawerState(DrawerValue.Closed)

    var section by rememberSaveable { mutableStateOf(Section.BOOKS) }
    var filter by rememberSaveable { mutableStateOf(StatusFilter.ALL) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var details by remember { mutableStateOf<String?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var confirmRemoveLock by remember { mutableStateOf(false) }

    val books = remember(allBooks, hiddenMode) { allBooks.filter { it.hidden == hiddenMode } }

    val importFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var ok = 0
            var lastError: String? = null
            for (u in uris) {
                repo.import(u).onSuccess { b ->
                    ok++
                    if (hiddenMode && !b.hidden) repo.update(b.id) { it.copy(hidden = true) }
                }.onFailure { lastError = it.message }
            }
            snackbar.showSnackbar(if (lastError != null && ok == 0) "Import impossible : $lastError" else "$ok livre(s) importé(s)")
        }
    }
    val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.persistFolderAccess(uri)
        container.settings.updateApp { s -> s.copy(folders = (s.folders + uri.toString()).distinct()) }
        container.scan(listOf(uri.toString()))
    }

    LaunchedEffect(scan.message) {
        scan.message?.let { snackbar.showSnackbar(it); repo.clearScanMessage() }
    }

    val visible = remember(books, section, filter, group, query, settings.sort) {
        var list = books
        if (section == Section.FAVORITES) list = list.filter { it.favorite }
        if (section == Section.AUTHORS && group != null) list = list.filter { group in it.authors || (it.authors.isEmpty() && group == UNKNOWN_AUTHOR) }
        if (section == Section.SERIES && group != null) list = list.filter { it.series == group }
        list = when (filter) {
            StatusFilter.ALL -> list
            StatusFilter.READING -> list.filter { it.status == ReadStatus.READING }
            StatusFilter.UNREAD -> list.filter { it.status == ReadStatus.UNREAD }
            StatusFilter.FINISHED -> list.filter { it.status == ReadStatus.FINISHED }
        }
        if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            list = list.filter { b -> b.title.lowercase().contains(q) || b.authors.any { it.lowercase().contains(q) } || b.series?.lowercase()?.contains(q) == true }
        }
        if (section == Section.SERIES && group != null) list.sortedBy { it.seriesIndex ?: Float.MAX_VALUE }
        else sortBooks(list, settings.sort)
    }

    val showGroups = (section == Section.AUTHORS || section == Section.SERIES) && group == null && query.isBlank()

    val content: @Composable () -> Unit = {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    // The hidden library looks the same, with a tinted bar and a small lock to tell them apart.
                    colors = if (hiddenMode) TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    else TopAppBarDefaults.topAppBarColors(),
                    navigationIcon = {
                        when {
                            searching -> IconButton(onClick = { searching = false; query = "" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fermer") }
                            group != null -> IconButton(onClick = { group = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
                            else -> IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Filled.Menu, "Menu") }
                        }
                    },
                    title = {
                        if (searching) {
                            TextField(
                                value = query, onValueChange = { query = it },
                                placeholder = { Text("Titre, auteur, série…") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (hiddenMode) Icon(Icons.Filled.Lock, null, Modifier.padding(end = 8.dp).size(18.dp))
                                Text(group ?: section.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                    },
                    actions = {
                        if (searching) {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Effacer") }
                        } else {
                            IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, "Rechercher") }
                        }
                        Box {
                            IconButton(onClick = { moreMenu = true }) { Icon(Icons.Filled.MoreVert, "Plus") }
                            DropdownMenu(moreMenu, onDismissRequest = { moreMenu = false }) {
                                DropdownMenuItem(text = { Text("Trier par…") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null) }, onClick = {
                                    moreMenu = false; sortMenu = true
                                })
                                DropdownMenuItem(
                                    text = { Text(if (settings.libraryGrid) "Afficher en liste" else "Afficher en grille") },
                                    leadingIcon = { Icon(if (settings.libraryGrid) Icons.Filled.ViewList else Icons.Filled.GridView, null) },
                                    onClick = { moreMenu = false; container.settings.updateApp { it.copy(libraryGrid = !it.libraryGrid) } },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text("Importer des fichiers EPUB") }, leadingIcon = { Icon(Icons.Filled.NoteAdd, null) }, onClick = {
                                    moreMenu = false; importFiles.launch(arrayOf("application/epub+zip", "application/octet-stream"))
                                })
                                if (hiddenMode) {
                                    DropdownMenuItem(text = { Text("Changer le verrou") }, leadingIcon = { Icon(Icons.Filled.Key, null) }, onClick = {
                                        moreMenu = false; onChangeLock()
                                    })
                                    DropdownMenuItem(text = { Text("Supprimer le verrou") }, leadingIcon = { Icon(Icons.Filled.LockOpen, null) }, onClick = {
                                        moreMenu = false; confirmRemoveLock = true
                                    })
                                    DropdownMenuItem(text = { Text("Verrouiller et quitter") }, leadingIcon = { Icon(Icons.Filled.Lock, null) }, onClick = {
                                        moreMenu = false; onBack()
                                    })
                                } else {
                                    DropdownMenuItem(text = { Text("Ajouter un dossier") }, leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) }, onClick = {
                                        moreMenu = false; addFolder.launch(null)
                                    })
                                    DropdownMenuItem(text = { Text("Actualiser les dossiers") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) }, onClick = {
                                        moreMenu = false; container.scan()
                                    }, enabled = settings.folders.isNotEmpty())
                                }
                            }
                            DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                                SortOrder.entries.forEach { o ->
                                    DropdownMenuItem(
                                        text = { Text(o.label) },
                                        leadingIcon = { RadioButton(selected = settings.sort == o, onClick = null) },
                                        onClick = { container.settings.updateApp { it.copy(sort = o) }; sortMenu = false },
                                    )
                                }
                            }
                        }
                    },
                )
            },
        ) { padding ->
            PullToRefreshBox(
                isRefreshing = scan.running,
                onRefresh = { if (!hiddenMode) container.scan() },
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                Column(Modifier.fillMaxSize()) {
                    if (!showGroups && books.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusFilter.entries.forEach { f ->
                                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                            }
                        }
                    }
                    when {
                        books.isEmpty() -> EmptyLibrary(
                            hiddenMode = hiddenMode,
                            onAddFolder = { addFolder.launch(null) },
                            onAddFiles = { importFiles.launch(arrayOf("application/epub+zip", "application/octet-stream")) },
                        )
                        showGroups -> GroupList(
                            groups = if (section == Section.AUTHORS) authorGroups(books) else seriesGroups(books),
                            onClick = { group = it },
                        )
                        visible.isEmpty() -> Text(
                            "Aucun livre", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(48.dp), textAlign = TextAlign.Center,
                        )
                        settings.libraryGrid -> LazyVerticalGrid(
                            columns = GridCells.Adaptive(112.dp),
                            contentPadding = PaddingValues(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(visible, key = { it.id }) { b ->
                                BookGridItem(b, repo.coverFile(b), onClick = { onOpenBook(b.id) }, onLongClick = { details = b.id })
                            }
                        }
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(visible, key = { it.id }) { b ->
                                BookListItem(b, repo.coverFile(b), onClick = { onOpenBook(b.id) }, onLongClick = { details = b.id })
                            }
                        }
                    }
                }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                // Long press (1.5 s) on the app name opens the hidden library; nothing else hints at it.
                Row(
                    Modifier.padding(start = 28.dp, top = 24.dp, bottom = 4.dp, end = 28.dp)
                        .then(if (hiddenMode) Modifier else Modifier.secretLongPress(1500) { scope.launch { drawer.close() }; onOpenHidden() }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Liseron", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (hiddenMode) Icon(Icons.Filled.Lock, null, Modifier.padding(start = 8.dp).size(20.dp))
                }
                Text("${books.size} livre(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 28.dp, bottom = 16.dp))
                Section.entries.forEach { s ->
                    NavigationDrawerItem(
                        icon = { Icon(s.icon, null) }, label = { Text(s.label) },
                        selected = section == s,
                        onClick = { section = s; group = null; scope.launch { drawer.close() } },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 28.dp))
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.BarChart, null) }, label = { Text("Statistiques") }, selected = false,
                    onClick = { scope.launch { drawer.close() }; onStats() },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                NavigationDrawerItem(
                    icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Paramètres") }, selected = false,
                    onClick = { scope.launch { drawer.close() }; onSettings() },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        },
        content = content,
    )

    details?.let { id ->
        val book = allBooks.firstOrNull { it.id == id }
        if (book == null) details = null
        else BookDetailsSheet(
            book = book,
            container = container,
            onDismiss = { details = null },
            onRead = { details = null; onOpenBook(book.id) },
            onUnhide = { repo.update(book.id) { it.copy(hidden = false) }; details = null },
            onSecretHide = { details = null; onHideBook(book.id) },
            onDelete = { container.delete(book.id); details = null },
        )
    }

    if (confirmRemoveLock) {
        AlertDialog(
            onDismissRequest = { confirmRemoveLock = false },
            title = { Text("Supprimer le verrou ?") },
            text = { Text("Tous les livres de cet espace redeviendront visibles dans la bibliothèque.") },
            confirmButton = { TextButton(onClick = { confirmRemoveLock = false; onRemoveLock() }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { confirmRemoveLock = false }) { Text("Annuler") } },
        )
    }
}

const val UNKNOWN_AUTHOR = "Auteur inconnu"

data class Group(val name: String, val count: Int, val subtitle: String)

private fun authorGroups(books: List<Book>): List<Group> =
    books.flatMap { b -> b.authors.ifEmpty { listOf(UNKNOWN_AUTHOR) }.map { it to b } }
        .groupBy({ it.first }, { it.second })
        .map { (name, list) -> Group(name, list.size, list.take(3).joinToString(", ") { it.title }) }
        .sortedBy { it.name.substringAfterLast(' ').lowercase() }

private fun seriesGroups(books: List<Book>): List<Group> =
    books.filter { it.series != null }.groupBy { it.series!! }
        .map { (name, list) -> Group(name, list.size, list.firstOrNull()?.authorLine ?: "") }
        .sortedBy { it.name.lowercase() }

private fun sortBooks(list: List<Book>, sort: SortOrder): List<Book> = when (sort) {
    SortOrder.RECENT -> list.sortedWith(compareByDescending<Book> { it.lastReadAt ?: 0L }.thenByDescending { it.addedAt })
    SortOrder.ADDED -> list.sortedByDescending { it.addedAt }
    SortOrder.TITLE -> list.sortedBy { it.title.lowercase().removePrefix("le ").removePrefix("la ").removePrefix("les ").removePrefix("l'").removePrefix("the ") }
    SortOrder.AUTHOR -> list.sortedWith(compareBy<Book> { it.authors.firstOrNull()?.substringAfterLast(' ')?.lowercase() ?: "￿" }.thenBy { it.series ?: "" }.thenBy { it.seriesIndex ?: 0f })
    SortOrder.PROGRESS -> list.sortedByDescending { it.progress }
}

@Composable
private fun GroupList(groups: List<Group>, onClick: (String) -> Unit) {
    if (groups.isEmpty()) {
        Text("Rien à afficher", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(48.dp))
        return
    }
    LazyColumn {
        items(groups, key = { it.name }) { g ->
            ListItem(
                headlineContent = { Text(g.name) },
                supportingContent = { Text(g.subtitle, maxLines = 1) },
                trailingContent = { Text("${g.count}", style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.clickable { onClick(g.name) },
            )
        }
    }
}


@Composable
private fun EmptyLibrary(hiddenMode: Boolean, onAddFolder: () -> Unit, onAddFiles: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(if (hiddenMode) Icons.Filled.VisibilityOff else Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
        Text(
            if (hiddenMode) "Aucun livre ici" else "Votre bibliothèque est vide",
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            if (hiddenMode) "Pour ajouter un livre : ouvrez sa fiche (appui long sur le livre) puis gardez le doigt 2 secondes sur la couverture. Vous pouvez aussi importer directement ici."
            else "Ajoutez un dossier contenant vos EPUB : il sera analysé automatiquement à chaque ouverture.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp),
        )
        if (!hiddenMode) Button(onClick = onAddFolder) { Icon(Icons.Filled.CreateNewFolder, null); Spacer(Modifier.width(8.dp)); Text("Ajouter un dossier") }
        OutlinedButton(onClick = onAddFiles, modifier = Modifier.padding(top = 8.dp)) { Icon(Icons.Filled.NoteAdd, null); Spacer(Modifier.width(8.dp)); Text("Importer des fichiers") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookDetailsSheet(
    book: Book,
    container: AppContainer,
    onDismiss: () -> Unit,
    onRead: () -> Unit,
    onUnhide: () -> Unit,
    onSecretHide: () -> Unit,
    onDelete: () -> Unit,
) {
    val repo = container.library
    var confirmDelete by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row {
                BookCover(book, repo.coverFile(book),
                    Modifier.width(110.dp).then(if (book.hidden) Modifier else Modifier.secretLongPress(2000, onSecretHide)))
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(book.title, style = MaterialTheme.typography.titleLarge)
                    Text(book.authorLine, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    book.series?.let {
                        Text(it + (book.seriesIndex?.let { i -> " #" + formatIndex(i) } ?: ""), color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("%.0f %% lu".format(book.progress * 100), style = MaterialTheme.typography.bodySmall)
                    val log by container.stats.log.collectAsState()
                    readingSummary(book, log)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Text("%.1f Mo · ajouté le %s".format(book.fileSize / 1_048_576.0, DateFormat.getDateInstance().format(Date(book.addedAt))),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    book.publisher?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (book.replacements.isNotEmpty()) {
                        Text("${book.replacements.size} règle(s) de remplacement", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRead, modifier = Modifier.weight(1f)) { Text(if (book.status == ReadStatus.UNREAD) "Lire" else "Continuer") }
                FilledTonalButton(onClick = { repo.update(book.id) { it.copy(favorite = !it.favorite) } }) {
                    Icon(if (book.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favori")
                }
            }
            Text("Statut", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ReadStatus.UNREAD to "Non lu", ReadStatus.READING to "En cours", ReadStatus.FINISHED to "Terminé").forEach { (st, label) ->
                    FilterChip(selected = book.status == st, label = { Text(label) }, onClick = {
                        repo.update(book.id) {
                            when (st) {
                                ReadStatus.FINISHED -> it.finished(System.currentTimeMillis()).copy(progress = 1f)
                                ReadStatus.UNREAD -> it.copy(status = st, progress = 0f, position = app.liseron.data.ReadingPosition(), startedAt = null, finishedAt = null)
                                ReadStatus.READING -> it.started(System.currentTimeMillis()).copy(status = st, finishedAt = null)
                            }
                        }
                    })
                }
            }
            book.description?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 16.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            if (book.hidden) ListItem(
                headlineContent = { Text("Remettre dans la bibliothèque") },
                leadingContent = { Icon(Icons.Filled.Visibility, null) },
                modifier = Modifier.clickable(onClick = onUnhide),
            )
            ListItem(
                headlineContent = { Text("Supprimer", color = MaterialTheme.colorScheme.error) },
                supportingContent = { Text("Retire le livre, sa progression, ses notes et son temps de lecture de l'application") },
                leadingContent = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                modifier = Modifier.clickable { confirmDelete = true },
            )
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer « ${book.title} » ?") },
            text = { Text("Le fichier d'origine sur l'appareil n'est pas supprimé, et le livre ne sera pas réimporté lors des prochaines analyses de dossiers.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}
