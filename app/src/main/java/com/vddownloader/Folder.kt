package com.vddownloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

// The folder the user picked for downloads. None picked means Movies or Music/VDDownloader
object Folder {
    private const val PREFS = "vd_settings"
    private const val KEY = "folder"
    private const val ACCESS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // Remembers the folder and keeps access to it after the app is closed
    fun set(context: Context, tree: Uri) {
        context.contentResolver.takePersistableUriPermission(tree, ACCESS)
        prefs(context).edit().putString(KEY, tree.toString()).apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    fun get(context: Context): Uri? = prefs(context).getString(KEY, null)?.let { Uri.parse(it) }

    // Short name shown in Settings
    fun label(context: Context): String {
        val tree = get(context)
            ?: return Lang.t("Default: Movies and Music", "ដើម៖ Movies និង Music")
        return DocumentsContract.getTreeDocumentId(tree).substringAfter(':').ifEmpty { "/" }
    }

    // Copies the file into the picked folder. Null means it did not work
    fun save(context: Context, file: File, mime: String): Uri? {
        val tree = get(context) ?: return null
        val resolver = context.contentResolver
        var created: Uri? = null
        return try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(
                tree, DocumentsContract.getTreeDocumentId(tree)
            )
            val uri = DocumentsContract.createDocument(resolver, parent, mime, file.name)
                ?: return null
            created = uri
            val out = resolver.openOutputStream(uri) ?: throw IllegalStateException()
            out.use { o ->
                file.inputStream().use { input -> input.copyTo(o) }
            }
            uri
        } catch (e: Exception) {
            // Remove the half written file, if there is one
            created?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
            null
        }
    }
}
