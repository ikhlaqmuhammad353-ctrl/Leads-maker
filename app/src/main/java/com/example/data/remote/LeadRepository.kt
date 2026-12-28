package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.Lead
import com.example.data.model.LeadStatus
import com.example.data.model.OsmBusiness
import com.example.data.util.BusinessUtils
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LeadRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Please sign in with Google before saving leads.")
        }
        return uid
    }

    private fun leadsCollection(uid: String) =
        db.collection("users").document(uid).collection("leads")

    fun observeLeads(expectedUid: String): Flow<List<Lead>> = flow {
        val uid = requireUserId()
        require(uid == expectedUid) { "Account changed; please reload." }
        val path = "users/$uid/leads"
        emitAll(
            leadsCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Lead::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertLead(
        business: OsmBusiness,
        status: LeadStatus? = null,
        outreachMessage: String? = null,
        phoneOverride: String? = null,
        websiteGenerated: Boolean? = null,
        websiteNotes: String? = null,
        existingLead: Lead? = null
    ): Result<Unit> {
        val docId = BusinessUtils.safeDocumentId(business.osmKey)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/leads/$docId"
        return try {
            val uid = requireUserId()
            val docRef = leadsCollection(uid).document(docId)
            docPath = docRef.path

            val safeName = business.name.trim().take(160)
            require(safeName.isNotEmpty()) { "Business name is required." }

            val safeCategory = business.category.label.trim().take(80).ifEmpty { "Local Business" }
            val safeCity = business.city.trim().take(120).ifEmpty { "Unknown City" }
            val safeAddress = business.address.trim().take(240)
            val safePhone = (phoneOverride ?: existingLead?.phone ?: business.phone).trim().take(40)
            val safeHours = business.openingHours.trim().take(200)
            val safeStatus = (status ?: existingLead?.parsedStatus() ?: LeadStatus.NEW).name
            val safeMessage = (outreachMessage ?: existingLead?.outreachMessage.orEmpty()).trim().take(2000)
            val safeWebsiteGenerated = websiteGenerated ?: existingLead?.websiteGenerated ?: false
            val safeWebsiteNotes = (websiteNotes ?: existingLead?.websiteNotes.orEmpty()).trim().take(1000)

            val snapshot = existingLead ?: docRef.get().await().let { doc ->
                if (doc.exists()) {
                    doc.toObject(Lead::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }

            if (snapshot == null) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "osmKey" to docId,
                    "businessName" to safeName,
                    "category" to safeCategory,
                    "city" to safeCity,
                    "address" to safeAddress,
                    "phone" to safePhone,
                    "openingHours" to safeHours,
                    "latitude" to business.latitude.coerceIn(-90.0, 90.0),
                    "longitude" to business.longitude.coerceIn(-180.0, 180.0),
                    "status" to safeStatus,
                    "outreachMessage" to safeMessage,
                    "websiteGenerated" to safeWebsiteGenerated,
                    "websiteNotes" to safeWebsiteNotes,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                // Partial update: preserve immutable userId, osmKey, createdAt
                val updatePayload = mapOf(
                    "businessName" to safeName,
                    "category" to safeCategory,
                    "city" to safeCity,
                    "address" to safeAddress,
                    "phone" to safePhone,
                    "openingHours" to safeHours,
                    "latitude" to business.latitude.coerceIn(-90.0, 90.0),
                    "longitude" to business.longitude.coerceIn(-180.0, 180.0),
                    "status" to safeStatus,
                    "outreachMessage" to safeMessage,
                    "websiteGenerated" to safeWebsiteGenerated,
                    "websiteNotes" to safeWebsiteNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (existingLead == null) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateLeadStatus(osmKey: String, status: LeadStatus): Result<Unit> {
        val docId = BusinessUtils.safeDocumentId(osmKey)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/leads/$docId"
        return try {
            val uid = requireUserId()
            val docRef = leadsCollection(uid).document(docId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteLead(osmKey: String): Result<Unit> {
        val docId = BusinessUtils.safeDocumentId(osmKey)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/leads/$docId"
        return try {
            val uid = requireUserId()
            val docRef = leadsCollection(uid).document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
