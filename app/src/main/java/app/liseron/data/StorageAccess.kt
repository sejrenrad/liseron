package app.liseron.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

/**
 * "All files access" (MANAGE_EXTERNAL_STORAGE on Android 11+, storage permissions before):
 * lets the app read folders the system picker refuses (Download, storage root) like Lithium does.
 */
object StorageAccess {

    /** Runtime permissions needed before Android 11. */
    val legacyPermissions = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    val usesSettingsScreen get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun isGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else legacyPermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** System screen where the user switches "All files access" on for this app (Android 11+). */
    fun settingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))

    val downloads: File get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    /** Roots of the internal storage and of mounted SD cards. */
    fun storageRoots(context: Context): List<File> =
        context.getExternalFilesDirs(null).filterNotNull().mapNotNull { dir ->
            dir.absolutePath.substringBefore("/Android/data/", "").takeIf { it.isNotEmpty() }?.let(::File)
        }.distinctBy { it.absolutePath }

    /** Directory of a folder entry: a file:// path, or an external-storage SAF tree when it maps to a path. */
    fun folderFile(folder: String): File? {
        val uri = Uri.parse(folder)
        if (uri.scheme == "file") return uri.path?.let(::File)
        if (uri.authority != "com.android.externalstorage.documents") return null
        val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':', "")
        val root = if (volume == "primary") Environment.getExternalStorageDirectory() else File("/storage/$volume")
        return if (path.isEmpty()) root else File(root, path)
    }

    /** Every .epub under [dir], skipping hidden folders and Android/data|obb. */
    fun findEpubs(dir: File, maxDepth: Int = 16): List<File> {
        val out = mutableListOf<File>()
        fun walk(d: File, depth: Int) {
            if (depth > maxDepth) return
            val children = d.listFiles() ?: return
            for (c in children) {
                if (c.name.startsWith(".")) continue
                if (c.isDirectory) {
                    if (c.name == "Android" && depth == 0) continue
                    walk(c, depth + 1)
                } else if (c.name.endsWith(".epub", ignoreCase = true)) out += c
            }
        }
        walk(dir, 0)
        return out
    }
}
