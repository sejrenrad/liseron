package app.liseron

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.liseron.ui.library.LibraryScreen
import app.liseron.ui.lock.LockGate
import app.liseron.ui.lock.LockSetupScreen
import app.liseron.ui.reader.ReaderRoute
import app.liseron.ui.settings.SettingsScreen
import app.liseron.ui.stats.StatsScreen
import app.liseron.ui.theme.LiseronTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    /** Book to open once imported from an external "open with" intent. */
    private val pendingOpen = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = applicationContext.container
        if (savedInstanceState == null) {
            handleIntent(intent)
            val s = container.settings.app.value
            if (s.scanOnStart) container.scan()
        }
        setContent {
            val settings by container.settings.app.collectAsState()
            LiseronTheme(settings.appTheme, settings.dynamicColor) {
                AppNavigation(container, pendingOpen)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        val container = applicationContext.container
        lifecycleScope.launch {
            container.library.import(uri)
                .onSuccess { pendingOpen.value = it.id }
                .onFailure {
                    android.util.Log.e("Liseron", "import failed for $uri", it)
                    Toast.makeText(this@MainActivity, "Impossible d'ouvrir ce fichier : ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val container = applicationContext.container
        val code = event.keyCode
        if (container.readerActive && container.settings.app.value.volumeKeys &&
            (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN) container.pageKeys.tryEmit(code == KeyEvent.KEYCODE_VOLUME_DOWN)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        applicationContext.container.lock.onForeground()
    }

    override fun onStop() {
        super.onStop()
        val container = applicationContext.container
        container.lock.onBackground()
        container.library.flush()
        container.stats.flush()
    }
}

private object Routes {
    const val LIBRARY = "library"
    const val HIDDEN = "hidden"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val HIDDEN_STATS = "hidden/stats"
    const val READER = "reader/{id}"
    const val LOCK = "lock/{mode}?hide={hide}"
    fun reader(id: String) = "reader/$id"
    fun lock(mode: String, hide: String? = null) = "lock/$mode" + (hide?.let { "?hide=$it" } ?: "")
}

@Composable
private fun AppNavigation(container: AppContainer, pendingOpen: MutableStateFlow<String?>) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val toOpen by pendingOpen.collectAsState()
    LaunchedEffect(toOpen) {
        toOpen?.let { nav.navigate(Routes.reader(it)); pendingOpen.value = null }
    }

    val lock = container.lock
    val hideBook: (String) -> Unit = { id ->
        container.library.update(id) { it.copy(hidden = true) }
    }

    NavHost(navController = nav, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                container = container,
                hiddenMode = false,
                onOpenBook = { nav.navigate(Routes.reader(it)) },
                onOpenHidden = { nav.navigate(if (lock.isConfigured) Routes.HIDDEN else Routes.lock("setup")) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onStats = { nav.navigate(Routes.STATS) },
                onHideBook = { id -> nav.navigate(Routes.lock(if (lock.isConfigured) "hide" else "setup", id)) },
                onChangeLock = {},
                onRemoveLock = {},
                onBack = {},
            )
        }
        composable(Routes.HIDDEN) { entry ->
            // Relock as soon as the hidden library leaves the back stack, however it is left.
            // (Kept attached on purpose: the composable leaves before the entry is destroyed.)
            remember(entry) {
                entry.lifecycle.addObserver(LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_DESTROY) lock.lock() })
            }
            LockGate(lock, onCancel = { nav.popBackStack() }) {
                LibraryScreen(
                    container = container,
                    hiddenMode = true,
                    onOpenBook = { nav.navigate(Routes.reader(it)) },
                    onOpenHidden = {},
                    onSettings = { nav.navigate(Routes.SETTINGS) },
                    onStats = { nav.navigate(Routes.HIDDEN_STATS) },
                    onHideBook = {},
                    onChangeLock = { nav.navigate(Routes.lock("change")) },
                    onRemoveLock = {
                        container.library.books.value.filter { it.hidden }.forEach { b -> container.library.update(b.id) { it.copy(hidden = false) } }
                        lock.clear()
                        nav.popBackStack(Routes.LIBRARY, inclusive = false)
                    },
                    // Relocked by the lifecycle observer once the screen is gone (locking first would flash the unlock prompt).
                    onBack = { nav.popBackStack() },
                )
            }
        }
        composable(Routes.READER, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            ReaderRoute(container, id, onBack = { nav.popBackStack() }, onSettings = { nav.navigate(Routes.SETTINGS) })
        }
        composable(Routes.STATS) {
            StatsScreen(container, hiddenMode = false, onBack = { nav.popBackStack() })
        }
        composable(Routes.HIDDEN_STATS) {
            LockGate(lock, onCancel = { nav.popBackStack() }) {
                StatsScreen(container, hiddenMode = true, onBack = { nav.popBackStack() })
            }
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(container = container, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.LOCK,
            arguments = listOf(
                navArgument("mode") { type = NavType.StringType },
                navArgument("hide") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val mode = entry.arguments?.getString("mode")
            val hide = entry.arguments?.getString("hide")
            val back: () -> Unit = { nav.popBackStack() }
            when (mode) {
                // Silently moves a book to the hidden library once the lock is open.
                "hide" -> LockGate(lock, onCancel = back) {
                    LaunchedEffect(Unit) {
                        hide?.let(hideBook)
                        lock.lock()
                        back()
                    }
                }
                "change" -> LockGate(lock, onCancel = back) {
                    LockSetupScreen(lock, onDone = back, onCancel = back)
                }
                else -> LockSetupScreen(
                    lock,
                    onDone = {
                        if (hide != null) {
                            hideBook(hide)
                            lock.lock()
                            back()
                        } else {
                            nav.navigate(Routes.HIDDEN) { popUpTo(Routes.LIBRARY) }
                        }
                    },
                    onCancel = back,
                )
            }
        }
    }
}
