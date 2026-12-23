package com.omnidesk.app.core.database

import androidx.room3.Database
import com.omnidesk.app.core.backup.BackupDao
import androidx.room3.RoomDatabase
import com.omnidesk.app.feature.khata.data.ExpenseEntity
import com.omnidesk.app.feature.notes.data.NoteDao
import com.omnidesk.app.feature.calendar.data.CalendarDao
import com.omnidesk.app.feature.calendar.data.EventEntity
import com.omnidesk.app.feature.notes.data.NoteEntity
import com.omnidesk.app.feature.office.data.DocumentDao
import com.omnidesk.app.feature.office.data.DocumentEntity
import com.omnidesk.app.feature.khata.data.KhataDao
import com.omnidesk.app.feature.khata.data.LedgerEntryEntity
import com.omnidesk.app.feature.khata.data.MemberEntity
import com.omnidesk.app.feature.khata.data.PaymentEntity
import com.omnidesk.app.feature.khata.data.ShareEntity
import com.omnidesk.app.feature.khata.data.TripEntity

@Database(
    entities = [
        LedgerEntryEntity::class, PaymentEntity::class,
        TripEntity::class, MemberEntity::class, ExpenseEntity::class, ShareEntity::class,
        NoteEntity::class, DocumentEntity::class, EventEntity::class,
    ],
    version = 4,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun khataDao(): KhataDao
    abstract fun noteDao(): NoteDao
    abstract fun documentDao(): DocumentDao
    abstract fun calendarDao(): CalendarDao
    abstract fun backupDao(): BackupDao
}
