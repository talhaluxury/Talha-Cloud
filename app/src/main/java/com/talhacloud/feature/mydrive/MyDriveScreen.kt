package com.talhacloud.feature.mydrive

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.talhacloud.R
import com.talhacloud.core.common.formatBytes
import com.talhacloud.core.common.formatTimestamp
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.GlassCard
import com.talhacloud.core.designsystem.GradientButton
import com.talhacloud.core.designsystem.PurpleLight
import com.talhacloud.core.designsystem.ScreenTitle
import com.talhacloud.core.designsystem.SecondaryButton
import com.talhacloud.core.designsystem.TalhaShapes
import com.talhacloud.core.designsystem.TextPrimary
import com.talhacloud.core.designsystem.TextSecondary
import com.talhacloud.data.remote.IntentSenderConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.mydrive.DriveItem
import com.talhacloud.domain.mydrive.DriveKind
import com.talhacloud.domain.mydrive.MyDriveError
import com.talhacloud.domain.mydrive.MyDriveSort
import com.talhacloud.domain.mydrive.PreviewKind
import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Lets the user choose where a downloaded file is saved (works on every Android version, no storage permission). */
class CreateDocumentWithMime : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.second)
            .putExtra(Intent.EXTRA_TITLE, input.first)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
}

@Composable
fun MyDriveRoute(onBack: () -> Unit, viewModel: MyDriveViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        viewModel.onConsentResult(ConsentResponse(result.resultCode, result.data))
    }
    val saveLauncher = rememberLauncherForActivityResult(CreateDocumentWithMime()) { uri -> viewModel.onDestinationPicked(uri?.toString()) }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is MyDriveEffect.LaunchConsent -> {
                    val pending = (effect.request as? IntentSenderConsentRequest)?.pendingIntent
                    if (pending != null) consentLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                }
                is MyDriveEffect.PickDestination -> saveLauncher.launch(effect.fileName to effect.mimeType)
            }
        }
    }
    BackHandler { if (!viewModel.onBack()) onBack() }
    MyDriveScreen(
        state = state,
        onBack = { if (!viewModel.onBack()) onBack() },
        onAllow = viewModel::onAllowClicked,
        onTurnOff = viewModel::onTurnOff,
        onQueryChanged = viewModel::onQueryChanged,
        onSortChanged = viewModel::onSortChanged,
        onItemClicked = viewModel::onItemClicked,
        onCrumbClicked = viewModel::onCrumbClicked,
        onDownload = viewModel::onDownloadClicked,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::reload,
        onClosePreview = viewModel::closePreview,
        onMessageShown = viewModel::onMessageShown,
        loadThumbnail = viewModel::thumbnail,
    )
}

@Composable
internal fun MyDriveScreen(
    state: MyDriveUiState,
    onBack: () -> Unit,
    onAllow: () -> Unit,
    onTurnOff: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onSortChanged: (MyDriveSort) -> Unit,
    onItemClicked: (DriveItem) -> Unit,
    onCrumbClicked: (Int) -> Unit,
    onDownload: (DriveItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onClosePreview: () -> Unit,
    onMessageShown: () -> Unit,
    loadThumbnail: suspend (String) -> Bitmap?,
) {
    val snackbar = remember { SnackbarHostState() }
    val texts = mapOf(
        MyDriveMessage.DOWNLOADED to stringResource(R.string.md_msg_downloaded),
        MyDriveMessage.NO_PREVIEW to stringResource(R.string.md_msg_no_preview),
        MyDriveMessage.CANCELLED to stringResource(R.string.md_msg_cancelled),
        MyDriveMessage.DENIED to stringResource(R.string.md_msg_denied),
        MyDriveMessage.AUTH_FAILED to stringResource(R.string.md_msg_auth_failed),
    )
    LaunchedEffect(state.message) {
        state.message?.let { texts[it] }?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }

    Box(Modifier.fillMaxSize().testTag("my_drive_screen")) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), tint = TextPrimary)
                }
                Box(Modifier.weight(1f)) { ScreenTitle(stringResource(R.string.md_title)) }
            }
            when (state.access) {
                MyDriveAccess.CHECKING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Coral) }
                MyDriveAccess.NOT_ALLOWED -> AllowCard(state.error, onAllow)
                MyDriveAccess.ALLOWED -> Browser(state, onTurnOff, onQueryChanged, onSortChanged, onItemClicked, onCrumbClicked, onDownload, onLoadMore, onRetry, loadThumbnail)
            }
        }
        state.preview?.let { PreviewOverlay(it, onClosePreview, onDownload) }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

