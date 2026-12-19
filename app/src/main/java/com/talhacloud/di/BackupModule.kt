package com.talhacloud.di

import com.talhacloud.data.backup.AndroidConnectivityChecker
import com.talhacloud.data.backup.AndroidFileSource
import com.talhacloud.data.backup.AndroidPermissionChecker
import com.talhacloud.data.backup.BackupLibraryImpl
import com.talhacloud.data.backup.RoomFileStore
import com.talhacloud.data.backup.SystemBackupClock
import com.talhacloud.data.remote.DriveBackupUploader
import com.talhacloud.data.remote.DriveTokenProvider
import com.talhacloud.data.repository.DriveRepositoryImpl
import com.talhacloud.domain.backup.BackupClock
import com.talhacloud.domain.backup.BackupController
import com.talhacloud.domain.backup.BackupEngine
import com.talhacloud.domain.backup.BackupLibrary
import com.talhacloud.domain.backup.BackupUploader
import com.talhacloud.domain.backup.ConnectivityChecker
import com.talhacloud.domain.backup.FileSource
import com.talhacloud.domain.backup.FileStore
import com.talhacloud.domain.backup.PermissionChecker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Part 4: the backup engine and everything it needs. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BackupModule {
    @Binds abstract fun bindController(impl: BackupEngine): BackupController
    @Binds abstract fun bindLibrary(impl: BackupLibraryImpl): BackupLibrary
    @Binds abstract fun bindFileStore(impl: RoomFileStore): FileStore
    @Binds abstract fun bindFileSource(impl: AndroidFileSource): FileSource
    @Binds abstract fun bindUploader(impl: DriveBackupUploader): BackupUploader
    @Binds abstract fun bindConnectivity(impl: AndroidConnectivityChecker): ConnectivityChecker
    @Binds abstract fun bindPermissions(impl: AndroidPermissionChecker): PermissionChecker
    @Binds abstract fun bindClock(impl: SystemBackupClock): BackupClock
    @Binds abstract fun bindTokenProvider(impl: DriveRepositoryImpl): DriveTokenProvider
}
