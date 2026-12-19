package com.talhacloud.mydrive

import com.talhacloud.data.mydrive.MyDriveErrorMapper
import com.talhacloud.data.mydrive.MyDriveHttpException
import com.talhacloud.data.mydrive.MyDriveParser
import com.talhacloud.data.mydrive.MyDriveQueryBuilder
import com.talhacloud.data.mydrive.MyDriveRepositoryImpl
import com.talhacloud.data.mydrive.ThumbnailLoader
import com.talhacloud.data.remote.AuthorizerStep
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.mydrive.DriveKind
import com.talhacloud.domain.mydrive.DrivePage
import com.talhacloud.domain.mydrive.MyDriveAuthOutcome
import com.talhacloud.domain.mydrive.MyDriveError
import com.talhacloud.domain.mydrive.MyDriveResult
import com.talhacloud.domain.mydrive.MyDriveSort
import com.talhacloud.domain.mydrive.PreviewKind
import com.talhacloud.feature.mydrive.MyDriveAccess
import com.talhacloud.feature.mydrive.MyDriveEffect
import com.talhacloud.feature.mydrive.MyDriveViewModel
import com.talhacloud.testutil.MainDispatcherRule
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MyDriveQueryTest {
    @Test fun browsingQueriesOneFolder_andHidesTrash() =
        assertEquals("'abc' in parents and trashed = false", MyDriveQueryBuilder.query("abc", null))

    @Test fun searchQueriesWholeDrive_trimmedAndEscaped() =
        assertEquals("name contains 'o\\'brien \\\\ x' and trashed = false", MyDriveQueryBuilder.query("abc", "  o'brien \\ x "))

    @Test fun blankSearchFallsBackToFolder() =
        assertEquals("'root' in parents and trashed = false", MyDriveQueryBuilder.query("root", "  "))

    @Test fun sortOrdersKeepFoldersFirst() {
        assertEquals("folder,name_natural", MyDriveQueryBuilder.orderBy(MyDriveSort.NAME))
        assertEquals("folder,modifiedTime desc", MyDriveQueryBuilder.orderBy(MyDriveSort.MODIFIED))
        assertEquals("folder,quotaBytesUsed desc", MyDriveQueryBuilder.orderBy(MyDriveSort.SIZE))
    }
}

class MyDriveParserTest {
    @Test fun parsesRealisticListResponse() {
        val page = MyDriveParser.parseList(
            """{"nextPageToken":"NEXT","files":[
              {"id":"1","name":"Trip","mimeType":"application/vnd.google-apps.folder","modifiedTime":"2024-05-01T10:00:00.000Z"},
              {"id":"2","name":"a.pdf","mimeType":"application/pdf","size":"2048","modifiedTime":"2024-05-02T10:00:00.000Z","thumbnailLink":"https://lh3.googleusercontent.com/x"}]}""",
        )
        assertEquals("NEXT", page.nextPageToken)
        assertTrue(page.items[0].isFolder)
        assertEquals(2048L, page.items[1].sizeBytes)
        assertEquals(1714644000000L, page.items[1].modifiedAtMillis)
        assertEquals("https://lh3.googleusercontent.com/x", page.items[1].thumbnailUrl)
        assertNull(page.items[0].sizeBytes)
    }

    @Test fun emptyFolder_hasNoItemsAndNoNextPage() {
        val page = MyDriveParser.parseList("""{"files":[]}""")
        assertTrue(page.items.isEmpty()); assertNull(page.nextPageToken)
    }

    @Test fun parsesAccountEmail() = assertEquals("me@x.com", MyDriveParser.parseEmail("""{"user":{"emailAddress":"me@x.com"}}"""))
}

class MyDriveModelsTest {
    @Test fun kindsAndPreviewability() {
        assertEquals(DriveKind.FOLDER, folder("1", "f").kind)
        assertTrue(file("2", "a.png", "image/png").isPreviewable)
        assertTrue(file("3", "a.pdf", "application/pdf").isPreviewable)
        assertFalse(file("4", "a.zip", "application/zip").isPreviewable)
    }

