package cl.francisco.bitacora.testutil

import android.content.Context
import cl.francisco.bitacora.core.database.BitacoraDatabase
import cl.francisco.bitacora.core.database.CategorySeed
import cl.francisco.bitacora.core.database.DatabaseModule
import cl.francisco.bitacora.core.database.dao.AttachmentDao
import cl.francisco.bitacora.core.database.dao.BackupDao
import cl.francisco.bitacora.core.database.dao.CategoryDao
import cl.francisco.bitacora.core.database.dao.EntryDao
import cl.francisco.bitacora.core.database.dao.ItemDao
import cl.francisco.bitacora.core.database.dao.MeterReadingDao
import cl.francisco.bitacora.core.database.dao.ReminderDao
import cl.francisco.bitacora.core.database.dao.TaskDao
import cl.francisco.bitacora.core.datastore.SettingsBindingModule
import cl.francisco.bitacora.core.security.DeviceLock
import cl.francisco.bitacora.core.security.SecurityModule
import cl.francisco.bitacora.core.security.UnlockPrompt
import cl.francisco.bitacora.core.time.TimeModule
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.repository.SettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

// Replacements for every @HiltAndroidTest: in-memory Room, a fixed "today" (19-11-2026) and
// settings in memory (DataStore cannot rewrite its file on a Windows test host).

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context, seed: CategorySeed): BitacoraDatabase =
        BitacoraDatabase.build(context, seed, inMemory = true)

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

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [TimeModule::class])
object TestTimeModule {
    @Provides
    @Singleton
    fun provideFakeTime(): FakeTimeProvider = FakeTimeProvider()

    @Provides
    fun provideTimeProvider(fake: FakeTimeProvider): TimeProvider = fake
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SettingsBindingModule::class])
object TestSettingsModule {
    @Provides
    @Singleton
    fun provideSettingsRepository(): SettingsRepository = FakeSettingsRepository()
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SecurityModule::class])
object TestSecurityModule {
    @Provides
    @Singleton
    fun provideFakeDeviceLock(): FakeDeviceLock = FakeDeviceLock()

    @Provides
    fun provideDeviceLock(fake: FakeDeviceLock): DeviceLock = fake

    @Provides
    @Singleton
    fun provideFakeUnlockPrompt(): FakeUnlockPrompt = FakeUnlockPrompt()

    @Provides
    fun provideUnlockPrompt(fake: FakeUnlockPrompt): UnlockPrompt = fake
}
