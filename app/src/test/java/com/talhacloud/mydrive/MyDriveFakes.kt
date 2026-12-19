package com.talhacloud.mydrive

import com.talhacloud.data.mydrive.MyDriveAuthorizer
import com.talhacloud.data.mydrive.MyDriveHttpException
import com.talhacloud.data.mydrive.MyDriveRemote
import com.talhacloud.data.remote.AuthorizerStep
import com.talhacloud.domain.model.ConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.mydrive.DriveItem
import com.talhacloud.domain.mydrive.DrivePage
import com.talhacloud.domain.mydrive.MyDriveAccessStore
import com.talhacloud.domain.mydrive.MyDriveFiles
import com.talhacloud.domain.mydrive.MyDriveSort
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

object FakeConsent : ConsentRequest

fun folder(id: String, name: String) = DriveItem(id, name, DriveItem.FOLDER_MIME, null, 1L, null)
fun file(id: String, name: String, mime: String = "text/plain", size: Long? = 10) = DriveItem(id, name, mime, size, 2L, null)

class FakeAccessStore(var enabled: Boolean = false) : MyDriveAccessStore {
    override suspend fun isEnabled() = enabled
    override suspend fun setEnabled(enabled: Boolean) { this.enabled = enabled }
}

class FakeAuthorizer : MyDriveAuthorizer {
    var authorizeCalls = 0
    var next: AuthorizerStep = AuthorizerStep.ConsentRequired(FakeConsent)
    var afterConsent: AuthorizerStep = AuthorizerStep.Token("token-1")
    override suspend fun authorize(): AuthorizerStep { authorizeCalls++; return next }
    override suspend fun completeConsent(response: ConsentResponse): AuthorizerStep = afterConsent
}

class FakeFiles(val dir: File) : MyDriveFiles {
    val outputs = mutableMapOf<String, ByteArrayOutputStream>()
    val deleted = mutableListOf<String>()
    override fun previewDir() = File(dir, "preview")
    override fun openOutput(uri: String): OutputStream = ByteArrayOutputStream().also { outputs[uri] = it }
    override fun deleteDocument(uri: String) { deleted += uri }
}

class FakeRemote : MyDriveRemote {
    val pages = mutableMapOf<String?, DrivePage>()          // by page token
    val listCalls = mutableListOf<Triple<String, String?, String?>>()   // folder, search, pageToken
    var failWith: MyDriveHttpException? = null
    var failTimes = 0
    var content = "file-bytes"
    val tokensSeen = mutableListOf<String>()
    var email: String? = "me@example.com"

    private fun maybeFail() {
        val f = failWith
        if (f != null && failTimes > 0) { failTimes--; throw f }
    }

    override suspend fun accountEmail(token: String): String? { tokensSeen += token; maybeFail(); return email }

    override suspend fun list(token: String, folderId: String, search: String?, sort: MyDriveSort, pageToken: String?): DrivePage {
        tokensSeen += token
        listCalls += Triple(folderId, search, pageToken)
        maybeFail()
        return pages[pageToken] ?: DrivePage(emptyList(), null)
    }

    override suspend fun download(token: String, fileId: String, exportMime: String?, out: OutputStream, maxBytes: Long?, onBytes: (Long) -> Unit) {
        maybeFail()
        val bytes = content.toByteArray()
        if (maxBytes != null && bytes.size > maxBytes) throw com.talhacloud.data.mydrive.MyDriveTooLargeException()
        out.write(bytes)
        onBytes(bytes.size.toLong())
    }
}
