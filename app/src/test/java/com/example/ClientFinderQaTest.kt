package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.BusinessCategory
import com.example.data.model.Lead
import com.example.data.model.LeadStatus
import com.example.data.util.BusinessUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClientFinderQaTest {

    @Test
    fun `hasWebsiteTag detects every website tag variant and ignores blank values`() {
        assertTrue(BusinessUtils.hasWebsiteTag(mapOf("website" to "https://example.com")))
        assertTrue(BusinessUtils.hasWebsiteTag(mapOf("contact:website" to "http://shop.test")))
        assertTrue(BusinessUtils.hasWebsiteTag(mapOf("url" to "https://menu.test")))
        assertTrue(BusinessUtils.hasWebsiteTag(mapOf("contact:url" to "https://bio.test")))
        assertTrue(BusinessUtils.hasWebsiteTag(mapOf("website:en" to "https://en.test")))
        assertTrue(BusinessUtils.hasWebsiteTag(mapOf("website:menu" to "https://menu.test")))

        assertFalse(BusinessUtils.hasWebsiteTag(emptyMap()))
        assertFalse(BusinessUtils.hasWebsiteTag(mapOf("website" to "   ")))
        assertFalse(BusinessUtils.hasWebsiteTag(mapOf("name" to "Corner Bakery", "phone" to "+15125550101")))
    }

    @Test
    fun `sanitizePhoneForWhatsApp normalizes international formats and rejects invalid values`() {
        assertEquals("15125550199", BusinessUtils.sanitizePhoneForWhatsApp("+1 (512) 555-0199"))
        assertEquals("923001234567", BusinessUtils.sanitizePhoneForWhatsApp("0092 300 1234567"))
        assertEquals("", BusinessUtils.sanitizePhoneForWhatsApp(""))
        assertEquals("", BusinessUtils.sanitizePhoneForWhatsApp("12345"))
        assertEquals("", BusinessUtils.sanitizePhoneForWhatsApp("N/A"))
        assertEquals("", BusinessUtils.sanitizePhoneForWhatsApp("1234567890123456"))
    }

    @Test
    fun `buildWhatsAppUrl returns null without valid phone and encodes message properly`() {
        assertNull(BusinessUtils.buildWhatsAppUrl("", "Hello there"))
        assertNull(BusinessUtils.buildWhatsAppUrl("not-a-phone", "Hello"))

        val url = BusinessUtils.buildWhatsAppUrl("+1 512 555 0199", "Hi team! Free preview?")
        assertNotNull(url)
        assertTrue(url!!.startsWith("https://wa.me/15125550199?text="))
        assertTrue(url.contains("Hi%20team%21"))
        assertTrue(url.contains("Free%20preview%3F"))
    }

    @Test
    fun `extractBestPhone chooses first valid semicolon-separated number`() {
        val phone = BusinessUtils.extractBestPhone(
            mapOf(
                "phone" to "invalid; +92 321 9876543",
                "contact:phone" to "+92 300 1112223"
            )
        )
        assertEquals("+92 321 9876543", phone)

        val mobile = BusinessUtils.extractBestPhone(
            mapOf("contact:mobile" to "+15125550123; +15125550999")
        )
        assertEquals("+15125550123", mobile)
    }

    @Test
    fun `parseOverpassResponse filters out website entries unnamed entries duplicates and sorts phone first`() {
        val payload = """
            {
              "elements": [
                {
                  "type": "node",
                  "id": 101,
                  "lat": 30.267,
                  "lon": -97.743,
                  "tags": {
                    "name": "Has Site Cafe",
                    "amenity": "cafe",
                    "website": "https://hassite.example"
                  }
                },
                {
                  "type": "node",
                  "id": 102,
                  "lat": 30.268,
                  "lon": -97.744,
                  "tags": {
                    "amenity": "cafe"
                  }
                },
                {
                  "type": "node",
                  "id": 103,
                  "lat": 30.269,
                  "lon": -97.745,
                  "tags": {
                    "name": "Alpha Roasters",
                    "amenity": "cafe",
                    "addr:street": "Main St"
                  }
                },
                {
                  "type": "way",
                  "id": 204,
                  "center": { "lat": 30.270, "lon": -97.746 },
                  "tags": {
                    "name": "Zeta Bakery",
                    "shop": "bakery",
                    "addr:housenumber": "12",
                    "addr:street": "Oak Ave",
                    "contact:phone": "+1 512 555 0144",
                    "opening_hours": "Mo-Sa 07:00-18:00"
                  }
                },
                {
                  "type": "node",
                  "id": 205,
                  "lat": 30.2701,
                  "lon": -97.7461,
                  "tags": {
                    "name": "Zeta Bakery",
                    "shop": "bakery",
                    "addr:housenumber": "12",
                    "addr:street": "Oak Ave"
                  }
                },
                {
                  "type": "node",
                  "id": 206,
                  "lat": 30.271,
                  "lon": -97.747,
                  "tags": {
                    "name": "ContactUrl Spot",
                    "contact:url": "https://example.org"
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = BusinessUtils.parseOverpassResponse(payload, BusinessCategory.CAFES_BAKERIES, "Austin")
        assertEquals(2, parsed.size)
        // Phone-ready entry must be sorted first
        assertEquals("Zeta Bakery", parsed[0].name)
        assertEquals("way_204", parsed[0].osmKey)
        assertEquals("12 Oak Ave", parsed[0].address)
        assertEquals("+1 512 555 0144", parsed[0].phone)
        assertEquals("Alpha Roasters", parsed[1].name)
        assertFalse(parsed[1].hasPhone)
    }

    @Test
    fun `parseNominatimResponse handles valid empty and malformed entries`() {
        val valid = """[{"lat":"31.5204","lon":"74.3587","name":"Lahore","display_name":"Lahore, Punjab, Pakistan"}]"""
        val loc = BusinessUtils.parseNominatimResponse(valid, "Lahore")
        assertNotNull(loc)
        assertEquals("Lahore", loc!!.shortName)
        assertEquals(31.5204, loc.latitude, 0.0001)
        assertEquals(74.3587, loc.longitude, 0.0001)

        assertNull(BusinessUtils.parseNominatimResponse("[]", "Nowhere"))
        assertNull(BusinessUtils.parseNominatimResponse("", "Empty"))
        assertNull(BusinessUtils.parseNominatimResponse("""[{"name":"MissingCoords"}]""", "Bad"))
    }

    @Test
    fun `buildOverpassQuery clamps radius and excludes website tags`() {
        val query = BusinessUtils.buildOverpassQuery(
            category = BusinessCategory.CAFES_BAKERIES,
            centerLat = 30.2672,
            centerLon = -97.7431,
            radiusMeters = 999_999
        )
        assertTrue(query.contains("around:15000,30.267200,-97.743100"))
        assertTrue(query.contains("""[!"website"]"""))
        assertTrue(query.contains("""[!"contact:website"]"""))
        assertTrue(query.contains("""[!"url"]"""))
        assertTrue(query.contains("""[!"contact:url"]"""))
    }

    @Test
    fun `html fence stripping validation and script sanitization prevent XSS in preview`() {
        val fenced = "```html\n<!DOCTYPE html><html><head><style>body{margin:0}</style></head><body><h1>Shop</h1><script>alert(1)</script></body></html>\n```"
        val cleaned = BusinessUtils.stripHtmlCodeFences(fenced)
        assertTrue(BusinessUtils.isValidGeneratedHtml(cleaned))
        assertFalse(cleaned.contains("```"))

        val safePreview = BusinessUtils.sanitizeHtmlForPreview(cleaned)
        assertFalse(safePreview.lowercase().contains("<script"))
        assertTrue(safePreview.contains("<h1>Shop</h1>"))

        assertFalse(BusinessUtils.isValidGeneratedHtml("Hello world"))
    }

    @Test
    fun `safe slugs document ids and LeadStatus fallback are robust`() {
        assertEquals("node_123_abc", BusinessUtils.safeDocumentId("node/123 abc"))
        assertEquals("barton-creek-roasters-website.html", BusinessUtils.safeFileSlug("Barton Creek Roasters!"))
        assertEquals("business-website.html", BusinessUtils.safeFileSlug("   "))

        assertEquals(LeadStatus.CONTACTED, LeadStatus.fromRaw("contacted"))
        assertEquals(LeadStatus.NEW, LeadStatus.fromRaw("UNKNOWN_FUTURE_STATUS"))
        assertEquals(LeadStatus.NEW, LeadStatus.fromRaw(null))

        val lead = Lead(
            osmKey = "node_55",
            businessName = "Test Cafe",
            category = "Cafes & Bakeries",
            city = "Austin",
            status = "REPLIED"
        )
        assertEquals(LeadStatus.REPLIED, lead.parsedStatus())
        assertEquals(BusinessCategory.CAFES_BAKERIES, lead.toOsmBusiness().category)
    }

    @Test
    fun `app resources contain synced app_name and provisioned firestore_database_id`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Client Finder", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.firestore_database_id).isNotBlank())
    }
}
