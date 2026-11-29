package com.example.data

import android.content.Context
import com.example.R
import com.example.domain.GuitarTuning
import com.example.domain.TabNoteEvent
import com.example.domain.TabTranscription
import com.example.domain.TranscriptionResult
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TabRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeTranscriptions(userId: String): Flow<List<TabTranscription>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/transcriptions"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("transcriptions")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TabTranscription::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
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

    suspend fun saveTranscription(result: TranscriptionResult): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transcriptions"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("transcriptions")
            val docRef = if (result.id.isNotBlank() && result.id.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                col.document(result.id)
            } else {
                col.document()
            }
            docPath = docRef.path
            val payload = TabTranscription.toCreateMap(uid, result)
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleStar(tabId: String, starred: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transcriptions/$tabId"
        return try {
            val uid = requireUserId()
            require(tabId.isNotBlank()) { "Tab ID must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("transcriptions").document(tabId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "starred" to starred,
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

    suspend fun renameTranscription(tabId: String, newTitle: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transcriptions/$tabId"
        return try {
            val uid = requireUserId()
            val cleanTitle = newTitle.trim().take(120)
            require(tabId.isNotBlank() && cleanTitle.isNotEmpty()) {
                "Tab ID and title must not be blank."
            }
            val docRef = db.collection("users").document(uid)
                .collection("transcriptions").document(tabId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "title" to cleanTitle,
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

    suspend fun updateTranscriptionMapping(
        tabId: String,
        title: String,
        tuning: GuitarTuning,
        bpm: Int,
        events: List<TabNoteEvent>,
        asciiTab: String,
        leadEvents: List<TabNoteEvent> = emptyList(),
        rhythmEvents: List<TabNoteEvent> = emptyList()
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transcriptions/$tabId"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(120).ifBlank { "Untitled Stem" }
            val compact = events.take(2500).map { it.toCompactString() }
            val leadCompact = leadEvents.take(2500).map { it.toCompactString() }
            val rhythmCompact = rhythmEvents.take(2500).map { it.toCompactString() }
            require(tabId.isNotBlank()) { "Tab ID must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("transcriptions").document(tabId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "title" to cleanTitle,
                    "tuningId" to tuning.id.take(40),
                    "tuningName" to tuning.name.take(80),
                    "tuningMidi" to tuning.openStringMidi.map { it.toLong() },
                    "bpm" to bpm.toLong().coerceIn(30L, 300L),
                    "noteCount" to compact.size.toLong().coerceIn(0L, 10000L),
                    "asciiTab" to asciiTab.take(150000),
                    "eventsCompact" to compact,
                    "leadEventsCompact" to leadCompact,
                    "rhythmEventsCompact" to rhythmCompact,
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

    suspend fun deleteTranscription(tabId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transcriptions/$tabId"
        return try {
            val uid = requireUserId()
            require(tabId.isNotBlank()) { "Tab ID must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("transcriptions").document(tabId)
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