    @Test fun googleDocsAreExportedToPdf_andNamedAccordingly() {
        val doc = file("5", "Notes", "application/vnd.google-apps.document")
        assertTrue(doc.isDownloadable)
        assertEquals("Notes.pdf", doc.downloadFileName)
        assertEquals("application/pdf", doc.downloadMimeType)
    }

    @Test fun googleFormsCannotBeDownloaded() = assertFalse(file("6", "Form", "application/vnd.google-apps.form").isDownloadable)
    @Test fun foldersCannotBeDownloaded() = assertFalse(folder("7", "F").isDownloadable)
}

class MyDriveErrorMapperTest {
    @Test fun statuses() {
        assertEquals(MyDriveError.AUTH_EXPIRED, MyDriveErrorMapper.fromHttp(401, null))
        assertEquals(MyDriveError.NOT_DOWNLOADABLE, MyDriveErrorMapper.fromHttp(403, "cannotDownloadFile"))
        assertEquals(MyDriveError.NOT_AUTHORIZED, MyDriveErrorMapper.fromHttp(403, "insufficientPermissions"))
        assertEquals(MyDriveError.NOT_FOUND, MyDriveErrorMapper.fromHttp(404, null))
        assertEquals(MyDriveError.SERVER, MyDriveErrorMapper.fromHttp(503, null))
        assertEquals(MyDriveError.NO_INTERNET, MyDriveErrorMapper.fromIo(java.net.UnknownHostException()))
    }

    @Test fun thumbnailsOnlyFromGoogleHttps() {
        assertTrue(ThumbnailLoader.isAllowed("https://lh3.googleusercontent.com/abc=s220"))
        assertFalse(ThumbnailLoader.isAllowed("http://lh3.googleusercontent.com/abc"))
        assertFalse(ThumbnailLoader.isAllowed("https://evil.example.com/abc"))
        assertFalse(ThumbnailLoader.isAllowed("https://googleusercontent.com.evil.com/a"))
    }
}

class MyDriveRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun repo(store: FakeAccessStore, auth: FakeAuthorizer, remote: FakeRemote, files: FakeFiles = FakeFiles(tmp.root)) =
        MyDriveRepositoryImpl(files, auth, remote, store)

    @Test fun neverContactsGoogle_beforeTheUserOptsIn() = runTest {
        val auth = FakeAuthorizer(); val remote = FakeRemote()
        val r = repo(FakeAccessStore(enabled = false), auth, remote)
        assertEquals(MyDriveResult.Failure(MyDriveError.NOT_AUTHORIZED), r.list("root", null, MyDriveSort.NAME, null))
        assertEquals(0, auth.authorizeCalls)
        assertTrue(remote.listCalls.isEmpty())
    }

    @Test fun consentIsOnlyRequestedByAuthorize_andSetsOptIn() = runTest {
        val auth = FakeAuthorizer(); val store = FakeAccessStore()
        val r = repo(store, auth, FakeRemote())
        assertTrue(r.authorize() is MyDriveAuthOutcome.ConsentRequired)
        assertFalse(store.enabled)
        assertEquals(MyDriveAuthOutcome.Granted, r.completeAuthorization(ConsentResponse(-1, null)))
        assertTrue(store.enabled)
    }

    @Test fun listsRealPages_withPageTokens() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val remote = FakeRemote().apply {
            pages[null] = DrivePage(listOf(folder("f", "Folder")), "p2")
            pages["p2"] = DrivePage(listOf(file("a", "a.txt")), null)
        }
        val r = repo(FakeAccessStore(true), auth, remote)
        assertEquals("p2", (r.list("root", null, MyDriveSort.NAME, null) as MyDriveResult.Success).value.nextPageToken)
        assertEquals("a", (r.list("root", null, MyDriveSort.NAME, "p2") as MyDriveResult.Success).value.items.single().id)
    }

    @Test fun expiredToken_isRefreshedOnce_thenSucceeds() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val remote = FakeRemote().apply { failWith = MyDriveHttpException(401, null); failTimes = 1 }
        val r = repo(FakeAccessStore(true), auth, remote)
        assertTrue(r.list("root", null, MyDriveSort.NAME, null) is MyDriveResult.Success)
        assertEquals(2, auth.authorizeCalls)
    }

    @Test fun persistentAuthFailure_reportsAuthExpired() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val remote = FakeRemote().apply { failWith = MyDriveHttpException(401, null); failTimes = 5 }
        assertEquals(MyDriveResult.Failure(MyDriveError.AUTH_EXPIRED), repo(FakeAccessStore(true), auth, remote).list("root", null, MyDriveSort.NAME, null))
    }

    @Test fun revokedConsent_reportsNotAuthorized_withoutLaunchingConsent() = runTest {
        val auth = FakeAuthorizer()   // authorize() answers ConsentRequired
        val r = repo(FakeAccessStore(true), auth, FakeRemote())
        assertEquals(MyDriveResult.Failure(MyDriveError.NOT_AUTHORIZED), r.checkAccess())
    }

    @Test fun downloadWritesRealBytes_andCleansUpOnFailure() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val remote = FakeRemote(); val files = FakeFiles(tmp.root)
        val r = repo(FakeAccessStore(true), auth, remote, files)
        assertTrue(r.downloadTo(file("a", "a.txt"), "content://dest/1") {} is MyDriveResult.Success)
        assertEquals("file-bytes", files.outputs.getValue("content://dest/1").toString())
        remote.failWith = MyDriveHttpException(404, null); remote.failTimes = 1
        assertEquals(MyDriveResult.Failure(MyDriveError.NOT_FOUND), r.downloadTo(file("b", "b.txt"), "content://dest/2") {})
        assertEquals(listOf("content://dest/2"), files.deleted)
    }

    @Test fun foldersAndForms_areNotDownloadable() = runTest {
        val r = repo(FakeAccessStore(true), FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }, FakeRemote())
        assertEquals(MyDriveResult.Failure(MyDriveError.NOT_DOWNLOADABLE), r.downloadTo(folder("f", "F"), "content://x") {})
    }

    @Test fun previewDownloadsToCache_andRespectsSizeLimit() = runTest {
        val r = repo(FakeAccessStore(true), FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }, FakeRemote())
        val ok = r.fetchPreview(file("img1", "a.png", "image/png", 100)) as MyDriveResult.Success
        assertEquals(PreviewKind.IMAGE, ok.value.kind)
        assertEquals("file-bytes", File(ok.value.path).readText())
        assertEquals(MyDriveResult.Failure(MyDriveError.TOO_LARGE), r.fetchPreview(file("big", "b.png", "image/png", 500L * 1024 * 1024)))
        assertEquals(MyDriveResult.Failure(MyDriveError.NOT_DOWNLOADABLE), r.fetchPreview(file("z", "a.zip", "application/zip")))
        r.clearPreviewCache()
        assertFalse(File(ok.value.path).exists())
    }

    @Test fun turnOff_forgetsOptIn_andNextCallDoesNotTalkToGoogle() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }; val store = FakeAccessStore(true)
        val r = repo(store, auth, FakeRemote())
        r.list("root", null, MyDriveSort.NAME, null)
        val calls = auth.authorizeCalls
        r.turnOff()
        assertFalse(store.enabled)
        assertEquals(MyDriveResult.Failure(MyDriveError.NOT_AUTHORIZED), r.list("root", null, MyDriveSort.NAME, null))
        assertEquals(calls, auth.authorizeCalls)
    }

    @Test fun networkFailure_isReportedAsNoInternet() = runTest {
        val remote = object : com.talhacloud.data.mydrive.MyDriveRemote by FakeRemote() {
            override suspend fun list(token: String, folderId: String, search: String?, sort: MyDriveSort, pageToken: String?): DrivePage =
                throw java.net.UnknownHostException()
        }
        val r = MyDriveRepositoryImpl(FakeFiles(tmp.root), FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }, remote, FakeAccessStore(true))
        assertEquals(MyDriveResult.Failure(MyDriveError.NO_INTERNET), r.list("root", null, MyDriveSort.NAME, null))
    }
}

class MyDriveViewModelTest {
    @get:Rule val mainRule = MainDispatcherRule()
    @get:Rule val tmp = TemporaryFolder()

