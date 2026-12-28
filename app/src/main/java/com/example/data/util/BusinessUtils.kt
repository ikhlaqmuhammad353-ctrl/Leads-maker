package com.example.data.util

import com.example.data.model.BusinessCategory
import com.example.data.model.CityLocation
import com.example.data.model.OsmBusiness
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

object BusinessUtils {

    private val WEBSITE_TAG_KEYS = setOf(
        "website",
        "contact:website",
        "url",
        "contact:url",
        "website:en",
        "website:menu"
    )

    private val PHONE_TAG_KEYS = listOf(
        "phone",
        "contact:phone",
        "contact:mobile",
        "mobile",
        "contact:whatsapp",
        "whatsapp"
    )

    /**
     * Returns true if any OSM website/URL tag exists with a non-blank value.
     */
    fun hasWebsiteTag(tags: Map<String, String>): Boolean {
        return WEBSITE_TAG_KEYS.any { key ->
            !tags[key].isNullOrBlank()
        }
    }

    /**
     * Picks the best phone number string from OSM tags, trimming whitespace and taking the first number if semicolon-delimited.
     */
    fun extractBestPhone(tags: Map<String, String>): String {
        for (key in PHONE_TAG_KEYS) {
            val raw = tags[key]?.trim().orEmpty()
            if (raw.isNotBlank()) {
                val valid = raw.split(";")
                    .map { it.trim() }
                    .firstOrNull { sanitizePhoneForWhatsApp(it).isNotEmpty() }
                if (!valid.isNullOrBlank()) {
                    return valid.take(40)
                }
            }
        }
        return ""
    }

