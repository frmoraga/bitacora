package cl.francisco.bitacora.core.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.annotation.StringRes
import androidx.sqlite.db.SupportSQLiteDatabase
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.text.TextNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Categories inserted when the database is created (SPEC §6). Names come from strings.xml. */
class CategorySeed @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val time: TimeProvider,
) {
    data class SeedCategory(@param:StringRes val nameRes: Int, val emoji: String, val sensitive: Boolean = false)

    fun insertInto(db: SupportSQLiteDatabase) {
        val now = time.now().toEpochMilli()
        CATEGORIES.forEachIndexed { index, seed ->
            val name = context.getString(seed.nameRes)
            val values = ContentValues().apply {
                put("name", name)
                put("name_norm", TextNormalizer.normalize(name))
                put("emoji", seed.emoji)
                put("is_sensitive", if (seed.sensitive) 1 else 0)
                put("sort_order", index)
                put("created_at", now)
                put("updated_at", now)
            }
            db.insert("categories", SQLiteDatabase.CONFLICT_ABORT, values)
        }
    }

    companion object {
        val CATEGORIES = listOf(
            SeedCategory(R.string.seed_category_home, "🏠"),
            SeedCategory(R.string.seed_category_vehicles, "🚗"),
            SeedCategory(R.string.seed_category_health, "🩺", sensitive = true),
            SeedCategory(R.string.seed_category_pets, "🐾"),
            SeedCategory(R.string.seed_category_documents, "📄"),
            SeedCategory(R.string.seed_category_technology, "💻"),
            SeedCategory(R.string.seed_category_other, "📦"),
        )
    }
}