@Composable
private fun AllowCard(error: MyDriveError?, onAllow: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().testTag("my_drive_allow_card")) {
        Text(stringResource(R.string.md_allow_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.md_allow_body), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.md_allow_separate), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error.text(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(14.dp))
        GradientButton(stringResource(R.string.md_allow_button), onAllow)
    }
}

@Composable
private fun ColumnScope.Browser(
    state: MyDriveUiState,
    onTurnOff: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onSortChanged: (MyDriveSort) -> Unit,
    onItemClicked: (DriveItem) -> Unit,
    onCrumbClicked: (Int) -> Unit,
    onDownload: (DriveItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    loadThumbnail: suspend (String) -> Bitmap?,
) {
    state.account?.let { Text(stringResource(R.string.md_account, it), style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
    OutlinedTextField(
        value = state.query, onValueChange = onQueryChanged, singleLine = true,
        placeholder = { Text(stringResource(R.string.md_search_hint)) },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MyDriveSort.entries.forEach { sort ->
            val selected = sort == state.sort
            Text(
                stringResource(sort.labelRes()),
                color = if (selected) Color.White else TextSecondary,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(TalhaShapes.pill)
                    .background(if (selected) Coral else Color.White.copy(alpha = 0.08f))
                    .clickable { onSortChanged(sort) }.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
    if (state.isSearching) {
        Text(stringResource(R.string.md_search_results), style = MaterialTheme.typography.labelMedium, color = PurpleLight)
    } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            state.path.forEachIndexed { index, crumb ->
                val label = if (index == 0) stringResource(R.string.md_root) else crumb.name
                Text(
                    label, color = if (index == state.path.lastIndex) TextPrimary else PurpleLight,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable { onCrumbClicked(index) }.padding(vertical = 6.dp),
                )
                if (index < state.path.lastIndex) Text("  ›  ", color = TextSecondary)
            }
        }
    }
    state.download?.let { d ->
        GlassCard(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(stringResource(R.string.md_downloading, d.fileName), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (d.total != null && d.total > 0) {
                LinearProgressIndicator(progress = { (d.bytes.toFloat() / d.total).coerceIn(0f, 1f) }, color = Coral, modifier = Modifier.fillMaxWidth())
            } else LinearProgressIndicator(color = Coral, modifier = Modifier.fillMaxWidth())
            Text(formatBytes(d.bytes), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
    }
    val listState = rememberLazyListState()
    val nearEnd by remember { derivedNearEnd(listState) }
    LaunchedEffect(nearEnd, state.nextPageToken) { if (nearEnd) onLoadMore() }

    when {
        state.isLoading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Coral) }
        state.error != null && state.items.isEmpty() -> Column(Modifier.fillMaxWidth().weight(1f).padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(state.error.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            SecondaryButton(stringResource(R.string.md_retry), onRetry)
        }
        state.items.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f).padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
            Text(stringResource(if (state.isSearching) R.string.md_no_results else R.string.md_empty_folder), color = TextSecondary)
        }
        else -> LazyColumn(Modifier.weight(1f).testTag("my_drive_list"), state = listState, contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(state.items, key = { _, item -> item.id }) { _, item -> ItemRow(item, onItemClicked, onDownload, loadThumbnail) }
            if (state.isLoadingMore) item { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Coral) } }
            if (state.error != null) item { Text(state.error.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
    Text(
        stringResource(R.string.md_turn_off), color = Coral, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clickable(onClick = onTurnOff).padding(vertical = 10.dp),
    )
}

private fun derivedNearEnd(state: androidx.compose.foundation.lazy.LazyListState) = androidx.compose.runtime.derivedStateOf {
    val info = state.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
    info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
}

@Composable
private fun ItemRow(
    item: DriveItem, onClick: (DriveItem) -> Unit, onDownload: (DriveItem) -> Unit, loadThumbnail: suspend (String) -> Bitmap?,
) {
    GlassCard(Modifier.fillMaxWidth().clickable { onClick(item) }, contentPadding = PaddingValues(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(item, loadThumbnail)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                val meta = listOfNotNull(
                    stringResource(item.kind.labelRes()),
                    item.sizeBytes?.takeIf { !item.isFolder }?.let { formatBytes(it) },
                    item.modifiedAtMillis?.let { formatTimestamp(it) },
                ).joinToString(" · ")
                Text(meta, color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.isDownloadable) {
                IconButton(onClick = { onDownload(item) }) {
                    Icon(Icons.Rounded.Download, stringResource(R.string.md_download), tint = Coral)
                }
            }
        }
    }
}

@Composable
private fun Thumb(item: DriveItem, loadThumbnail: suspend (String) -> Bitmap?) {
    val bitmap by produceState<Bitmap?>(null, item.thumbnailUrl) { value = item.thumbnailUrl?.let { loadThumbnail(it) } }
    Box(Modifier.size(46.dp).clip(TalhaShapes.medium).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(item.kind.icon(), null, tint = PurpleLight)
    }
}

// ---- Preview ----------------------------------------------------------------------------------

@Composable
private fun PreviewOverlay(preview: PreviewUi, onClose: () -> Unit, onDownload: (DriveItem) -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xF2070A1F)).testTag("my_drive_preview")) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.md_close_preview), tint = TextPrimary) }
                Text(preview.item.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { onDownload(preview.item) }) { Icon(Icons.Rounded.Download, stringResource(R.string.md_download), tint = Coral) }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val file = preview.file
                when {
                    preview.isLoading -> CircularProgressIndicator(color = Coral)
                    preview.error != null -> Text(preview.error.text(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
                    file != null && file.kind == PreviewKind.IMAGE -> ImagePreview(file.path)
                    file != null -> PdfPreview(file.path)
                }
            }
        }
    }
}