    private fun build(enabled: Boolean, remote: FakeRemote = FakeRemote(), auth: FakeAuthorizer = FakeAuthorizer()): Triple<MyDriveViewModel, FakeRemote, FakeAuthorizer> {
        val repo = MyDriveRepositoryImpl(FakeFiles(tmp.root), auth, remote, FakeAccessStore(enabled))
        return Triple(MyDriveViewModel(repo, ThumbnailLoader()), remote, auth)
    }

    @Test fun beforeOptIn_showsAllowCard_andDoesNotTouchGoogle() = runTest {
        val (vm, remote, auth) = build(enabled = false)
        assertEquals(MyDriveAccess.NOT_ALLOWED, vm.uiState.first { it.access != MyDriveAccess.CHECKING }.access)
        assertEquals(0, auth.authorizeCalls)
        assertTrue(remote.listCalls.isEmpty())
    }

    @Test fun tappingAllow_launchesConsent_thenLoadsRealFiles() = runTest {
        val auth = FakeAuthorizer()
        val remote = FakeRemote().apply { pages[null] = DrivePage(listOf(folder("f", "Trip"), file("a", "a.txt")), null) }
        val (vm, _, _) = build(false, remote, auth)
        vm.onAllowClicked()
        assertTrue(vm.effects.first() is MyDriveEffect.LaunchConsent)
        auth.next = AuthorizerStep.Token("t")
        vm.onConsentResult(ConsentResponse(-1, null))
        val state = vm.uiState.first { it.access == MyDriveAccess.ALLOWED && it.items.isNotEmpty() }
        assertEquals(listOf("f", "a"), state.items.map { it.id })
        assertEquals("me@example.com", state.account)
    }

    @Test fun openingFolder_andBack_navigatesRealFolders() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val remote = FakeRemote().apply { pages[null] = DrivePage(listOf(folder("f", "Trip")), null) }
        val (vm, _, _) = build(true, remote, auth)
        val root = vm.uiState.first { it.items.isNotEmpty() }
        vm.onItemClicked(root.items.first())
        assertEquals("f", vm.uiState.value.currentFolderId)
        assertEquals("f", remote.listCalls.last().first)
        assertTrue(vm.onBack())
        assertEquals("root", vm.uiState.value.currentFolderId)
        assertFalse(vm.onBack())
    }

    @Test fun pagination_appendsWithoutDuplicates() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val remote = FakeRemote().apply {
            pages[null] = DrivePage(listOf(file("1", "1")), "p2")
            pages["p2"] = DrivePage(listOf(file("1", "1"), file("2", "2")), null)
        }
        val (vm, _, _) = build(true, remote, auth)
        vm.uiState.first { it.items.isNotEmpty() }
        vm.loadMore()
        assertEquals(listOf("1", "2"), vm.uiState.value.items.map { it.id })
        assertNull(vm.uiState.value.nextPageToken)
    }

    @Test fun search_isDebounced_andQueriesWholeDrive() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val (vm, remote, _) = build(true, FakeRemote(), auth)
        vm.uiState.first { it.access == MyDriveAccess.ALLOWED }
        advanceUntilIdle()
        val before = remote.listCalls.size
        vm.onQueryChanged("r"); vm.onQueryChanged("re"); vm.onQueryChanged("report")
        assertEquals(before, remote.listCalls.size)
        advanceTimeBy(500)
        assertEquals(before + 1, remote.listCalls.size)
        assertEquals("report", remote.listCalls.last().second)
    }

    @Test fun emptyFolder_showsNoItemsAndNoError() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val (vm, _, _) = build(true, FakeRemote(), auth)
        val s = vm.uiState.first { it.access == MyDriveAccess.ALLOWED && !it.isLoading }
        assertTrue(s.items.isEmpty()); assertNull(s.error)
    }

    @Test fun expiredAuthentication_returnsToAllowCard_withReason() = runTest {
        val auth = FakeAuthorizer().apply { next = AuthorizerStep.Token("t") }
        val remote = FakeRemote().apply { failWith = MyDriveHttpException(401, null); failTimes = 99 }
        val (vm, _, _) = build(true, remote, auth)
        val s = vm.uiState.first { it.access == MyDriveAccess.NOT_ALLOWED }
        assertEquals(MyDriveError.AUTH_EXPIRED, s.error)
    }
}
