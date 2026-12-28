package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class BusinessCategory(
    val id: String,
    val label: String,
    val overpassSelectors: List<String>
) {
    CAFES_BAKERIES(
        id = "cafes",
        label = "Cafes & Bakeries",
        overpassSelectors = listOf("""["amenity"="cafe"]""", """["shop"="bakery"]""")
    ),
    DENTAL_CLINICS(
        id = "dental",
        label = "Dental Clinics",
        overpassSelectors = listOf("""["amenity"="dentist"]""")
    ),
    SALONS_BEAUTY(
        id = "salons",
        label = "Hair & Beauty Salons",
        overpassSelectors = listOf("""["shop"="hairdresser"]""", """["shop"="beauty"]""")
    ),
    AUTO_REPAIR(
        id = "auto",
        label = "Auto Repair Shops",
        overpassSelectors = listOf("""["shop"="car_repair"]""")
    ),
    FITNESS_STUDIOS(
        id = "fitness",
        label = "Fitness Studios",
        overpassSelectors = listOf("""["leisure"="fitness_centre"]""", """["leisure"="sports_centre"]""")
    ),
    RESTAURANTS(
        id = "restaurants",
        label = "Restaurants",
        overpassSelectors = listOf("""["amenity"="restaurant"]""")
    ),
    PHARMACIES(
        id = "pharmacy",
        label = "Pharmacies",
        overpassSelectors = listOf("""["amenity"="pharmacy"]""")
    ),
    FLORISTS(
        id = "florists",
        label = "Florists",
        overpassSelectors = listOf("""["shop"="florist"]""")
    ),
    PET_SERVICES(
        id = "pets",
        label = "Pet Groomers & Shops",
        overpassSelectors = listOf("""["shop"="pet"]""", """["shop"="pet_grooming"]""")
    ),
    HARDWARE_STORES(
        id = "hardware",
        label = "Hardware Stores",
        overpassSelectors = listOf("""["shop"="hardware"]""")
    );

    companion object {
        fun fromId(id: String): BusinessCategory =
            entries.firstOrNull { it.id == id } ?: CAFES_BAKERIES
    }
}

enum class LeadStatus(val label: String) {
    NEW("New"),
    CONTACTED("Contacted"),
    REPLIED("Replied"),
    WON("Won"),
    SKIPPED("Skip");

    companion object {
        fun fromRaw(raw: String?): LeadStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEW
    }
}

enum class OutreachTone(val label: String, val instruction: String) {
    HONEST_FRIENDLY(
        label = "Friendly",
        instruction = "warm, neighborly, and honest without pushy sales language"
    ),
    DIRECT(
        label = "Direct",
        instruction = "clear, concise, and professional, stating the offer in 2-3 sentences"
    ),
    SHORT(
        label = "Ultra Short",
        instruction = "very short (under 55 words), easy to read quickly on WhatsApp"
    )
}

enum class WebsiteThemeStyle(val label: String, val paletteHint: String) {
    FOREST_GOLD("Forest & Gold", "deep forest green #14452F, warm gold #F7BE1D, crisp cream #F9FAF6"),
    CLEAN_BLUE("Clean Blue", "coastal navy #173F5F, soft sky accent #3CAEA3, bright white #F8FAFC"),
    WARM_TERRACOTTA("Terracotta", "earthy terracotta #A44A3F, olive sage #6B705C, linen #FAF6F0"),
    MINIMAL_SLATE("Minimal Slate", "charcoal slate #1F2933, warm amber #D97706, off-white #F9FAFB")
}

data class OsmBusiness(
    val osmKey: String,
    val name: String,
    val category: BusinessCategory,
    val city: String,
    val address: String,
    val phone: String,
    val openingHours: String,
    val extraTagSummary: String,
    val latitude: Double,
    val longitude: Double
) {
    val hasPhone: Boolean get() = phone.isNotBlank()
}

data class CityLocation(
    val displayName: String,
    val shortName: String,
    val latitude: Double,
    val longitude: Double
)

@Keep
@IgnoreExtraProperties
data class Lead(
    @DocumentId val id: String = "",
    val userId: String = "",
    val osmKey: String = "",
    val businessName: String = "",
    val category: String = "",
    val city: String = "",
    val address: String = "",
    val phone: String = "",
    val openingHours: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val status: String = LeadStatus.NEW.name,
    val outreachMessage: String = "",
    val websiteGenerated: Boolean = false,
    val websiteNotes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedStatus(): LeadStatus = LeadStatus.fromRaw(status)

    fun toOsmBusiness(): OsmBusiness = OsmBusiness(
        osmKey = osmKey,
        name = businessName,
        category = BusinessCategory.entries.firstOrNull { it.label == category }
            ?: BusinessCategory.CAFES_BAKERIES,
        city = city,
        address = address,
        phone = phone,
        openingHours = openingHours,
        extraTagSummary = "",
        latitude = latitude,
        longitude = longitude
    )
}

data class WebsiteRequirements(
    val tagline: String = "",
    val servicesOrMenu: String = "",
    val extraNotes: String = "",
    val themeStyle: WebsiteThemeStyle = WebsiteThemeStyle.FOREST_GOLD
)

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data class Loading(val message: String = "Loading...") : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class SearchListFilter(val label: String) {
    ALL("All"),
    HAS_PHONE("Has Phone"),
    SAVED("Saved")
}

enum class MainDestination {
    AUTH,
    FIND,
    RESULTS,
    SAVED,
    WRITE_MESSAGE,
    BUILD_WEBSITE
}
