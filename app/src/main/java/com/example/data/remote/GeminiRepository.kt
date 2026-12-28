package com.example.data.remote

import android.util.Log
import com.example.data.model.OsmBusiness
import com.example.data.model.OutreachTone
import com.example.data.model.WebsiteRequirements
import com.example.data.util.BusinessUtils
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class GeminiRepository {

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemText: String,
        maxTokens: Int
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = content { text(systemText) },
        generationConfig = generationConfig {
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val outreachSystemInstruction =
        "You write short, honest, respectful WhatsApp outreach messages for a freelance web designer contacting real local businesses that do not have a website listed on OpenStreetMap. Never invent fake reviews, awards, ratings, discounts, or personal visits. State clearly that you checked OpenStreetMap and did not see a website listed. Output plain text only with no markdown or quotation marks."

    private val websiteSystemInstruction =
        "You are an expert front-end developer who outputs complete, responsive, single-file HTML5 websites. Return ONLY valid raw HTML starting with <!DOCTYPE html> and ending with </html>. Put all CSS inline inside a single <style> block. Do NOT include external scripts, external image URLs that might break, tracking pixels, or markdown code fences. Never invent fake customer reviews, fake prices, fake phone numbers, or fake awards — only use facts explicitly provided by the user."

    private val primaryOutreachModel by lazy {
        createModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemText = outreachSystemInstruction,
            maxTokens = 1024
        )
    }

    private val fallbackOutreachModel by lazy {
        createModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemText = outreachSystemInstruction,
            maxTokens = 1024
        )
    }

    private val primaryWebsiteModel by lazy {
        createModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemText = websiteSystemInstruction,
            maxTokens = 8192
        )
    }

    private val fallbackWebsiteModel by lazy {
        createModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemText = websiteSystemInstruction,
            maxTokens = 8192
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; trying fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; trying fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamOutreachMessage(
        business: OsmBusiness,
        tone: OutreachTone,
        onPartialText: (String) -> Unit
    ): Result<String> {
        val locationText = business.address.ifBlank { business.city }
        val hoursClause = if (business.openingHours.isNotBlank()) {
            "Opening hours on OpenStreetMap: ${business.openingHours}."
        } else {
            "No opening hours listed."
        }
        val prompt = buildString {
            appendLine("Write a WhatsApp outreach message for this real local business:")
            appendLine("- Business Name: ${business.name}")
            appendLine("- Category: ${business.category.label}")
            appendLine("- Location: $locationText (${business.city})")
            appendLine("- $hoursClause")
            if (business.extraTagSummary.isNotBlank()) {
                appendLine("- Extra details: ${business.extraTagSummary}")
            }
            appendLine()
            appendLine("Tone: ${tone.instruction}.")
            appendLine("Mention honestly that you noticed no website is listed for them on OpenStreetMap and offer to share a simple mobile-friendly website preview showing their basic details and contact link.")
            appendLine("End with a polite, low-pressure yes/no question. Do not use placeholders like [Your Name] — end warmly without a signature placeholder.")
        }

        return try {
            val fullText = runWithFallback(primaryOutreachModel, fallbackOutreachModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onPartialText(buffer.toString())
                    }
                }
                buffer.toString().trim()
            }
            if (fullText.isBlank()) {
                Result.failure(IllegalStateException("Gemini returned an empty message. Please try again."))
            } else {
                Result.success(fullText)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Outreach message generation timed out", e)
            Result.failure(Exception("Message generation timed out. Check your connection and retry.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Outreach message generation failed", e)
            Result.failure(Exception(friendlyAiError(e), e))
        }
    }

    suspend fun streamWebsiteHtml(
        business: OsmBusiness,
        requirements: WebsiteRequirements,
        onPartialLength: (Int) -> Unit
    ): Result<String> {
        val cleanPhone = BusinessUtils.sanitizePhoneForWhatsApp(business.phone)
        val prompt = buildString {
            appendLine("Build a polished, mobile-first, single-file HTML5 website for this real business:")
            appendLine("- Name: ${business.name}")
            appendLine("- Category: ${business.category.label}")
            appendLine("- City: ${business.city}")
            if (business.address.isNotBlank()) appendLine("- Address: ${business.address}")
            if (business.phone.isNotBlank()) appendLine("- Phone: ${business.phone}")
            if (cleanPhone.isNotEmpty()) appendLine("- WhatsApp link: https://wa.me/$cleanPhone")
            if (business.openingHours.isNotBlank()) appendLine("- Hours: ${business.openingHours}")
            appendLine("- OpenStreetMap link: ${BusinessUtils.buildOsmMapUrl(business.latitude, business.longitude)}")
            appendLine()
            appendLine("Client requirements:")
            appendLine("- Visual color palette: ${requirements.themeStyle.paletteHint}")
            if (requirements.tagline.isNotBlank()) appendLine("- Tagline / summary: ${requirements.tagline}")
            if (requirements.servicesOrMenu.isNotBlank()) appendLine("- Services / menu items:\n${requirements.servicesOrMenu}")
            if (requirements.extraNotes.isNotBlank()) appendLine("- Extra notes: ${requirements.extraNotes}")
            appendLine()
            appendLine("Technical requirements:")
            appendLine("1. Start with <!DOCTYPE html> and end with </html>. Return raw HTML only.")
            appendLine("2. All CSS must be inline inside one <style> tag. No JavaScript <script> tags.")
            appendLine("3. No external images or CDNs that can break offline (use clean CSS typography, subtle geometric backgrounds, and crisp layout cards).")
            appendLine("4. Include hero section, about/services section (only facts provided), hours & address section, and clear call-to-action buttons (tel: and wa.me links if phone is provided, plus OpenStreetMap directions link).")
            appendLine("5. Ensure accessible color contrast and responsive layout for mobile and desktop screens.")
        }

        return try {
            val rawHtml = runWithFallback(primaryWebsiteModel, fallbackWebsiteModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onPartialLength(buffer.length)
                    }
                }
                buffer.toString()
            }
            val cleaned = BusinessUtils.stripHtmlCodeFences(rawHtml)
            if (!BusinessUtils.isValidGeneratedHtml(cleaned)) {
                Result.failure(
                    IllegalStateException("Generated output was not a complete HTML document. Please try again.")
                )
            } else {
                Result.success(cleaned)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Website HTML generation timed out", e)
            Result.failure(Exception("Website generation timed out. Try shorter requirements and retry.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Website HTML generation failed", e)
            Result.failure(Exception(friendlyAiError(e), e))
        }
    }

    private fun friendlyAiError(e: Exception): String {
        val msg = e.localizedMessage.orEmpty()
        return when {
            msg.contains("app check", ignoreCase = true) || msg.contains("403") ->
                "AI verification failed (App Check / HTTP 403). Please rebuild or reopen the app."
            msg.contains("429") || msg.contains("quota", ignoreCase = true) ->
                "Gemini rate limit reached. Please wait a moment and try again."
            msg.isNotBlank() -> msg
            else -> "Gemini generation failed. Please try again."
        }
    }
}
