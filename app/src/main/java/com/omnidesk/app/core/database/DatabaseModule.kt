package com.omnidesk.app.core.database

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.omnidesk.app.feature.khata.data.KhataDao
import com.omnidesk.app.feature.khata.data.KhataRepositoryImpl
import com.omnidesk.app.feature.khata.domain.KhataRepository
import com.omnidesk.app.feature.calendar.data.CalendarDao
import com.omnidesk.app.feature.notes.data.NoteDao
import com.omnidesk.app.feature.office.data.DocumentDao
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder<AppDatabase>(context, "omnidesk.db")
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()

    @Provides
    fun khataDao(database: AppDatabase): KhataDao = database.khataDao()

    @Provides
    fun noteDao(database: AppDatabase): NoteDao = database.noteDao()

    @Provides
    fun documentDao(database: AppDatabase): DocumentDao = database.documentDao()

    @Provides
    fun calendarDao(database: AppDatabase): CalendarDao = database.calendarDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    abstract fun khataRepository(impl: KhataRepositoryImpl): KhataRepository
}
