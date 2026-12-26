package app.liseron

import android.app.Application
import android.content.Context
import app.liseron.data.LibraryRepository
import app.liseron.data.SettingsRepository
import app.liseron.data.StatsRepository
import app.liseron.security.LockManager
import kotlinx.coroutines.flow.MutableSharedFlow

class AppContainer(private val context: Context) {
    val library = LibraryRepository(context)
    val settings = SettingsRepository(context)
    val lock = LockManager(context)
    val stats = StatsRepository(context)

    /** Volume key presses forwarded to the reader: true = next page, false = previous. */
    val pageKeys = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)

    @Volatile var readerActive = false

    /** Removes a book with everything the app knows about it. */
    fun delete(bookId: String) {
        library.delete(bookId)
        stats.remove(bookId)
    }

    /** Scans [folders] (all analysed folders by default), moving the found EPUBs if automatic organizing is on. */
    fun scan(folders: List<String> = settings.app.value.folders) {
        val s = settings.app.value
        library.scanFolders(folders, s.organizeFolder?.takeIf { s.autoOrganize }, scanAll = s.scanAllStorage)
    }
}

class LiseronApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as LiseronApp).container

/** Keeps access to a picked folder across restarts: read + write (needed to move files), else read only. */
fun Context.persistFolderAccess(uri: android.net.Uri) {
    val rw = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching { contentResolver.takePersistableUriPermission(uri, rw) }
        .recoverCatching { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
}
