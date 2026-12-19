package com.talhacloud.backup

import com.talhacloud.data.remote.UploadErrorMapper
import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupPermissions
import com.talhacloud.domain.backup.ContactData
import com.talhacloud.domain.backup.DocumentTypes
import com.talhacloud.domain.backup.DuplicateDetector
import com.talhacloud.domain.backup.FileBackupStatus
import com.talhacloud.domain.backup.RetryPolicy
import com.talhacloud.domain.backup.Sha256
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.backup.VCardBuilder
import com.talhacloud.domain.model.BackupCategoryType
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Sha256Test {
    @Test fun knownVector_abc() = assertEquals(
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Sha256.ofBytes("abc".toByteArray()),
    )

    @Test fun emptyInput() {
        val r = Sha256.digest(ByteArrayInputStream(ByteArray(0)))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", r.sha256)
        assertEquals(0L, r.bytes)
    }

    @Test fun streamingMatchesOneShot_andCountsBytes() {
        val data = ByteArray(300_000) { (it % 251).toByte() }
        val r = Sha256.digest(ByteArrayInputStream(data))
        assertEquals(Sha256.ofBytes(data), r.sha256)
        assertEquals(300_000L, r.bytes)
    }

    @Test fun differentContent_differentHash() =
        assertFalse(Sha256.ofBytes("a".toByteArray()) == Sha256.ofBytes("b".toByteArray()))
}

class DuplicateDetectorTest {
    private fun file(id: Long = 1, status: FileBackupStatus = FileBackupStatus.PENDING, sha: String? = null, drive: String? = null,
                     size: Long = 10, modified: Long = 5, bSize: Long? = null, bMod: Long? = null) =
        TrackedFile(id, "u$id", BackupCategoryType.DOCUMENTS, "same-name.txt", "text/plain", size, modified,
            sha256 = sha, driveFileId = drive, status = status, backedUpSize = bSize, backedUpModified = bMod)

    @Test fun unchangedByMetadata_whenSizeAndModifiedMatchLastBackup() =
        assertTrue(DuplicateDetector.isUnchanged(file(status = FileBackupStatus.COMPLETED, drive = "d", bSize = 10, bMod = 5)))

    @Test fun changedModifiedTime_isNotUnchanged() =
        assertFalse(DuplicateDetector.isUnchanged(file(status = FileBackupStatus.COMPLETED, drive = "d", bSize = 10, bMod = 4)))

    @Test fun neverBackedUp_isNotUnchanged() = assertFalse(DuplicateDetector.isUnchanged(file()))

    @Test fun sameHashAsOwnBackup_isUnchangedContent() {
        val d = DuplicateDetector.decide(file(status = FileBackupStatus.COMPLETED, sha = "h", drive = "d"), "h", null, 1)
        assertEquals(DuplicateDetector.Decision.UnchangedContent("d"), d)
    }

    @Test fun sameHashOnAnotherFile_isDuplicate_regardlessOfName() {
        val other = file(id = 2, status = FileBackupStatus.COMPLETED, sha = "h", drive = "dx")
        assertEquals(DuplicateDetector.Decision.DuplicateOf("dx"), DuplicateDetector.decide(file(), "h", other, 0))
    }

    @Test fun newContent_uploadsNew() =
        assertEquals(DuplicateDetector.Decision.Upload(null), DuplicateDetector.decide(file(), "h", null, 0))

    @Test fun changedContent_replacesOwnCopy_whenNotShared() {
        val f = file(status = FileBackupStatus.COMPLETED, sha = "old", drive = "d")
        assertEquals(DuplicateDetector.Decision.Upload("d"), DuplicateDetector.decide(f, "new", null, 1))
    }

    @Test fun changedContent_doesNotOverwriteSharedDriveFile() {
        val f = file(status = FileBackupStatus.COMPLETED, sha = "old", drive = "d")
        assertEquals(DuplicateDetector.Decision.Upload(null), DuplicateDetector.decide(f, "new", null, 2))
    }
}

class RetryPolicyTest {
    @Test fun backoffDoublesAndCaps() {
        assertEquals(2_000L, RetryPolicy.delayMillis(1))
        assertEquals(4_000L, RetryPolicy.delayMillis(2))
        assertEquals(30_000L, RetryPolicy.delayMillis(10))
    }

    @Test fun onlyRetryableErrors_andOnlyUpToMaxAttempts() {
        assertTrue(RetryPolicy.shouldRetry(BackupError.SERVER, 1))
        assertFalse(RetryPolicy.shouldRetry(BackupError.SERVER, RetryPolicy.MAX_ATTEMPTS))
        assertFalse(RetryPolicy.shouldRetry(BackupError.QUOTA_EXCEEDED, 1))
        assertFalse(RetryPolicy.shouldRetry(BackupError.FILE_UNAVAILABLE, 1))
    }
}

class UploadErrorMapperTest {
    @Test fun http401_isAuthExpired() = assertEquals(BackupError.AUTH_EXPIRED, UploadErrorMapper.fromHttp(401, null))
    @Test fun http403Quota() = assertEquals(BackupError.QUOTA_EXCEEDED, UploadErrorMapper.fromHttp(403, "storageQuotaExceeded"))
    @Test fun http403RateLimit_isServer() = assertEquals(BackupError.SERVER, UploadErrorMapper.fromHttp(403, "userRateLimitExceeded"))
    @Test fun http403Other_isPermission() = assertEquals(BackupError.PERMISSION_DENIED, UploadErrorMapper.fromHttp(403, "forbidden"))
    @Test fun http404_restartsSession() = assertEquals(BackupError.INTERRUPTED, UploadErrorMapper.fromHttp(404, null))
    @Test fun http5xx_isServer() = assertEquals(BackupError.SERVER, UploadErrorMapper.fromHttp(503, null))
    @Test fun unknownHost_isNoInternet() = assertEquals(BackupError.NO_INTERNET, UploadErrorMapper.fromIo(UnknownHostException()))
    @Test fun timeout_isNoInternet() = assertEquals(BackupError.NO_INTERNET, UploadErrorMapper.fromIo(SocketTimeoutException()))
    @Test fun otherIo_isInterrupted() = assertEquals(BackupError.INTERRUPTED, UploadErrorMapper.fromIo(IOException("reset")))
}

