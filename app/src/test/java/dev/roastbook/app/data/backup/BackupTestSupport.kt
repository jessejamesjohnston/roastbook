package dev.roastbook.app.data.backup

import android.content.Context
import java.io.File
import java.io.OutputStream

/** [BackupSink] over a plain directory, created if missing: the folder the tests back up into. */
class DirectorySink(private val dir: File) : BackupSink {
    init { dir.mkdirs() }
    override fun displayName(): String = dir.name
    override fun list(): List<BackupFile> = dir.listFiles()
        ?.filter { it.isFile }
        ?.map { f -> BackupFile(f.name, f.length(), f.lastModified()) { f.inputStream() } } ?: emptyList()
    override fun openForWrite(tempName: String): OutputStream = File(dir, tempName).outputStream()
    override fun finish(tempName: String, finalName: String): Boolean = File(dir, tempName).renameTo(File(dir, finalName))
    override fun delete(name: String): Boolean = File(dir, name).delete()
}

/**
 * True once a snapshot was adopted and no full restore has happened since (photos are thumbs only):
 * the marker [AutoBackupAdopter] leaves beside the snapshot.
 */
fun adoptedWithoutOriginals(context: Context): Boolean = File(AutoBackupAdopter.snapshotDir(context), "adopted").exists()
