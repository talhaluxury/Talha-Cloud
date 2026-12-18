package com.talhacloud.app

import android.app.Application
import com.talhacloud.core.common.ApplicationScope
import com.talhacloud.domain.repository.BackupCategoryRepository
import com.talhacloud.domain.repository.DriveRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class TalhaCloudApplication : Application() {
    @Inject lateinit var categoryRepository: BackupCategoryRepository
    @Inject lateinit var driveRepository: DriveRepository
    @Inject @ApplicationScope lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // Seed the six category rows off the main thread; idempotent.
        applicationScope.launch { categoryRepository.seedDefaults() }
        // Re-verify a previously saved Drive connection without showing any UI. No-op if never connected.
        applicationScope.launch { driveRepository.refresh() }
    }
}
