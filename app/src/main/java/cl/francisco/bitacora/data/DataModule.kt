package cl.francisco.bitacora.data

import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.domain.repository.AttachmentFiles
import cl.francisco.bitacora.domain.repository.BackupRepository
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner

    @Binds
    abstract fun bindCategoryRepository(impl: RoomCategoryRepository): CategoryRepository

    @Binds
    abstract fun bindItemRepository(impl: RoomItemRepository): ItemRepository

    @Binds
    abstract fun bindTaskRepository(impl: RoomTaskRepository): TaskRepository

    @Binds
    abstract fun bindEntryRepository(impl: RoomEntryRepository): EntryRepository

    @Binds
    abstract fun bindMeterReadingRepository(impl: RoomMeterReadingRepository): MeterReadingRepository

    @Binds
    abstract fun bindReminderRepository(impl: RoomReminderRepository): ReminderRepository

    @Binds
    abstract fun bindAttachmentRepository(impl: RoomAttachmentRepository): AttachmentRepository

    @Binds
    abstract fun bindAttachmentFiles(impl: AttachmentStorage): AttachmentFiles

    @Binds
    abstract fun bindBackupRepository(impl: RoomBackupRepository): BackupRepository
}
