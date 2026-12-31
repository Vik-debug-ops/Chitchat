package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Firestore signaling channel for one-to-one WebRTC calls.
 * Media is transported peer-to-peer by WebRTC, never stored in Firestore.
 */
class CallSignalingRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    fun observeIncomingCalls(uid: String): Flow<List<CallSignal>> =
        db.collection(CALLS)
            .whereEqualTo("calleeId", uid)
            .whereEqualTo("status", STATUS_RINGING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(CallSignal::class.java)?.copy(id = doc.id)
                }
            }

    fun observeCall(callId: String): Flow<CallSignal?> =
        db.collection(CALLS).document(callId).snapshots().map { snapshot ->
            snapshot.toObject(CallSignal::class.java)?.copy(id = snapshot.id)
        }

    suspend fun createCall(
        callerId: String,
        calleeId: String,
        callType: CallType,
        offerSdp: String
    ): Result<String> = runCatching {
        require(callerId.isNotBlank() && calleeId.isNotBlank() && callerId != calleeId)
        require(offerSdp.isNotBlank() && offerSdp.length <= MAX_SDP_LENGTH)
        val ref = db.collection(CALLS).document()
        ref.set(
            mapOf(
                "callerId" to callerId,
                "calleeId" to calleeId,
                "callType" to callType.name,
                "status" to STATUS_RINGING,
                "offerSdp" to offerSdp,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        try {
            dispatchIncomingCallPush(ref.id)
        } catch (error: Exception) {
            Log.w("ChitChat", "Incoming call push could not be dispatched", error)
        }
        ref.id
    }.onFailure { if (it is CancellationException) throw it }

    private suspend fun dispatchIncomingCallPush(callId: String) = withContext(Dispatchers.IO) {
        val firebaseToken = FirebaseAuth.getInstance().currentUser
            ?.getIdToken(false)?.await()?.token
            ?: throw IllegalStateException("Sign-in expired")
        val connection = URL("https://ndwmkmyhlozirclcuule.supabase.co/functions/v1/chitchat-call-push")
            .openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("apikey", "sb_publishable_lIW163RzKnd70VEKp6MNOg_VOTSKyYT")
            connection.setRequestProperty("Authorization", "Bearer $firebaseToken")
            val payload = JSONObject().put("callId", callId).toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { it.write(payload) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("Call push returned HTTP $status: $detail")
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun acceptCall(callId: String, calleeId: String, answerSdp: String): Result<Unit> =
        updateCall(callId) {
            require(answerSdp.isNotBlank() && answerSdp.length <= MAX_SDP_LENGTH)
            mapOf(
                "status" to STATUS_ACCEPTED,
                "answerSdp" to answerSdp,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }

    suspend fun endCall(callId: String, uid: String): Result<Unit> =
        updateCall(callId) {
            mapOf(
                "status" to STATUS_ENDED,
                "endedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }

    suspend fun rejectCall(callId: String, uid: String): Result<Unit> =
        updateCall(callId) {
            mapOf(
                "status" to STATUS_REJECTED,
                "endedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }

    suspend fun addIceCandidate(
        callId: String,
        collectionName: String,
        candidate: String,
        sdpMid: String?,
        sdpMLineIndex: Int
    ): Result<Unit> = runCatching {
        require(collectionName == CALLER_CANDIDATES || collectionName == CALLEE_CANDIDATES)
        require(candidate.isNotBlank() && candidate.length <= 4096)
        db.collection(CALLS).document(callId).collection(collectionName).document()
            .set(
                mapOf(
                    "candidate" to candidate,
                    "sdpMid" to sdpMid,
                    "sdpMLineIndex" to sdpMLineIndex,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    fun observeCandidates(callId: String, collectionName: String): Flow<List<IceCandidateSignal>> =
        db.collection(CALLS).document(callId).collection(collectionName)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val candidate = doc.getString("candidate") ?: return@mapNotNull null
                    IceCandidateSignal(
                        candidate = candidate,
                        sdpMid = doc.getString("sdpMid"),
                        sdpMLineIndex = (doc.getLong("sdpMLineIndex") ?: 0L).toInt()
                    )
                }
            }

    suspend fun deleteCall(callId: String): Result<Unit> = runCatching {
        db.collection(CALLS).document(callId).delete().await()
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    private suspend fun updateCall(
        callId: String,
        fields: () -> Map<String, Any>
    ): Result<Unit> = runCatching {
        db.collection(CALLS).document(callId).update(fields()).await()
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    companion object {
        const val CALLS = "calls"
        const val CALLER_CANDIDATES = "callerCandidates"
        const val CALLEE_CANDIDATES = "calleeCandidates"
        const val STATUS_RINGING = "ringing"
        const val STATUS_ACCEPTED = "accepted"
        const val STATUS_REJECTED = "rejected"
        const val STATUS_ENDED = "ended"
        const val MAX_SDP_LENGTH = 100_000
    }
}

data class CallSignal(
    val id: String = "",
    val callerId: String = "",
    val calleeId: String = "",
    val callType: String = "VOICE",
    val status: String = "ringing",
    val offerSdp: String = "",
    val answerSdp: String = "",
    val endedBy: String = ""
)


data class IceCandidateSignal(
    val candidate: String,
    val sdpMid: String?,
    val sdpMLineIndex: Int
)
