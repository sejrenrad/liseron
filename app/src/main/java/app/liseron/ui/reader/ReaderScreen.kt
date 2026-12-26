package app.liseron.ui.reader

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liseron.AppContainer
import app.liseron.ui.lock.LockGate
import kotlinx.coroutines.launch

val HIGHLIGHT_COLORS = listOf(Color(0xFFFFD500), Color(0xFF4CC95A), Color(0xFF42A5F5), Color(0xFFF462A0))

/** Chrome (toolbar + bottom bar) color: the app accent, or dark grey with dark reading themes. */
@Composable
fun chromeColor(darkTheme: Boolean): Color = if (darkTheme) Color(0xFF2B2B2B) else MaterialTheme.colorScheme.primary

private const val CHROME_MS = 200

@Composable
fun ReaderRoute(container: AppContainer, bookId: String, onBack: () -> Unit, onSettings: () -> Unit) {
    val vm: ReaderViewModel = viewModel(key = bookId) { ReaderViewModel(container, bookId) }
    val book by vm.book.collectAsState()
    if (book?.hidden == true) {
        LockGate(container.lock, secure = true, onCancel = onBack) { ReaderScreen(vm, container, onBack, onSettings) }
    } else {
        ReaderScreen(vm, container, onBack, onSettings)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(vm: ReaderViewModel, container: AppContainer, onBack: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val state by vm.state.collectAsState()
    val settings by vm.settings.collectAsState()
    val appSettings by container.settings.app.collectAsState()
    val book by vm.book.collectAsState()
    val annotations by vm.annotations.collectAsState()
    val theme = settings.theme
    val bg = Color(theme.bg)
    val chrome = chromeColor(theme.darkChrome)

    val drawer = rememberDrawerState(DrawerValue.Closed)
    var displaySettings by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var replaceOpen by remember { mutableStateOf(false) }
    var replacePrefill by remember { mutableStateOf<String?>(null) }
    var imageUrl by remember { mutableStateOf<String?>(null) }
    var seeking by remember { mutableStateOf(false) }

    val panelOpen = displaySettings || drawer.isOpen || searchOpen || replaceOpen || seeking
    LaunchedEffect(panelOpen) { vm.setChromeLocked(panelOpen) }

    // ---- window: fullscreen with the chrome, keep screen on, brightness
    val window = activity?.window
    val fullscreen = appSettings.fullscreen
    val appIsLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(window) {
        container.readerActive = true
        onDispose {
            container.readerActive = false
            window?.let {
                val c = WindowCompat.getInsetsController(it, it.decorView)
                c.show(WindowInsetsCompat.Type.systemBars())
                c.isAppearanceLightStatusBars = appIsLight
                c.isAppearanceLightNavigationBars = appIsLight
                it.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                it.attributes = it.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            }
        }
    }
    val barsVisible = !fullscreen || state.chromeVisible || searchOpen || replaceOpen
    LaunchedEffect(window, barsVisible, theme, state.chromeVisible) {
        window ?: return@LaunchedEffect
        val c = WindowCompat.getInsetsController(window, window.decorView)
        val lightBars = !state.chromeVisible && bg.luminance() > 0.5f
        c.isAppearanceLightStatusBars = lightBars
        c.isAppearanceLightNavigationBars = lightBars
        if (barsVisible) c.show(WindowInsetsCompat.Type.systemBars())
        else {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(window, appSettings.keepScreenOn) {
        if (appSettings.keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    LaunchedEffect(window, settings.brightness) {
        window?.let { it.attributes = it.attributes.apply {
            screenBrightness = if (settings.brightness < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else settings.brightness.coerceIn(0.01f, 1f)
        } }
    }

    // Reading time only counts while the book is on screen.
    LifecycleResumeEffect(vm) {
        vm.onShown()
        onPauseOrDispose { vm.onLeft() }
    }

    // ---- volume keys & events
    LaunchedEffect(vm) { container.pageKeys.collect { forward -> if (forward) vm.next() else vm.prev() } }
    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is ReaderEvent.OpenExternal -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, e.url.toUri())) }
                is ReaderEvent.ShowImage -> imageUrl = e.url
                is ReaderEvent.Toast -> Toast.makeText(context, e.text, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Back: close what is open, then return from the last jump, then leave the book.
    BackHandler {
        when {
            displaySettings -> displaySettings = false
            drawer.isOpen -> scope.launch { drawer.close() }
            state.toolbar != null -> vm.dismissToolbar()
            state.footnote != null -> vm.dismissFootnote()
            vm.goBack() -> {}
            else -> onBack()
        }
    }

    // Contents drawer slides in from the right, as in Lithium.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ModalDrawerSheet(drawerState = drawer, drawerShape = RectangleShape, modifier = Modifier.widthIn(max = 340.dp)) {
                        ReaderDrawer(vm, onClose = { scope.launch { drawer.close() } })
                    }
                }
            },
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.fillMaxSize().background(bg)) {
                    val insets = if (fullscreen) WindowInsets.displayCutout
                    else WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.navigationBarsIgnoringVisibility).union(WindowInsets.displayCutout)
                    Box(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
                        ReaderWebView(vm, bg.toArgb(), Modifier.fillMaxSize())

                        state.footnote?.let { note ->
                            FootnotePopup(note.text, onDismiss = { vm.dismissFootnote() })
                        }
                        state.toolbar?.let { target ->
                            val highlight = target.highlightId?.let { id -> annotations.highlights.firstOrNull { it.id == id } }
                            SelectionToolbar(
                                rect = target.rect,
                                highlight = highlight,
                                isSelection = target.selection != null,
                                onCopy = { copyText(context, vm.toolbarText()); vm.dismissToolbar() },
                                onShare = {
                                    shareText(context, "« ${vm.toolbarText()} »\n— ${book?.title ?: ""}, ${book?.authorLine ?: ""}")
                                    vm.dismissToolbar()
                                },
                                onWebSearch = { webSearch(context, vm.toolbarText()); vm.dismissToolbar() },
                                onColor = { vm.setColor(it) },
                                onUnderline = { vm.toggleUnderline() },
                                onNote = { vm.setNote(it) },
                                onSearchInBook = { val q = vm.toolbarText(); vm.dismissToolbar(); vm.search(q); searchOpen = true },
                                onReplace = { replacePrefill = vm.toolbarText(); vm.dismissToolbar(); replaceOpen = true },
                                onDelete = { vm.deleteActiveHighlight() },
                            )
                        }
                    }

                    // Swiping in from the right edge opens contents / bookmarks / annotations, as in Lithium.
                    if (!drawer.isOpen && !displaySettings && !searchOpen) {
                        Box(
                            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(28.dp)
                                .systemGestureExclusion()
                                .pointerInput(Unit) {
                                    var total = 0f
                                    var opened = false
                                    detectHorizontalDragGestures(onDragStart = { total = 0f; opened = false }) { change, dx ->
                                        total += dx
                                        if (!opened && total < -24.dp.toPx()) {
                                            opened = true
                                            change.consume()
                                            scope.launch { drawer.open() }
                                        }
                                    }
                                },
                        )
                    }

                    if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
                    state.error?.let { err ->
                        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(err, color = Color(theme.fg))
                            TextButton(onClick = onBack) { Text("Retour") }
                        }
                    }

                    ReaderChrome(
                        vm = vm,
                        visible = state.chromeVisible || displaySettings,
                        color = chrome,
                        bookTitle = book?.title.orEmpty(),
                        bookmarked = remember(annotations, state.start, state.end, state.chapter) { vm.currentBookmark() != null },
                                        onBack = onBack,
                        onSearch = { searchOpen = true },
                        onDisplaySettings = { displaySettings = !displaySettings },
                        onToc = { scope.launch { drawer.open() } },
                        onReplace = { replacePrefill = null; replaceOpen = true },
                        onSettings = onSettings,
                        onSeeking = { seeking = it },
                    )

                    // Display settings drop-down card, over a dimmed page.
                    AnimatedVisibility(displaySettings, enter = fadeIn(tween(CHROME_MS)), exit = fadeOut(tween(CHROME_MS))) {
                        Box(
                            Modifier.fillMaxSize().background(Color(0x77000000))
                                .clickable(remember { MutableInteractionSource() }, null) { displaySettings = false },
                        ) {
                            DisplaySettingsCard(
                                settings = settings,
                                onChange = { t -> container.settings.updateReader(t) },
                                modifier = Modifier.align(Alignment.TopEnd)
                                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                                    .padding(8.dp),
                            )
                        }
                    }

                    AnimatedVisibility(searchOpen, enter = fadeIn(tween(CHROME_MS)), exit = fadeOut(tween(CHROME_MS))) {
                        ReaderSearch(
                            vm = vm,
                            recent = container.settings.recentSearches.collectAsState().value,
                            onClearRecent = { container.settings.clearRecentSearches() },
                            onClose = { searchOpen = false },
                        )
                    }
                }
            }
        }
    }

    if (replaceOpen) {
        ReplaceSheet(vm, book?.replacements.orEmpty(), replacePrefill, onDismiss = { replaceOpen = false; replacePrefill = null })
    }
    imageUrl?.let { url -> ImageViewer(bytes = remember(url) { vm.readResource(url) }, onDismiss = { imageUrl = null }) }
}

