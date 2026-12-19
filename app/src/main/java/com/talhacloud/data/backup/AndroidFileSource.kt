package com.talhacloud.data.backup

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.talhacloud.core.database.dao.BackupSourceDao
import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupException
import com.talhacloud.domain.backup.BackupPermissions
import com.talhacloud.domain.backup.DocumentTypes
import com.talhacloud.domain.backup.FileSource
import com.talhacloud.domain.backup.PermissionChecker
import com.talhacloud.domain.backup.SourceFile
import com.talhacloud.domain.backup.Sha256
import com.talhacloud.domain.backup.VCardBuilder
import com.talhacloud.domain.model.BackupCategoryType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Photos/Videos: MediaStore (needs the media permission, or "selected photos" access on Android 14+).
 * Documents/Downloads/Selected folders: only what the user picked with the Storage Access Framework.
 * Contacts: exported to a VCF in this app's own cache, only after READ_CONTACTS is granted.
 * Nothing here can reach another app's private data.
 */
@Singleton
class AndroidFileSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissions: PermissionChecker,
    private val sources: BackupSourceDao,
    private val contacts: ContactsReader,
) : FileSource {

    private val resolver: ContentResolver get() = context.contentResolver

    override suspend fun scan(category: BackupCategoryType): List<SourceFile> = withContext(Dispatchers.IO) {
        when (category) {
            BackupCategoryType.PHOTOS -> scanMedia(category, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            BackupCategoryType.VIDEOS -> scanMedia(category, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            BackupCategoryType.CONTACTS -> scanContacts()
            BackupCategoryType.DOCUMENTS, BackupCategoryType.DOWNLOADS, BackupCategoryType.SELECTED_FOLDERS -> scanSaf(category)
        }
    }

    override fun open(uri: String): InputStream =
        resolver.openInputStream(Uri.parse(uri)) ?: throw java.io.FileNotFoundException(uri)

    // ---- MediaStore -------------------------------------------------------------------------

    private fun scanMedia(category: BackupCategoryType, collection: Uri): List<SourceFile> {
        if (!BackupPermissions.isSatisfied(category, permissions.sdkInt, permissions::isGranted)) {
            throw BackupException(BackupError.PERMISSION_DENIED)
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.MIME_TYPE,
        )
        val out = ArrayList<SourceFile>()
        try {
            resolver.query(collection, projection, null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    out += SourceFile(
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        category = category,
                        name = c.getString(1) ?: "media_$id",
                        mimeType = c.getString(4) ?: "application/octet-stream",
                        size = c.getLong(2),
                        lastModified = c.getLong(3) * 1000L,
                    )
                }
            }
        } catch (e: SecurityException) {
            throw BackupException(BackupError.PERMISSION_DENIED, null, e)
        }
        return out
    }

    // ---- Contacts ---------------------------------------------------------------------------

    private fun scanContacts(): List<SourceFile> {
        if (!BackupPermissions.isSatisfied(BackupCategoryType.CONTACTS, permissions.sdkInt, permissions::isGranted)) {
            throw BackupException(BackupError.PERMISSION_DENIED)
        }
        val list = try {
            contacts.readAll(resolver)
        } catch (e: SecurityException) {
            throw BackupException(BackupError.PERMISSION_DENIED, null, e)
        }
        val dir = File(context.cacheDir, "backup").apply { mkdirs() }
        val file = File(dir, VCF_NAME)
        if (list.isEmpty()) {
            file.delete()
            return emptyList()   // nothing to back up; handled as "No contacts found"
        }
        val bytes = VCardBuilder.build(list).toByteArray(Charsets.UTF_8)
        if (dir.usableSpace < bytes.size + MIN_FREE_BYTES) throw BackupException(BackupError.INSUFFICIENT_STORAGE)
        try {
            file.writeBytes(bytes)
        } catch (e: IOException) {
            val full = e.message?.contains("ENOSPC", true) == true || e.message?.contains("No space", true) == true
            throw BackupException(if (full) BackupError.INSUFFICIENT_STORAGE else BackupError.UNKNOWN, null, e)
        }
        // "Modified time" of a generated file is a fingerprint of its content, so unchanged contacts
        // look unchanged and edited contacts look modified.
        val fingerprint = Sha256.ofBytes(bytes).take(15).toLong(16)
        return listOf(
            SourceFile(
                uri = Uri.fromFile(file).toString(), category = BackupCategoryType.CONTACTS, name = VCF_NAME,
                mimeType = "text/x-vcard", size = bytes.size.toLong(), lastModified = fingerprint, itemCount = list.size,
            ),
        )
    }

    // ---- Storage Access Framework -----------------------------------------------------------

    private suspend fun scanSaf(category: BackupCategoryType): List<SourceFile> {
        val out = ArrayList<SourceFile>()
        val seen = HashSet<String>()
        for (source in sources.getByCategory(category.name)) {
            val uri = Uri.parse(source.uri)
            try {
                if (source.isTree) scanTree(uri, category, out, seen) else scanDocument(uri, category, out, seen)
            } catch (e: SecurityException) {
                // Access was revoked. Fail the whole scan so previously tracked files are NOT forgotten.
                throw BackupException(BackupError.PERMISSION_DENIED, source.displayName, e)
            } catch (e: IllegalArgumentException) {
                throw BackupException(BackupError.FILE_UNAVAILABLE, source.displayName, e)
            }
        }
        return out
    }

    private val docColumns = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    private fun accept(category: BackupCategoryType, name: String, mime: String): Boolean =
        category != BackupCategoryType.DOCUMENTS || DocumentTypes.isDocument(name, mime)

    private fun scanTree(tree: Uri, category: BackupCategoryType, out: MutableList<SourceFile>, seen: MutableSet<String>) {
        val stack = ArrayDeque<String>()
        stack.add(DocumentsContract.getTreeDocumentId(tree))
        var visited = 0
        while (stack.isNotEmpty() && visited++ < MAX_FOLDERS) {
            val parent = stack.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            resolver.query(children, docColumns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: "application/octet-stream"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        stack.add(docId)
                    } else if (accept(category, name, mime)) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString()
                        if (seen.add(uri)) out += SourceFile(uri, category, name, mime, c.getLong(3), c.getLong(4))
                    }
                }
            }
        }
    }

    private fun scanDocument(uri: Uri, category: BackupCategoryType, out: MutableList<SourceFile>, seen: MutableSet<String>) {
        resolver.query(uri, docColumns, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val name = c.getString(1) ?: return
                val mime = c.getString(2) ?: "application/octet-stream"
                if (mime != DocumentsContract.Document.MIME_TYPE_DIR && seen.add(uri.toString())) {
                    out += SourceFile(uri.toString(), category, name, mime, c.getLong(3), c.getLong(4))
                }
            }
        }
    }

    /** Display name for a picked file or folder. */
    fun displayNameOf(uri: Uri, isTree: Boolean): String {
        val target = if (isTree) {
            DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        } else uri
        return runCatching {
            resolver.query(target, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Selected"
    }

    private companion object {
        const val VCF_NAME = "contacts.vcf"
        const val MIN_FREE_BYTES = 1_048_576L
        const val MAX_FOLDERS = 20_000
    }
}
