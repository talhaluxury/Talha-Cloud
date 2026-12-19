package com.talhacloud.di

import com.talhacloud.data.mydrive.DataStoreMyDriveAccessStore
import com.talhacloud.data.mydrive.GmsReadonlyAuthorizer
import com.talhacloud.data.mydrive.MyDriveAuthorizer
import com.talhacloud.data.mydrive.MyDriveClient
import com.talhacloud.data.mydrive.MyDriveRemote
import com.talhacloud.data.mydrive.MyDriveRepositoryImpl
import com.talhacloud.domain.mydrive.MyDriveAccessStore
import com.talhacloud.domain.mydrive.MyDriveRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class MyDriveModule {
    @Binds abstract fun bindRepository(impl: MyDriveRepositoryImpl): MyDriveRepository
    @Binds abstract fun bindAuthorizer(impl: GmsReadonlyAuthorizer): MyDriveAuthorizer
    @Binds abstract fun bindRemote(impl: MyDriveClient): MyDriveRemote
    @Binds abstract fun bindFiles(impl: com.talhacloud.data.mydrive.AndroidMyDriveFiles): com.talhacloud.domain.mydrive.MyDriveFiles
    @Binds abstract fun bindAccessStore(impl: DataStoreMyDriveAccessStore): MyDriveAccessStore
}
