package cl.francisco.bitacora.core.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import cl.francisco.bitacora.core.templates.CategoryCatalog
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.text.TextNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Categories inserted when the database is created: the suggested ones of SPEC §13, in order. */
class CategorySeed @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val time: TimeProvider,
) {
    fun insertInto(db: SupportSQLiteDatabase) {
        val now = time.now().toEpochMilli()
        CategoryCatalog(context).suggestions.forEachIndexed { index, seed ->
            val values = ContentValues().apply {
                put("name", seed.name)
                put("name_norm", TextNormalizer.normalize(seed.name))
                put("emoji", seed.emoji)
                put("is_sensitive", if (seed.isSensitive) 1 else 0)
                put("sort_order", index)
                put("created_at", now)
                put("updated_at", now)
            }
            db.insert("categories", SQLiteDatabase.CONFLICT_ABORT, values)
        }
    }
}
