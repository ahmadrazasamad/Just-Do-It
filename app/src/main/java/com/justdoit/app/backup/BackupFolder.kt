package com.justdoit.app.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** A file in the backup folder. */
data class FolderFile(val name: String, val uri: Uri)

/**
 * The backup folder the user picked with the system folder picker (Storage Access Framework).
 * The app keeps a persistable permission for it, so it can write there in the background, and
 * the files stay in shared storage when the app is uninstalled. Open, so the unit tests can use
 * a plain folder in its place.
 */
@Singleton
open class BackupFolder @Inject constructor(@ApplicationContext private val context: Context) {
    private val resolver = context.contentResolver

    /** Keeps read and write access to [tree] across restarts; lets go of the folder used before. */
    open fun take(tree: Uri, previous: Uri?) {
        resolver.takePersistableUriPermission(tree, FLAGS)
        if (previous != null && previous != tree) {
            try {
                resolver.releasePersistableUriPermission(previous, FLAGS)
            } catch (_: SecurityException) {
            }
        }
    }

    /** The app can still read and write [tree] (false after a reinstall or if access was removed). */
    open fun hasAccess(tree: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }

    /** The folder's name as the file manager shows it, e.g. "JustDoIt Backups". */
    open fun displayName(tree: Uri): String? = try {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    open fun files(tree: Uri): List<FolderFile> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val result = ArrayList<FolderFile>()
        resolver.query(children, columns, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                result += FolderFile(name, DocumentsContract.buildDocumentUriUsingTree(tree, id))
            }
        }
        return result
    }

    open fun create(tree: Uri, name: String): Uri {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return DocumentsContract.createDocument(resolver, parent, MIME_JSON, name)
            ?: throw IllegalStateException("Couldn't create $name")
    }

    open fun delete(file: Uri): Boolean = try {
        DocumentsContract.deleteDocument(resolver, file)
    } catch (_: Exception) {
        false
    }

    companion object {
        const val MIME_JSON = "application/json"
        private const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
