package com.talhacloud.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.talhacloud.core.database.dao.BackupFileDao
import com.talhacloud.core.database.dao.BackupHistoryDao
import com.talhacloud.core.database.dao.BackupJobDao
import com.talhacloud.core.database.dao.BackupSourceDao
import com.talhacloud.core.database.entity.BackupSourceEntity
import com.talhacloud.domain.backup.BackupClock
import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupException
import com.talhacloud.domain.backup.BackupJobSummary
import com.talhacloud.domain.backup.BackupLibrary
import com.talhacloud.domain.backup.BackupPermissions
import com.talhacloud.domain.backup.BackupSource
import com.talhacloud.domain.backup.CategoryOverview
import com.talhacloud.domain.backup.FileStore
import com.talhacloud.domain.backup.HistoryEntry
import com.talhacloud.domain.backup.RefreshResult
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.repository.BackupCategoryRepository
import com.talhacloud.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

@Singleton
class BackupLibraryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val files: BackupFileDao,
    private val sources: BackupSourceDao,
    private val jobs: BackupJobDao,
    private val history: BackupHistoryDao,
    private val categoryRepository: BackupCategoryRepository,
    private val settingsRepository: SettingsRepository,
    private val fileSource: AndroidFileSource,
    private val store: FileStore,
    private val clock: BackupClock,
) : BackupLibrary {

    private val resolver: ContentResolver get() = context.contentResolver

    override fun observeOverview(): Flow<List<CategoryOverview>> = combine(
        files.observeStats(), sources.observeAll(), categoryRepository.observeCategories(), settingsRepository.settings,
    ) { stats, picked, categories, settings ->
        val statsBy = stats.associateBy { it.category }
        val sourcesBy = picked.groupingBy { it.category }.eachCount()
        val last = categories.associate { it.type to it.lastBackupAt }
        BackupCategoryType.entries.map { type ->
            val s = statsBy[type.name]
            CategoryOverview(
                type = type, enabled = type in settings.enabledCategories, lastBackupAt = last[type],
                fileCount = s?.fileCount ?: 0, itemCount = s?.itemCount ?: 0, totalBytes = s?.totalBytes ?: 0L,
                backedUpCount = s?.backedUpCount ?: 0, failedCount = s?.failedCount ?: 0,
                sourceCount = sourcesBy[type.name] ?: 0,
            )
        }
    }

    override fun observeFiles(category: BackupCategoryType): Flow<List<TrackedFile>> =
        files.observeByCategory(category.name).map { list -> list.mapNotNull { it.toTracked() } }

    override fun observeSources(category: BackupCategoryType): Flow<List<BackupSource>> =
        sources.observeByCategory(category.name).map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeFailed(): Flow<List<TrackedFile>> =
        files.observeFailed().map { list -> list.mapNotNull { it.toTracked() } }

    override fun observeJobs(limit: Int): Flow<List<BackupJobSummary>> =
        jobs.observeRecent(limit).map { list -> list.map { it.toSummary() } }

    override fun observeHistory(limit: Int): Flow<List<HistoryEntry>> =
        history.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun refresh(category: BackupCategoryType): RefreshResult = try {
        store.syncCategory(category, fileSource.scan(category))
        RefreshResult.Success
    } catch (e: BackupException) {
        val runtimePermission = BackupPermissions.toRequest(category, Build.VERSION.SDK_INT).isNotEmpty()
        if (e.error == BackupError.PERMISSION_DENIED && runtimePermission) RefreshResult.PermissionMissing
        else RefreshResult.Failed(e.error)
    }

    override suspend fun setExcluded(fileId: Long, excluded: Boolean) {
        files.setExcluded(fileId, excluded)
    }

    override suspend fun setAllExcluded(category: BackupCategoryType, excluded: Boolean) {
        files.setAllExcluded(category.name, excluded)
    }

    override suspend fun addSource(category: BackupCategoryType, uri: String, isTree: Boolean): Boolean {
        if (category != BackupCategoryType.DOCUMENTS && category != BackupCategoryType.DOWNLOADS &&
            category != BackupCategoryType.SELECTED_FOLDERS
        ) return false
        val parsed = Uri.parse(uri)
        // Keep access after the app restarts. If Android refuses, the pick would silently stop working.
        val persisted = runCatching {
            resolver.takePersistableUriPermission(parsed, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.isSuccess
        if (!persisted) return false
        sources.insert(
            BackupSourceEntity(
                category = category.name, uri = uri, isTree = isTree,
                displayName = fileSource.displayNameOf(parsed, isTree), addedAt = clock.nowMillis(),
            ),
        )
        return true
    }

    override suspend fun removeSource(sourceId: Long) {
        val source = sources.getById(sourceId) ?: return
        sources.deleteById(sourceId)
        if (sources.countByUri(source.uri) == 0) {
            runCatching {
                resolver.releasePersistableUriPermission(Uri.parse(source.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
