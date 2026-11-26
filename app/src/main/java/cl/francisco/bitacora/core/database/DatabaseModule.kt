package cl.francisco.bitacora.core.database

import android.content.Context
import cl.francisco.bitacora.core.database.dao.AttachmentDao
import cl.francisco.bitacora.core.database.dao.BackupDao
import cl.francisco.bitacora.core.database.dao.CategoryDao
import cl.francisco.bitacora.core.database.dao.EntryDao
import cl.francisco.bitacora.core.database.dao.ItemDao
import cl.francisco.bitacora.core.database.dao.MeterReadingDao
import cl.francisco.bitacora.core.database.dao.ReminderDao
import cl.francisco.bitacora.core.database.dao.TaskDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context, seed: CategorySeed): BitacoraDatabase =
        BitacoraDatabase.build(context, seed)

    @Provides
    fun provideCategoryDao(db: BitacoraDatabase): CategoryDao = db.categoryDao()

    @Provides
    fun provideItemDao(db: BitacoraDatabase): ItemDao = db.itemDao()

    @Provides
    fun provideTaskDao(db: BitacoraDatabase): TaskDao = db.taskDao()

    @Provides
    fun provideEntryDao(db: BitacoraDatabase): EntryDao = db.entryDao()

    @Provides
    fun provideMeterReadingDao(db: BitacoraDatabase): MeterReadingDao = db.meterReadingDao()

    @Provides
    fun provideReminderDao(db: BitacoraDatabase): ReminderDao = db.reminderDao()

    @Provides
    fun provideAttachmentDao(db: BitacoraDatabase): AttachmentDao = db.attachmentDao()

    @Provides
    fun provideBackupDao(db: BitacoraDatabase): BackupDao = db.backupDao()
}
