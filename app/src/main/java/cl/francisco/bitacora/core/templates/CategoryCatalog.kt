package cl.francisco.bitacora.core.templates

import android.content.Context
import androidx.annotation.StringRes
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.model.CategorySuggestion
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The suggested categories of SPEC §13, in their order. The seed creates them on install, the
 * Categories screen offers the missing ones and templates point at them.
 */
@Singleton
class CategoryCatalog @Inject constructor(@param:ApplicationContext private val context: Context) {

    val suggestions: List<CategorySuggestion> by lazy { Key.entries.map(::suggestion) }

    fun suggestion(key: Key): CategorySuggestion = CategorySuggestion(context.getString(key.nameRes), key.emoji, key.sensitive)

    enum class Key(@param:StringRes val nameRes: Int, val emoji: String, val sensitive: Boolean = false) {
        HOME(R.string.seed_category_home, "🏠"),
        VEHICLES(R.string.seed_category_vehicles, "🚗"),
        HEALTH(R.string.seed_category_health, "🩺", sensitive = true),
        PETS(R.string.seed_category_pets, "🐾"),
        DOCUMENTS(R.string.seed_category_documents, "📄"),
        PAYMENTS(R.string.seed_category_payments, "💳"),
        TECHNOLOGY(R.string.seed_category_technology, "💻"),
        GARDEN(R.string.seed_category_garden, "🌱"),
        PERSONAL_CARE(R.string.seed_category_personal_care, "💇"),
        SPORTS(R.string.seed_category_sports, "🏃"),
        OTHER(R.string.seed_category_other, "📦"),
    }
}