/** Toolbar + bottom navigation bar, faded in/out (200 ms) with the bottom bar sliding 16dp, like Lithium. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderChrome(
    vm: ReaderViewModel,
    visible: Boolean,
    color: Color,
    bookTitle: String,
    bookmarked: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onDisplaySettings: () -> Unit,
    onToc: () -> Unit,
    onReplace: () -> Unit,
    onSettings: () -> Unit,
    onSeeking: (Boolean) -> Unit,
) {
    val state by vm.state.collectAsState()
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(CHROME_MS, easing = LinearOutSlowInEasing), label = "chrome")
    val density = LocalDensity.current
    if (alpha == 0f && !visible) return
    val onColor = Color.White
    var menu by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(color)) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBarsIgnoringVisibility))
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = onColor) }
                Text(bookTitle, color = onColor, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, "Rechercher", tint = onColor) }
                IconButton(onClick = onDisplaySettings) { Icon(Icons.Filled.TextFormat, "Affichage", tint = onColor) }
                IconButton(onClick = { vm.toggleBookmark() }) {
                    Icon(if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        if (bookmarked) "Retirer le signet" else "Ajouter un signet", tint = onColor)
                }
                IconButton(onClick = onToc) { Icon(Icons.AutoMirrored.Filled.Toc, "Sommaire", tint = onColor) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Plus", tint = onColor) }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rechercher et remplacer") }, onClick = { menu = false; onReplace() })
                        DropdownMenuItem(text = { Text("Paramètres") }, onClick = { menu = false; onSettings() })
                    }
                }
            }
        }

        // The slider moves through the whole book; the label shows the page in the whole book.
        var dragValue by remember { mutableFloatStateOf(-1f) }
        val dragging = dragValue >= 0
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .graphicsLayer { translationY = with(density) { (1f - alpha) * 16.dp.toPx() } }
                .background(color)
                .clickable(remember { MutableInteractionSource() }, null) {},
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (dragging) vm.titleAtFraction(dragValue) else vm.currentSectionTitle().takeIf { !state.loading }.orEmpty(),
                    color = onColor, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(
                    if (dragging) "%.0f %%".format(dragValue * 100) else vm.bookPages().let { (p, total) -> "$p/$total" },
                    color = onColor, fontSize = 16.sp, modifier = Modifier.padding(start = 10.dp),
                )
            }
            ClassicSlider(
                value = if (dragging) dragValue else state.bookProgress,
                onValueChange = {
                    if (!dragging) onSeeking(true)
                    dragValue = it
                },
                onValueChangeFinished = {
                    vm.goToBookFraction(dragValue)
                    dragValue = -1f
                    onSeeking(false)
                },
                color = onColor,
                // Keep Android's edge "back" gesture from stealing drags that start on the thumb at 0 %/100 %.
                modifier = Modifier.padding(horizontal = 8.dp).systemGestureExclusion(),
            )
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBarsIgnoringVisibility))
        }
    }
}

@Composable
private fun FootnotePopup(text: String, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)) {
        Card(
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp).widthIn(max = 550.dp).fillMaxWidth()
                .heightIn(max = 320.dp).clickable(remember { MutableInteractionSource() }, null) {},
        ) {
            Text(text, fontSize = 16.sp, lineHeight = 24.sp, modifier = Modifier.verticalScroll(rememberScrollState()).padding(18.dp))
        }
    }
}

@Composable
private fun ImageViewer(bytes: ByteArray?, onDismiss: () -> Unit) {
    val bitmap = remember(bytes) { bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() } }
    if (bitmap == null) { onDismiss(); return }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                },
        ) {
            Image(
                bitmap.asImageBitmap(), null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                },
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                Icon(Icons.Filled.Close, "Fermer", tint = Color.White)
            }
        }
    }
}

fun copyText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Liseron", text))
    Toast.makeText(context, "Copié", Toast.LENGTH_SHORT).show()
}

fun shareText(context: Context, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(i, "Partager"))
}

fun webSearch(context: Context, text: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text)) }
        .onFailure { Toast.makeText(context, "Aucune application de recherche", Toast.LENGTH_SHORT).show() }
}
