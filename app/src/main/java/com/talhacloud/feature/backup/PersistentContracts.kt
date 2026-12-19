package com.talhacloud.feature.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts

private const val PERSIST_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION

/** Opens the file picker at [initial] and asks for access that survives app restarts. */
class PersistentOpenMultipleDocuments(private val initial: Uri? = null) : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addFlags(PERSIST_FLAGS).also {
            if (initial != null) it.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
        }
}

class PersistentOpenDocumentTree : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        super.createIntent(context, input).addFlags(PERSIST_FLAGS)
}

fun downloadsInitialUri(): Uri =
    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download")