    /**
     * Strips formatting characters and returns digits only if length looks like a valid dialable phone (7..15 digits).
     */
    fun sanitizePhoneForWhatsApp(rawPhone: String): String {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) return ""
        val digits = buildString {
            trimmed.forEach { ch ->
                if (ch.isDigit()) append(ch)
            }
        }
        // Strip leading 00 international exit prefix if present
        val normalized = if (digits.startsWith("00") && digits.length > 9) {
            digits.removePrefix("00")
        } else {
            digits
        }
        return if (normalized.length in 7..15) normalized else ""
    }

    /**
     * Builds a safe WhatsApp wa.me deep link, or returns null when there is no valid phone number.
     */
    fun buildWhatsAppUrl(phone: String, message: String): String? {
        val cleanPhone = sanitizePhoneForWhatsApp(phone)
        if (cleanPhone.isEmpty()) return null
        val encoded = URLEncoder.encode(message.trim(), StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        return "https://wa.me/$cleanPhone?text=$encoded"
    }

    /**
     * Builds an OpenStreetMap URL for viewing the business pin on a map.
     */
    fun buildOsmMapUrl(latitude: Double, longitude: Double): String {
        val lat = String.format(Locale.US, "%.6f", latitude)
        val lon = String.format(Locale.US, "%.6f", longitude)
        return "https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=18/$lat/$lon"
    }

    /**
     * Builds a deterministic, Firestore-safe document ID from an OSM element key.
     */
    fun safeDocumentId(osmKey: String): String {
        val cleaned = osmKey.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return cleaned.take(64).ifBlank { "osm_unknown" }
    }

    /**
     * Builds a safe lowercase file name slug for saving generated HTML files.
     */
    fun safeFileSlug(businessName: String): String {
        val slug = businessName.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(40)
        return "${slug.ifBlank { "business" }}-website.html"
    }

    /**
     * Assembles a concise, readable street address from OSM tags.
     */
    fun formatAddress(tags: Map<String, String>): String {
        val houseNumber = tags["addr:housenumber"]?.trim().orEmpty()
        val street = tags["addr:street"]?.trim().orEmpty()
        val streetLine = listOf(houseNumber, street).filter { it.isNotBlank() }.joinToString(" ")
        val suburb = tags["addr:suburb"]?.trim().orEmpty()
            .ifBlank { tags["addr:neighbourhood"]?.trim().orEmpty() }
        val city = tags["addr:city"]?.trim().orEmpty()
        val full = listOf(streetLine, suburb, city)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")
        return full.take(240)
    }

    /**
     * Builds an Overpass QL query using radius around the geocoded city center and filtering out website tags server-side.
     */
    fun buildOverpassQuery(
        category: BusinessCategory,
        centerLat: Double,
        centerLon: Double,
        radiusMeters: Int,
        maxResults: Int = 60
    ): String {
        val clampedRadius = radiusMeters.coerceIn(500, 15_000)
        val latStr = String.format(Locale.US, "%.6f", centerLat)
        val lonStr = String.format(Locale.US, "%.6f", centerLon)
        val clauses = buildString {
            for (selector in category.overpassSelectors) {
                appendLine(
                    """  nwr$selector["name"][!"website"][!"contact:website"][!"url"][!"contact:url"](around:$clampedRadius,$latStr,$lonStr);"""
                )
            }
        }
        return buildString {
            appendLine("[out:json][timeout:25];")
            appendLine("(")
            append(clauses)
            appendLine(");")
            appendLine("out center tags $maxResults;")
        }
    }

    /**
     * Parses a Nominatim search JSON array and returns the top matching city coordinate.
     */
    fun parseNominatimResponse(jsonBody: String, fallbackLabel: String): CityLocation? {
        if (jsonBody.isBlank()) return null
        val array = JSONArray(jsonBody)
        if (array.length() == 0) return null
        val first = array.optJSONObject(0) ?: return null
        val lat = first.optString("lat").toDoubleOrNull() ?: return null
        val lon = first.optString("lon").toDoubleOrNull() ?: return null
        val displayName = first.optString("display_name").ifBlank { fallbackLabel }
        val shortName = first.optString("name")
            .takeIf { it.isNotBlank() }
            ?: displayName.split(",").take(2).joinToString(",").trim()
                .ifBlank { fallbackLabel }
        return CityLocation(
            displayName = displayName,
            shortName = shortName.take(120),
            latitude = lat,
            longitude = lon
        )
    }

    /**
     * Parses Overpass API JSON elements, strictly excluding any entry with a website/url tag or missing name.
     * Deduplicates by OSM key and normalized name+address.
     */
    fun parseOverpassResponse(
        jsonBody: String,
        category: BusinessCategory,
        cityLabel: String
    ): List<OsmBusiness> {
        if (jsonBody.isBlank()) return emptyList()
        val root = JSONObject(jsonBody)
        val elements = root.optJSONArray("elements") ?: return emptyList()

        val seenOsmKeys = mutableSetOf<String>()
        val seenNameAddress = mutableSetOf<String>()
        val results = mutableListOf<OsmBusiness>()

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val type = el.optString("type").trim()
            val id = el.optLong("id", -1L)
            if (type.isBlank() || id <= 0L) continue

            val osmKey = safeDocumentId("${type}_$id")
            if (!seenOsmKeys.add(osmKey)) continue

            val tagsObj = el.optJSONObject("tags") ?: continue
            val tags = buildMap {
                val keys = tagsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = tagsObj.optString(key).trim()
                    if (value.isNotEmpty()) put(key, value)
                }
            }

            // Strictly enforce NO website tag on the client as well
            if (hasWebsiteTag(tags)) continue

            val name = tags["name"]?.trim().orEmpty().take(160)
            if (name.isBlank()) continue

            val lat = when {
                el.has("lat") -> el.optDouble("lat", Double.NaN)
                el.optJSONObject("center") != null -> el.getJSONObject("center").optDouble("lat", Double.NaN)
                else -> Double.NaN
            }
            val lon = when {
                el.has("lon") -> el.optDouble("lon", Double.NaN)
                el.optJSONObject("center") != null -> el.getJSONObject("center").optDouble("lon", Double.NaN)
                else -> Double.NaN
            }
            if (lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue

            val address = formatAddress(tags)
            val dedupeKey = "${name.lowercase(Locale.US)}|${address.lowercase(Locale.US)}"
            if (!seenNameAddress.add(dedupeKey)) continue

            val phone = extractBestPhone(tags)
            val hours = tags["opening_hours"]?.trim().orEmpty().take(200)
            val extraSummary = listOfNotNull(
                tags["cuisine"]?.replace(";", ", "),
                tags["description"]?.take(80)
            ).joinToString(" • ")

            results.add(
                OsmBusiness(
                    osmKey = osmKey,
                    name = name,
                    category = category,
                    city = cityLabel.take(120),
                    address = address,
                    phone = phone,
                    openingHours = hours,
                    extraTagSummary = extraSummary,
                    latitude = lat,
                    longitude = lon
                )
            )
        }

        // Put WhatsApp-ready businesses (with phone number) first for faster outreach
        return results.sortedWith(
            compareByDescending<OsmBusiness> { it.hasPhone }
                .thenBy { it.name.lowercase(Locale.US) }
        )
    }

    /**
     * Strips accidental markdown fences around generated HTML output.
     */
    fun stripHtmlCodeFences(raw: String): String {
        var cleaned = raw.trim()
        if (cleaned.startsWith("```")) {
            val firstNewline = cleaned.indexOf('\n')
            cleaned = if (firstNewline != -1) {
                cleaned.substring(firstNewline + 1)
            } else {
                cleaned.removePrefix("```html").removePrefix("```")
            }
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.removeSuffix("```").trimEnd()
        }
        return cleaned.trim()
    }

    fun isValidGeneratedHtml(html: String): Boolean {
        val lower = html.lowercase(Locale.US)
        return (lower.contains("<!doctype html") || lower.contains("<html")) &&
            lower.contains("</html>")
    }

    /**
     * Neutralizes inline script tags before rendering inside the sandboxed preview WebView.
     */
    fun sanitizeHtmlForPreview(html: String): String {
        return html.replace(
            Regex("<script\\b[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE),
            ""
        )
    }
}
