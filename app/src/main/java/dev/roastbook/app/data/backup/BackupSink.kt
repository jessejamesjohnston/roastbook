package dev.roastbook.app.data.backup

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream
import java.io.OutputStream

/** One existing backup in the destination folder. */
data class BackupFile(val name: String, val size: Long, val lastModified: Long, val open: () -> InputStream?)

/**
 * Where zips go. Production is a Storage Access Framework tree the user picked once; tests use a
 * plain directory. Writes go to a temporary name and are renamed when complete, so a cloud
 * provider watching the folder only ever uploads finished files.
 */
interface BackupSink {
    fun list(): List<BackupFile>
    fun openForWrite(tempName: String): OutputStream
    /**
     * Renames the completed temp file. Returns false if it did not end up under [finalName] this time
     * (the temp name then stays); throws [BackupFolderRefused] if this folder never will do it, and
     * [BackupUnconfirmed] if it may have worked.
     */
    fun finish(tempName: String, finalName: String): Boolean
    fun delete(name: String): Boolean
    fun displayName(): String?
    /** The picked folder this sink writes to, when it is one (the stored backup folder). */
    val folderUri: String? get() = null
    /** True only when it is certain that the folder no longer exists; silence is never proof. */
    fun isDeleted(): Boolean = false
}

/**
 * [BackupSink] over a Storage Access Framework tree the user picked. [finish] reports success only
 * when this run's own document now carries the final name, not merely when some file has it.
 */
class SafSink(private val context: Context, private val tree: Uri) : BackupSink {
    private val dir: DocumentFile get() = DocumentFile.fromTreeUri(context, tree) ?: error("Backup folder is not reachable")
    /** The document each temp name was created as: providers may alter the display name (e.g. append an extension). */
    private val inFlight = mutableMapOf<String, DocumentFile>()
    override val folderUri: String get() = tree.toString()

    override fun displayName(): String? = runCatching { dir.name }.getOrNull()

    /**
     * Only this device's own storage can be believed. It is there whenever the app runs, so when its
     * provider is up and doesn't know the folder, the folder was deleted. Every other storage app gives
     * the same answer, nothing, for a deleted folder as for one it can't look up at the moment: offline,
     * signed out, starting again, a card that was taken out.
     */
    override fun isDeleted(): Boolean {
        val id = DocumentsContract.getTreeDocumentId(tree)
        if (tree.authority != DEVICE_STORAGE || !id.startsWith(BUILT_IN_VOLUME)) return false
        // For a moment after Android's media service restarts, everything on the storage looks missing.
        if (!Environment.getExternalStorageDirectory().exists()) return false
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, id)
        return runCatching {
            context.contentResolver.acquireUnstableContentProviderClient(folder)?.use { provider ->
                val rows = provider.query(folder, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                rows?.use { it.count } ?: 0
            }
        }.getOrNull() == 0
    }

    override fun list(): List<BackupFile> = dir.listFiles().filter { it.isFile }.map { f ->
        BackupFile(f.name ?: "", f.length(), f.lastModified()) { context.contentResolver.openInputStream(f.uri) }
    }

    override fun openForWrite(tempName: String): OutputStream {
        dir.findFile(tempName)?.delete()
        // octet-stream, not application/zip: the local-storage provider appends the MIME type's
        // extension to a name that lacks it, so "x.zip.tmp" would become "x.zip.tmp.zip".
        val doc = dir.createFile("application/octet-stream", tempName) ?: error("Could not create a file in the backup folder")
        inFlight[tempName] = doc
        return context.contentResolver.openOutputStream(doc.uri, "w") ?: error("Could not open the backup file for writing")
    }

    override fun finish(tempName: String, finalName: String): Boolean {
        val tmp = inFlight[tempName] ?: dir.findFile(tempName) ?: return false
        // A rename keeps the document URI (confirmed on a device), and a cloud provider uploads the
        // finished file once rather than the partial one.
        val before = nameOf(tmp.uri)
        val renamed = try {
            DocumentsContract.renameDocument(context.contentResolver, tmp.uri, finalName)
        } catch (e: UnsupportedOperationException) {
            // How Android's DocumentsProvider says that a storage app has no renaming at all.
            throw BackupFolderRefused(finalName, e)
        } catch (e: Exception) {
            Log.w(TAG, "rename to $finalName failed", e)
            null
        }
        // Success means OUR document now carries the final name. Another file that happens to have
        // that name (a synced copy from another device) is not proof, and a refused rename leaves
        // ours under the temp name.
        // A provider that can't report the name falls back to identity: the provider said it renamed,
        // or the file under the final name is our document (rename kept its URI).
        val name = nameOf(renamed ?: tmp.uri)
        // Renamed, but to something else: this storage app changes the names it is given (it adds an
        // extension, say), so no backup here would ever be recognized. The name it had before means
        // only that the new one doesn't show yet.
        if (renamed != null && name != null && before != null && name != finalName) {
            throw if (name == before) BackupUnconfirmed(finalName) else BackupFolderRefused(finalName)
        }
        val landed = if (name != null) name == finalName else renamed != null || dir.findFile(finalName)?.uri == tmp.uri
        if (landed) inFlight.remove(tempName)
        return landed
    }

    private fun nameOf(document: Uri): String? = runCatching { DocumentFile.fromSingleUri(context, document)?.name }.getOrNull()

    /** Deletes the document created for [name] when we made it in this run (its display name may differ), else by name. */
    override fun delete(name: String): Boolean = (inFlight.remove(name) ?: dir.findFile(name))?.delete() ?: false

    private companion object {
        const val TAG = "Backup"
        /** Android's provider for the device's storage, SD cards and USB drives, and its name for the built-in part. */
        const val DEVICE_STORAGE = "com.android.externalstorage.documents"
        const val BUILT_IN_VOLUME = "primary:"
    }
}
