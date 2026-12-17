package cl.francisco.bitacora.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

// Tables of SPEC §6. Every foreign key column has an index (alone or as the first column).

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name_norm"], unique = true)],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "name_norm") val nameNorm: String,
    val emoji: String,
    @ColumnInfo(name = "is_sensitive") val isSensitive: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

@Entity(
    tableName = "items",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("category_id"), Index("name_norm")],
)
data class ItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "category_id") val categoryId: Long,
    val name: String,
    @ColumnInfo(name = "name_norm") val nameNorm: String,
    val emoji: String?,
    val notes: String?,
    @ColumnInfo(name = "meter_unit") val meterUnit: String?,
    @ColumnInfo(defaultValue = "0") val archived: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["item_id", "name_norm"], unique = true)],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "item_id") val itemId: Long,
    val name: String,
    @ColumnInfo(name = "name_norm") val nameNorm: String,
    @ColumnInfo(name = "interval_value") val intervalValue: Int?,
    @ColumnInfo(name = "interval_unit") val intervalUnit: IntervalUnit?,
    @ColumnInfo(name = "meter_interval") val meterInterval: Long?,
    @ColumnInfo(name = "advance_days") val advanceDays: Int,
    @ColumnInfo(name = "reminders_enabled", defaultValue = "1") val remindersEnabled: Boolean,
    @ColumnInfo(name = "repeat_overdue", defaultValue = "1") val repeatOverdue: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["task_id", "date"]), Index(value = ["item_id", "date"])],
)
data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "item_id") val itemId: Long,
    @ColumnInfo(name = "task_id") val taskId: Long,
    val date: LocalDate,
    val description: String?,
    val outcome: String?,
    val place: String?,
    @ColumnInfo(name = "cost_clp") val costClp: Long?,
    @ColumnInfo(name = "search_norm") val searchNorm: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

@Entity(
    tableName = "meter_readings",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entry_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    // SQLite allows many NULLs in a unique index, so entry_id is unique only when set.
    indices = [Index(value = ["item_id", "date"]), Index(value = ["entry_id"], unique = true)],
)
data class MeterReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "item_id") val itemId: Long,
    @ColumnInfo(name = "entry_id") val entryId: Long?,
    val date: LocalDate,
    val value: Long,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

@Entity(
    tableName = "reminders",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["base_entry_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["completed_by_entry_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("item_id"),
        Index(value = ["task_id", "source"]),
        Index("base_entry_id"),
        Index("completed_by_entry_id"),
        Index("status"),
    ],
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "item_id") val itemId: Long,
    @ColumnInfo(name = "task_id") val taskId: Long?,
    val source: ReminderSource,
    val title: String?,
    val note: String?,
    @ColumnInfo(name = "due_date") val dueDate: LocalDate?,
    @ColumnInfo(name = "due_meter") val dueMeter: Long?,
    @ColumnInfo(name = "due_time") val dueTime: LocalTime?,
    @ColumnInfo(name = "advance_minutes") val advanceMinutes: Int?,
    @ColumnInfo(name = "timed_notified_at") val timedNotifiedAt: Instant?,
    @ColumnInfo(name = "base_entry_id") val baseEntryId: Long?,
    @ColumnInfo(name = "advance_days") val advanceDays: Int,
    val status: ReminderState,
    @ColumnInfo(name = "snoozed_until") val snoozedUntil: LocalDate?,
    @ColumnInfo(name = "last_notified_on") val lastNotifiedOn: LocalDate?,
    @ColumnInfo(name = "completed_at") val completedAt: Instant?,
    @ColumnInfo(name = "completed_by_entry_id") val completedByEntryId: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entry_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("entry_id")],
)
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: Long,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)
