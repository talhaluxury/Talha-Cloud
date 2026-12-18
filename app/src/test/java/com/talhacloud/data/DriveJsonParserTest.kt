package com.talhacloud.data

import com.talhacloud.data.remote.DriveErrorMapper
import com.talhacloud.data.remote.DriveJsonParser
import com.talhacloud.domain.model.DriveError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveJsonParserTest {
    @Test fun parseAbout_readsEmailAndStringQuotas() {
        val about = DriveJsonParser.parseAbout(
            """{"user":{"displayName":"Talha","emailAddress":"talha@example.com"},"storageQuota":{"limit":"16106127360","usage":"1073741824"}}""",
        )
        assertEquals("talha@example.com", about.userEmail)
        assertEquals(16106127360L, about.storageQuota?.limit)
        assertEquals(1073741824L, about.storageQuota?.usage)
    }

    @Test fun parseAbout_unlimitedPlan_hasNoLimit() {
        val about = DriveJsonParser.parseAbout("""{"storageQuota":{"usage":"5"}}""")
        assertNull(about.storageQuota?.limit)
        assertEquals(5L, about.storageQuota?.usage)
        assertNull(about.userEmail)
    }

    @Test fun parseAbout_missingEverything_isAllNull() {
        val about = DriveJsonParser.parseAbout("{}")
        assertNull(about.userEmail)
        assertNull(about.storageQuota)
    }

    @Test fun parseFileList_readsFolders_andSkipsBrokenEntries() {
        val list = DriveJsonParser.parseFileList(
            """{"files":[{"id":"a","name":"Talha Cloud Backups","mimeType":"application/vnd.google-apps.folder","trashed":false},{"name":"no id"}]}""",
        )
        assertEquals(1, list.size)
        assertEquals("a", list[0].id)
    }

    @Test fun parseFileList_noFilesKey_isEmpty() {
        assertTrue(DriveJsonParser.parseFileList("{}").isEmpty())
    }

    @Test fun parseErrorReason_extractsReason() {
        val body = """{"error":{"code":403,"message":"x","errors":[{"reason":"accessNotConfigured"}]}}"""
        assertEquals("accessNotConfigured", DriveJsonParser.parseErrorReason(body))
        assertNull(DriveJsonParser.parseErrorReason("not json"))
        assertNull(DriveJsonParser.parseErrorReason(null))
    }

    @Test fun httpErrors_mapToTypedErrors() {
        assertEquals(DriveError.AuthExpired, DriveErrorMapper.fromHttp(401, null))
        assertEquals(DriveError.ApiNotEnabled, DriveErrorMapper.fromHttp(403, "accessNotConfigured"))
        assertEquals(DriveError.RateLimited, DriveErrorMapper.fromHttp(403, "userRateLimitExceeded"))
        assertEquals(DriveError.PermissionDenied, DriveErrorMapper.fromHttp(403, "insufficientPermissions"))
        assertEquals(DriveError.RateLimited, DriveErrorMapper.fromHttp(429, null))
        assertEquals(DriveError.ServiceUnavailable, DriveErrorMapper.fromHttp(503, null))
        assertEquals(DriveError.Unknown, DriveErrorMapper.fromHttp(400, null))
    }

    @Test fun googleAuthStatusCodes_mapToTypedErrors() {
        assertEquals(DriveError.ConfigurationError, DriveErrorMapper.fromAuthStatusCode(10))
        assertEquals(DriveError.NetworkUnavailable, DriveErrorMapper.fromAuthStatusCode(7))
        assertEquals(DriveError.Unknown, DriveErrorMapper.fromAuthStatusCode(8))
    }
}