class BackupPermissionsTest {
    private val none: (String) -> Boolean = { false }

    @Test fun safCategoriesNeedNoPermission() {
        assertTrue(BackupPermissions.toRequest(BackupCategoryType.DOCUMENTS, 34).isEmpty())
        assertTrue(BackupPermissions.toRequest(BackupCategoryType.DOWNLOADS, 29).isEmpty())
        assertTrue(BackupPermissions.toRequest(BackupCategoryType.SELECTED_FOLDERS, 34).isEmpty())
    }

    @Test fun photosPermissionByApiLevel() {
        assertEquals(listOf(BackupPermissions.READ_EXTERNAL_STORAGE), BackupPermissions.toRequest(BackupCategoryType.PHOTOS, 29))
        assertEquals(listOf(BackupPermissions.READ_MEDIA_IMAGES), BackupPermissions.toRequest(BackupCategoryType.PHOTOS, 33))
        assertEquals(
            listOf(BackupPermissions.READ_MEDIA_IMAGES, BackupPermissions.READ_MEDIA_VISUAL_USER_SELECTED),
            BackupPermissions.toRequest(BackupCategoryType.PHOTOS, 34),
        )
    }

    @Test fun contactsNeedsReadContacts() =
        assertEquals(listOf(BackupPermissions.READ_CONTACTS), BackupPermissions.toRequest(BackupCategoryType.CONTACTS, 34))

    @Test fun selectedPhotosAccessCountsAsGrantedOnAndroid14() =
        assertTrue(BackupPermissions.isSatisfied(BackupCategoryType.PHOTOS, 34) { it == BackupPermissions.READ_MEDIA_VISUAL_USER_SELECTED })

    @Test fun deniedWhenNothingGranted() = assertFalse(BackupPermissions.isSatisfied(BackupCategoryType.VIDEOS, 33, none))

    @Test fun combinedRequestHasNoDuplicates_andSkipsGranted() {
        val req = BackupPermissions.toRequest(setOf(BackupCategoryType.PHOTOS, BackupCategoryType.VIDEOS, BackupCategoryType.CONTACTS), 29) {
            it == BackupPermissions.READ_CONTACTS
        }
        assertEquals(listOf(BackupPermissions.READ_EXTERNAL_STORAGE), req)
    }
}

class DocumentTypesTest {
    @Test fun commonDocuments() {
        listOf("a.pdf", "b.DOCX", "c.txt", "d.xlsx", "e.pptx").forEach { assertTrue(it, DocumentTypes.isDocument(it, null)) }
    }

    @Test fun mimeTypeCounts_whenExtensionMissing() = assertTrue(DocumentTypes.isDocument("scan", "application/pdf"))
    @Test fun imagesAndApksAreNotDocuments() {
        assertFalse(DocumentTypes.isDocument("a.jpg", "image/jpeg"))
        assertFalse(DocumentTypes.isDocument("a.apk", "application/vnd.android.package-archive"))
    }
}

class VCardBuilderTest {
    @Test fun buildsStandardVCard() {
        val text = VCardBuilder.build(
            listOf(ContactData("Ali Khan", "Khan", "Ali", phones = listOf("+92 300 1234567" to "CELL"), emails = listOf("ali@example.com"))),
        )
        assertTrue(text.startsWith("BEGIN:VCARD\r\nVERSION:3.0\r\n"))
        assertTrue(text.contains("FN:Ali Khan\r\n"))
        assertTrue(text.contains("N:Khan;Ali;;;\r\n"))
        assertTrue(text.contains("TEL;TYPE=CELL:+92 300 1234567\r\n"))
        assertTrue(text.contains("EMAIL;TYPE=INTERNET:ali@example.com\r\n"))
        assertTrue(text.endsWith("END:VCARD\r\n"))
    }

    @Test fun escapesSpecialCharacters() = assertEquals("a\\;b\\,c\\\\d\\nz", VCardBuilder.esc("a;b,c\\d\nz"))

    @Test fun longLinesAreFolded_atMost75Octets() {
        val text = VCardBuilder.build(listOf(ContactData("N", note = "x".repeat(300))))
        text.split("\r\n").forEach { assertTrue(it.toByteArray().size <= 75) }
    }

    @Test fun foldingNeverSplitsMultibyteCharacters() {
        val text = VCardBuilder.build(listOf(ContactData("N", note = "ا".repeat(100))))
        val unfolded = text.replace("\r\n ", "")
        assertTrue(unfolded.contains("NOTE:" + "ا".repeat(100)))
    }

    @Test fun emptyListGivesEmptyText() = assertEquals("", VCardBuilder.build(emptyList()))
    @Test fun invalidBirthdayIsDropped() =
        assertNull(VCardBuilder.build(listOf(ContactData("N", birthday = "--05-17"))).lines().firstOrNull { it.startsWith("BDAY") })
}