@Composable
private fun ImagePreview(path: String) {
    val bitmap by produceState<Bitmap?>(null, path) { value = decodeSampled(path, 2048) }
    val b = bitmap
    if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    else Text(stringResource(R.string.md_preview_failed), color = TextSecondary, modifier = Modifier.padding(24.dp))
}

private fun decodeSampled(path: String, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

@Composable
private fun PdfPreview(path: String) {
    val renderer = remember(path) {
        runCatching { PdfRenderer(ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull()
    }
    DisposableEffect(renderer) { onDispose { runCatching { renderer?.close() } } }
    if (renderer == null) {
        Text(stringResource(R.string.md_preview_failed), color = TextSecondary, modifier = Modifier.padding(24.dp))
        return
    }
    val lock = remember(renderer) { Mutex() }   // PdfRenderer allows one open page at a time
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(renderer.pageCount) { index ->
            val page by produceState<Bitmap?>(null, index) {
                value = lock.withLock {
                    runCatching {
                        renderer.openPage(index).let { p ->
                            try {
                                val width = 1080
                                val height = (width.toFloat() / p.width * p.height).toInt()
                                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                                    it.eraseColor(android.graphics.Color.WHITE)
                                    p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            } finally {
                                p.close()
                            }
                        }
                    }.getOrNull()
                }
            }
            val b = page
            if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            else Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Coral) }
        }
    }
}

// ---- Labels and icons -------------------------------------------------------------------------

private fun MyDriveSort.labelRes() = when (this) {
    MyDriveSort.NAME -> R.string.md_sort_name
    MyDriveSort.MODIFIED -> R.string.md_sort_modified
    MyDriveSort.SIZE -> R.string.md_sort_size
}

private fun DriveKind.labelRes() = when (this) {
    DriveKind.FOLDER -> R.string.md_kind_folder
    DriveKind.IMAGE -> R.string.md_kind_image
    DriveKind.PDF -> R.string.md_kind_pdf
    DriveKind.VIDEO -> R.string.md_kind_video
    DriveKind.AUDIO -> R.string.md_kind_audio
    DriveKind.DOC -> R.string.md_kind_doc
    DriveKind.SHEET -> R.string.md_kind_sheet
    DriveKind.SLIDES -> R.string.md_kind_slides
    DriveKind.OTHER -> R.string.md_kind_file
}

private fun DriveKind.icon() = when (this) {
    DriveKind.FOLDER -> Icons.Rounded.Folder
    DriveKind.IMAGE -> Icons.Rounded.Image
    DriveKind.PDF -> Icons.Rounded.PictureAsPdf
    DriveKind.VIDEO -> Icons.Rounded.Videocam
    DriveKind.AUDIO -> Icons.Rounded.AudioFile
    DriveKind.DOC -> Icons.Rounded.Description
    DriveKind.SHEET -> Icons.Rounded.TableChart
    DriveKind.SLIDES -> Icons.Rounded.Slideshow
    DriveKind.OTHER -> Icons.Rounded.InsertDriveFile
}

@Composable
private fun MyDriveError.text(): String = stringResource(
    when (this) {
        MyDriveError.NOT_AUTHORIZED -> R.string.md_err_not_authorized
        MyDriveError.AUTH_EXPIRED -> R.string.md_err_auth_expired
        MyDriveError.NO_INTERNET -> R.string.md_err_no_internet
        MyDriveError.NOT_FOUND -> R.string.md_err_not_found
        MyDriveError.NOT_DOWNLOADABLE -> R.string.md_err_not_downloadable
        MyDriveError.TOO_LARGE -> R.string.md_err_too_large
        MyDriveError.SERVER -> R.string.md_err_server
        MyDriveError.UNKNOWN -> R.string.md_err_unknown
    },
)
