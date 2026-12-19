package com.talhacloud.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.talhacloud.core.common.ApplicationScope
import com.talhacloud.core.common.IoDispatcher
import com.talhacloud.core.database.TalhaDatabase
import com.talhacloud.core.database.dao.BackupCategoryDao
import com.talhacloud.core.database.dao.BackupFileDao
import com.talhacloud.core.database.dao.BackupHistoryDao
import com.talhacloud.core.database.dao.BackupJobDao
import com.talhacloud.core.database.dao.BackupSourceDao
import com.talhacloud.core.database.dao.BackupRecordDao
import com.talhacloud.data.remote.DataStoreDriveSessionStore
import com.talhacloud.data.remote.DriveApiClient
import com.talhacloud.data.remote.DriveApiService
import com.talhacloud.data.remote.DriveSessionStore
import com.talhacloud.data.remote.GmsGoogleAuthorizer
import com.talhacloud.data.remote.GoogleAuthorizer
import com.talhacloud.data.repository.BackupCategoryRepositoryImpl
import com.talhacloud.data.repository.DriveRepositoryImpl
import com.talhacloud.data.repository.BackupRecordRepositoryImpl
import com.talhacloud.data.repository.SettingsRepositoryImpl
import com.talhacloud.domain.repository.BackupCategoryRepository
import com.talhacloud.domain.repository.BackupRecordRepository
import com.talhacloud.domain.repository.DriveRepository
import com.talhacloud.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object CoroutineModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TalhaDatabase =
        Room.databaseBuilder(context, TalhaDatabase::class.java, TalhaDatabase.NAME)
            .addMigrations(TalhaDatabase.MIGRATION_1_2)
            .build()

    @Provides
    fun provideBackupRecordDao(db: TalhaDatabase): BackupRecordDao = db.backupRecordDao()

    @Provides
    fun provideBackupCategoryDao(db: TalhaDatabase): BackupCategoryDao = db.backupCategoryDao()

    @Provides
    fun provideBackupFileDao(db: TalhaDatabase): BackupFileDao = db.backupFileDao()

    @Provides
    fun provideBackupJobDao(db: TalhaDatabase): BackupJobDao = db.backupJobDao()

    @Provides
    fun provideBackupHistoryDao(db: TalhaDatabase): BackupHistoryDao = db.backupHistoryDao()

    @Provides
    fun provideBackupSourceDao(db: TalhaDatabase): BackupSourceDao = db.backupSourceDao()
}

@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {
    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { context.preferencesDataStoreFile("talha_cloud_settings") },
        )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
    @Binds abstract fun bindBackupRecordRepository(impl: BackupRecordRepositoryImpl): BackupRecordRepository
    @Binds abstract fun bindBackupCategoryRepository(impl: BackupCategoryRepositoryImpl): BackupCategoryRepository

    // Part 3: Google Drive
    @Binds abstract fun bindDriveRepository(impl: DriveRepositoryImpl): DriveRepository
    @Binds abstract fun bindGoogleAuthorizer(impl: GmsGoogleAuthorizer): GoogleAuthorizer
    @Binds abstract fun bindDriveApiService(impl: DriveApiClient): DriveApiService
    @Binds abstract fun bindDriveSessionStore(impl: DataStoreDriveSessionStore): DriveSessionStore
}
