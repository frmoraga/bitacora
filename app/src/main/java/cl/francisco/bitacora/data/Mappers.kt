package cl.francisco.bitacora.data

import cl.francisco.bitacora.core.database.entity.AttachmentEntity
import cl.francisco.bitacora.core.database.entity.CategoryEntity
import cl.francisco.bitacora.core.database.entity.EntryEntity
import cl.francisco.bitacora.core.database.entity.ItemEntity
import cl.francisco.bitacora.core.database.entity.MeterReadingEntity
import cl.francisco.bitacora.core.database.entity.ReminderEntity
import cl.francisco.bitacora.core.database.entity.TaskEntity
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.text.TextNormalizer
import java.time.Instant

// Entity <-> domain mapping. The normalized columns are always derived here, never passed in.

internal fun CategoryEntity.toDomain() = Category(
    id = id,
    name = name,
    emoji = emoji,
    isSensitive = isSensitive,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun Category.toEntity(createdAt: Instant, updatedAt: Instant) = CategoryEntity(
    id = id,
    name = name.trim(),
    nameNorm = TextNormalizer.normalize(name),
    emoji = emoji,
    isSensitive = isSensitive,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun ItemEntity.toDomain() = Item(
    id = id,
    categoryId = categoryId,
    name = name,
    emoji = emoji,
    notes = notes,
    meterUnit = meterUnit,
    archived = archived,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun Item.toEntity(createdAt: Instant, updatedAt: Instant) = ItemEntity(
    id = id,
    categoryId = categoryId,
    name = name.trim(),
    nameNorm = TextNormalizer.normalize(name),
    emoji = emoji,
    notes = notes,
    meterUnit = meterUnit,
    archived = archived,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun TaskEntity.toDomain(): Task {
    val time = if (intervalValue != null && intervalUnit != null) TimeInterval(intervalValue, intervalUnit) else null
    return Task(
        id = id,
        itemId = itemId,
        name = name,
        recurrence = Recurrence(time = time, meter = meterInterval),
        advanceDays = advanceDays,
        remindersEnabled = remindersEnabled,
        repeatOverdue = repeatOverdue,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

internal fun Task.toEntity(createdAt: Instant, updatedAt: Instant) = TaskEntity(
    id = id,
    itemId = itemId,
    name = name.trim(),
    nameNorm = TextNormalizer.normalize(name),
    intervalValue = recurrence.time?.value,
    intervalUnit = recurrence.time?.unit,
    meterInterval = recurrence.meter,
    advanceDays = advanceDays,
    remindersEnabled = remindersEnabled,
    repeatOverdue = repeatOverdue,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun EntryEntity.toDomain() = Entry(
    id = id,
    itemId = itemId,
    taskId = taskId,
    date = date,
    description = description,
    outcome = outcome,
    place = place,
    costClp = costClp,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun Entry.toEntity(createdAt: Instant, updatedAt: Instant) = EntryEntity(
    id = id,
    itemId = itemId,
    taskId = taskId,
    date = date,
    description = description,
    outcome = outcome,
    place = place,
    costClp = costClp,
    searchNorm = TextNormalizer.normalizeAll(description, outcome, place),
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun MeterReadingEntity.toDomain() = MeterReading(
    id = id,
    itemId = itemId,
    entryId = entryId,
    date = date,
    value = value,
    createdAt = createdAt,
)

internal fun MeterReading.toEntity(createdAt: Instant) = MeterReadingEntity(
    id = id,
    itemId = itemId,
    entryId = entryId,
    date = date,
    value = value,
    createdAt = createdAt,
)

internal fun ReminderEntity.toDomain() = Reminder(
    id = id,
    itemId = itemId,
    taskId = taskId,
    source = source,
    title = title,
    note = note,
    dueDate = dueDate,
    dueMeter = dueMeter,
    dueTime = dueTime,
    advanceMinutes = advanceMinutes,
    timedNotifiedAt = timedNotifiedAt,
    baseEntryId = baseEntryId,
    advanceDays = advanceDays,
    state = status,
    snoozedUntil = snoozedUntil,
    lastNotifiedOn = lastNotifiedOn,
    completedAt = completedAt,
    completedByEntryId = completedByEntryId,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun Reminder.toEntity(createdAt: Instant, updatedAt: Instant) = ReminderEntity(
    id = id,
    itemId = itemId,
    taskId = taskId,
    source = source,
    title = title,
    note = note,
    dueDate = dueDate,
    dueMeter = dueMeter,
    dueTime = dueTime,
    advanceMinutes = advanceMinutes,
    timedNotifiedAt = timedNotifiedAt,
    baseEntryId = baseEntryId,
    advanceDays = advanceDays,
    status = state,
    snoozedUntil = snoozedUntil,
    lastNotifiedOn = lastNotifiedOn,
    completedAt = completedAt,
    completedByEntryId = completedByEntryId,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun AttachmentEntity.toDomain() = Attachment(
    id = id,
    entryId = entryId,
    fileName = fileName,
    displayName = displayName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    createdAt = createdAt,
)

internal fun Attachment.toEntity(createdAt: Instant) = AttachmentEntity(
    id = id,
    entryId = entryId,
    fileName = fileName,
    displayName = displayName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    createdAt = createdAt,
)
