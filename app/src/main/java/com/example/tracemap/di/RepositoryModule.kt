package com.example.tracemap.di

import com.example.tracemap.data.repository.FootprintRepositoryImpl
import com.example.tracemap.data.repository.MapRepositoryImpl
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindFootprintRepository(
        impl: FootprintRepositoryImpl
    ): FootprintRepository

    @Binds
    @Singleton
    abstract fun bindMapRepository(
        impl: MapRepositoryImpl
    ): MapRepository
}
