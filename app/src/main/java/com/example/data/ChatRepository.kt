
package com.example.data

import android.content.Context
import android.net.Uri
import com.example.ui.theme.AvatarColorPalette
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance()
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    // --- Push Notifications ---

    private suspend fun sendPushNotification(
        chatId: String,
        messageId: String,
        messageType: MessageType
    ) {
        if (messageType != MessageType.TEXT) return

        try {
            val idToken = auth.currentUser
                ?.getIdToken(false)
                ?.await()
                ?.token
                ?: return

            withContext(Dispatchers.IO) {
                val connection = URL(
                    "https://chitchat-notifications.smartmetermvvnl.workers.dev"
                ).openConnection() as HttpURLConnection

                try {
                    connection.requestMethod = "POST"
                    connection.connectTimeout = 15000
                    connection.readTimeout = 20000
                    connection.doOutput = true

                    connection.setRequestProperty(
                        "Authorization",
                        "Bearer $idToken"
                    )

                    connection.setRequestProperty(
                        "Content-Type",
                        "application/json"
                    )

                    val requestBody = JSONObject()
                        .put("chatId", chatId)
                        .put("messageId", messageId)
                        .toString()

                    connection.outputStream.use { output ->
                        output.write(requestBody.toByteArray(Charsets.UTF_8))
                    }

                    val statusCode = connection.responseCode

                    if (statusCode !in 200..299) {
                        android.util.Log.e(
                            "ChitChatNotification",
                            "Worker request failed: HTTP $statusCode"
                        )
                    } else {
                        android.util.Log.d(
                            "ChitChatNotification",
                            "Notification request successful"
                        )
                    }
                } finally {
                    connection.disconnect()
                }
            }
        } catch (e: CancellationException) {
            android.util.Log.w(
                "ChitChatNotification",
                "Notification request cancelled"
            )
        } catch (e: Exception) {
            android.util.Log.e(
                "ChitChatNotification",
                "Notification request error",
                e
            )
        }
    }

    private fun defaultAvatarColorFor(uid: String): String {
        val index = abs(uid.hashCode()) % AvatarColorPalette.size
        return AvatarColorPalette[index]
    }

    // --- Profile Bootstrap & Updates ---

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val privateRef = db.collection("users").document(uid)
        val directoryRef = db.collection("directory_profiles").document(uid)
        val presenceRef = db.collection("user_presence").document(uid)
        val receiptRef = db.collection("user_receipt_preferences").document(uid)

        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Signed-in user changed." }

            val existingPrivate = privateRef.get().await()

            // Older accounts may predate the explicit onboarding flag. Treat them as
            // incomplete so every account is asked to choose its ChitChat display name.
            if (existingPrivate.exists() && !existingPrivate.contains("nameSetupComplete")) {
                privateRef.update(
                    mapOf(
                        "nameSetupComplete" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val fallbackName = (
                user.displayName?.trim()?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                    ?: "ChitChat User"
                ).take(80)

            val fallbackPhoto = user.photoUrl?.toString()?.take(500)
            val defaultColor = defaultAvatarColorFor(uid)

            if (!existingPrivate.exists()) {
                val privatePayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to fallbackName,
                    "about" to "Hey there! I am using ChitChat.",
                    "avatarColor" to defaultColor,
                    "nameSetupComplete" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                user.email?.takeIf { it.isNotBlank() }?.let {
                    privatePayload["email"] = it.take(160)
                }

                fallbackPhoto?.let {
                    privatePayload["photoUrl"] = it
                }

                privateRef.set(privatePayload).await()

            }

            val currentPrivate = privateRef.get().await()
            val profileName = currentPrivate.getString("displayName") ?: fallbackName
            val profileAbout = currentPrivate.getString("about") ?: "Hey there! I am using ChitChat."
            val profileColor = currentPrivate.getString("avatarColor") ?: defaultColor
            val profilePhoto = currentPrivate.getString("photoUrl") ?: fallbackPhoto
            val directoryPayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "displayName" to profileName,
                "about" to profileAbout,
                "avatarColor" to profileColor,
                "discoverable" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            profilePhoto?.let { directoryPayload["photoUrl"] = it }
            directoryRef.set(directoryPayload).await()

            val visibility = currentPrivate.getString("lastSeenVisibility") ?: "CONTACTS"
            presenceRef.set(
                mapOf(
                    "userId" to uid,
                    "online" to true,
                    "lastSeenVisibility" to visibility,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            receiptRef.set(
                mapOf(
                    "userId" to uid,
                    "readReceiptsEnabled" to (currentPrivate.getBoolean("readReceiptsEnabled") ?: true),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, privateRef.path)
            Result.failure(e)
        }
    }

    fun observeMyPrivateProfile(uid: String): Flow<UserPrivate?> = flow {
        val path = "users/$uid"

        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        UserPrivate::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logIfActiveUser(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeDirectoryProfiles(uid: String): Flow<List<PublicProfile>> = flow {
        val path = "directory_profiles"

        emitAll(
            db.collection(path)
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { document ->
                        val profile = document.toObject(
                            PublicProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: return@mapNotNull null
                        val presence = runCatching {
                            db.collection("user_presence").document(profile.userId).get().await()
                        }.getOrNull()
                        profile.copy(
                            online = presence?.getBoolean("online") ?: false,
                            lastSeenVisibility = presence?.getString("lastSeenVisibility") ?: "NOBODY",
                            lastSeenAt = presence?.getTimestamp("lastSeenAt")
                        )
                    }.sortedBy { it.displayName.lowercase() }
                }
                .catch { error ->
                    logIfActiveUser(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun updateProfile(
        displayName: String,
        about: String,
        avatarColor: String
    ): Result<Unit> {
        val safeName = displayName.trim().take(80)
        val safeAbout = about.trim().take(200)

        if (safeName.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Display name cannot be empty.")
            )
        }

        val uid = auth.currentUser?.uid
            ?: return Result.failure(
                IllegalStateException("Not signed in.")
            )

        val path = "users/$uid"

        return try {
            val batch = db.batch()

            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "displayName" to safeName,
                    "about" to safeAbout,
                    "avatarColor" to avatarColor,
                    "nameSetupComplete" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.update(
                db.collection("directory_profiles").document(uid),
                mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "about" to safeAbout,
                    "avatarColor" to avatarColor,
                    "discoverable" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePhoto(context: Context, uri: Uri): Result<Unit> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Not signed in."))
        return try {
            val token = user.getIdToken(false).await().token
                ?: throw IllegalStateException("Sign-in expired. Please sign in again.")
            val photoUrl = MediaStorage.uploadProfilePhoto(context, uri, token)
            val batch = db.batch()
            batch.update(
                db.collection("users").document(user.uid),
                mapOf("photoUrl" to photoUrl, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.update(
                db.collection("directory_profiles").document(user.uid),
                mapOf("photoUrl" to photoUrl, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${user.uid}")
            Result.failure(e)
        }
    }

    // --- Chats ---

    fun observeChats(uid: String): Flow<List<Chat>> = flow {
        val path = "chats"

        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        Chat::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    .filterNot { uid in it.hiddenFor }
                    .sortedByDescending {
                        it.lastMessageAt
                            ?: it.updatedAt
                            ?: it.createdAt
                            ?: Timestamp(0, 0)
                    }
                }
                .catch { error ->
                    logIfActiveUser(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun getOrCreateDirectChat(
        me: PublicProfile,
        peer: PublicProfile
    ): Result<String> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(
                IllegalStateException("Not signed in.")
            )

        val sortedIds = if (me.userId == peer.userId) {
            listOf(me.userId)
        } else {
            listOf(me.userId, peer.userId).sorted()
        }

        val chatId = if (sortedIds.size == 1) {
            "self_${me.userId}"
        } else {
            "${sortedIds[0]}_${sortedIds[1]}"
        }

        val chatRef = db.collection("chats").document(chatId)

        return try {
            check(uid == me.userId) { "Signed-in user mismatch." }

            val existing = chatRef.get().await()

            if (!existing.exists()) {
                val names = mutableMapOf(me.userId to me.displayName.take(80))
                val colors = mutableMapOf(me.userId to me.avatarColor)
                val photos = mutableMapOf<String, String>()
                val unread = mutableMapOf(me.userId to 0L)

                me.photoUrl?.takeIf { it.isNotBlank() }?.let {
                    photos[me.userId] = it.take(500)
                }

                if (peer.userId != me.userId) {
                    names[peer.userId] = peer.displayName.take(80)
                    colors[peer.userId] = peer.avatarColor
                    unread[peer.userId] = 0L

                    peer.photoUrl?.takeIf { it.isNotBlank() }?.let {
                        photos[peer.userId] = it.take(500)
                    }
                }

                val payload = mutableMapOf<String, Any>(
                    "memberUids" to sortedIds,
                    "memberNames" to names,
                    "memberColors" to colors,
                    "chatType" to "DIRECT",
                    "createdBy" to me.userId,
                    "lastMessageText" to if (peer.userId == me.userId) {
                        "Message yourself — notes & reminders"
                    } else {
                        ""
                    },
                    "lastMessageSenderId" to me.userId,
                    "lastMessageType" to "TEXT",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "unreadCounts" to unread,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                if (photos.isNotEmpty()) {
                    payload["memberPhotos"] = photos
                }

                chatRef.set(payload).await()
            }

            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, chatRef.path)
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        me: PublicProfile,
        title: String,
        members: List<PublicProfile>
    ): Result<String> {
        val safeTitle = title.trim().take(80)

        if (safeTitle.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Group title cannot be empty.")
            )
        }

        val uid = auth.currentUser?.uid
            ?: return Result.failure(
                IllegalStateException("Not signed in.")
            )

        val docRef = db.collection("chats").document()

        return try {
            check(uid == me.userId) { "Signed-in user mismatch." }

            val allMembers = (listOf(me) + members)
                .distinctBy { it.userId }
                .take(20)

            val memberUids = allMembers.map { it.userId }
            val memberNames = allMembers.associate {
                it.userId to it.displayName.take(80)
            }
            val memberColors = allMembers.associate {
                it.userId to it.avatarColor
            }

            val memberPhotos = allMembers.mapNotNull { member ->
                member.photoUrl
                    ?.takeIf { it.isNotBlank() }
                    ?.let { member.userId to it.take(500) }
            }.toMap()

            val unread = allMembers.associate {
                it.userId to 0L
            }

            val payload = mutableMapOf<String, Any>(
                "memberUids" to memberUids,
                "memberNames" to memberNames,
                "memberColors" to memberColors,
                "chatType" to "GROUP",
                "groupTitle" to safeTitle,
                "createdBy" to me.userId,
                "lastMessageText" to "${me.displayName} created group \"$safeTitle\"",
                "lastMessageSenderId" to me.userId,
                "lastMessageType" to "SYSTEM",
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "unreadCounts" to unread,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            if (memberPhotos.isNotEmpty()) {
                payload["memberPhotos"] = memberPhotos
            }

            docRef.set(payload).await()

            val sysRef = docRef.collection("messages").document()

            sysRef.set(
                mapOf(
                    "chatId" to docRef.id,
                    "senderId" to me.userId,
                    "senderName" to me.displayName.take(80),
                    "memberUids" to memberUids,
                    "text" to "${me.displayName} created \"$safeTitle\"",
                    "messageType" to "SYSTEM",
                    "readBy" to listOf(me.userId),
                    "edited" to false,
                    "deleted" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            docRef.update(
                mapOf(
                    "lastMessageId" to sysRef.id,
                    "lastMessageReadBy" to listOf(me.userId)
                )
            ).await()

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupTitle(chatId: String, title: String): Result<Unit> {
        val safeTitle = title.trim().take(80)
        if (safeTitle.isBlank()) {
            return Result.failure(IllegalArgumentException("Group name cannot be empty."))
        }

        return try {
            val uid = requireUserId()
            val ref = db.collection("chats").document(chatId)
            val snapshot = ref.get().await()
            check(snapshot.exists()) { "Group no longer exists." }
            check(snapshot.getString("chatType") == "GROUP") { "This conversation is not a group." }
            check(snapshot.getString("createdBy") == uid) { "Only the group admin can rename this group." }
            ref.update(
                mapOf(
                    "groupTitle" to safeTitle,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun addGroupMembers(chatId: String, membersToAdd: List<PublicProfile>): Result<Unit> {
        return try {
            val uid = requireUserId()
            val ref = db.collection("chats").document(chatId)
            val snapshot = ref.get().await()
            check(snapshot.exists()) { "Group no longer exists." }
            check(snapshot.getString("chatType") == "GROUP") { "This conversation is not a group." }
            check(snapshot.getString("createdBy") == uid) { "Only the group admin can add members." }
            val currentMembers = (snapshot.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
            val eligible = membersToAdd.distinctBy { it.userId }
                .filter { it.userId.isNotBlank() && it.userId !in currentMembers }
            check(eligible.isNotEmpty()) { "Select at least one new member." }
            check(currentMembers.size + eligible.size <= 20) { "Groups can have up to 20 members." }
            fun existingMap(field: String): MutableMap<String, Any> =
                ((snapshot.get(field) as? Map<*, *>)?.entries
                    ?.mapNotNull { (key, value) -> if (key is String && value != null) key to value else null }
                    ?.toMap() ?: emptyMap()).toMutableMap()
            val names = existingMap("memberNames")
            val colors = existingMap("memberColors")
            val photos = existingMap("memberPhotos")
            val unread = existingMap("unreadCounts")
            eligible.forEach { member ->
                names[member.userId] = member.displayName.take(80)
                colors[member.userId] = member.avatarColor
                member.photoUrl?.takeIf { it.isNotBlank() }?.let { photos[member.userId] = it.take(500) }
                unread[member.userId] = 0L
            }
            ref.update(mapOf(
                "memberUids" to (currentMembers + eligible.map { it.userId }),
                "memberNames" to names,
                "memberColors" to colors,
                "memberPhotos" to photos,
                "unreadCounts" to unread,
                "updatedAt" to FieldValue.serverTimestamp()
            )).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun deleteGroup(chatId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val groupRef = db.collection("chats").document(chatId)
            val group = groupRef.get().await()
            check(group.exists() && group.getString("chatType") == "GROUP") {
                "This group no longer exists."
            }
            check(group.getString("createdBy") == uid) {
                "Only the group creator can delete this group."
            }

            // Bounded batches keep group deletion available on Firebase Spark,
            // without requiring a paid Cloud Function.
            while (true) {
                val page = groupRef.collection("messages")
                    .whereArrayContains("memberUids", uid)
                    .limit(400)
                    .get()
                    .await()
                if (page.isEmpty) break
                val batch = db.batch()
                page.documents.forEach { message -> batch.delete(message.reference) }
                batch.commit().await()
            }
            groupRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeGroupMember(chatId: String, memberId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val ref = db.collection("chats").document(chatId)
            val snapshot = ref.get().await()
            check(snapshot.exists()) { "Group no longer exists." }
            check(snapshot.getString("chatType") == "GROUP") { "This conversation is not a group." }
            check(snapshot.getString("createdBy") == uid) { "Only the group admin can remove members." }
            check(memberId != uid) { "The group admin cannot remove themselves." }

            val members = (snapshot.get("memberUids") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            check(memberId in members) { "This member is no longer in the group." }
            check(members.size > 1) { "A group must have at least one member." }

            fun stringMap(field: String): Map<String, String> =
                (snapshot.get(field) as? Map<*, *>)
                    ?.entries
                    ?.mapNotNull { (key, value) ->
                        if (key is String && value is String && key != memberId) key to value else null
                    }
                    ?.toMap()
                    .orEmpty()

            val unreadCounts = (snapshot.get("unreadCounts") as? Map<*, *>)
                ?.entries
                ?.mapNotNull { (key, value) ->
                    if (key is String && key != memberId && value is Number) key to value.toLong() else null
                }
                ?.toMap()
                .orEmpty()

            ref.update(
                mapOf(
                    "memberUids" to members.filterNot { it == memberId },
                    "memberNames" to stringMap("memberNames"),
                    "memberColors" to stringMap("memberColors"),
                    "memberPhotos" to stringMap("memberPhotos"),
                    "unreadCounts" to unreadCounts,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    // --- Messages ---

    fun observeMessages(
        chatId: String,
        uid: String
    ): Flow<List<Message>> = flow {
        val path = "chats/$chatId/messages"

        emitAll(
            db.collection("chats").document(chatId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    val now = System.currentTimeMillis()
                    val expiredDocuments = snap.documents.filter { document ->
                        val expiresAt = document.getTimestamp("expiresAt")
                        expiresAt != null && expiresAt.toDate().time <= now
                    }
                    // Spark-compatible cleanup: any current chat member may delete
                    // a message only after its server-enforced expiry timestamp.
                    expiredDocuments.forEach { document ->
                        document.reference.delete()
                    }

                    snap.toObjects(
                        Message::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                        .filterNot { message ->
                            uid in message.deletedFor ||
                                (message.expiresAt != null && message.expiresAt.toDate().time <= now)
                        }
                        .sortedBy {
                            it.createdAt ?: Timestamp(0, 0)
                        }
                }
                .catch { error ->
                    logIfActiveUser(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun sendMessage(
        chat: Chat,
        senderName: String,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        replyTo: Message? = null,
        mediaPath: String? = null,
        mediaName: String? = null,
        mediaMimeType: String? = null,
        mediaSize: Long = 0L
    ): Result<Unit> {
        val safeText = text.trim().take(2000)

        if (safeText.isBlank() && mediaPath.isNullOrBlank()) {
            return Result.failure(
                IllegalArgumentException("Message cannot be empty.")
            )
        }

        val path = "chats/${chat.id}/messages"

        return try {
            val uid = requireUserId()
            val chatRef = db.collection("chats").document(chat.id)
            val msgRef = chatRef.collection("messages").document()

            val msgPayload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.ifBlank {
                    "ChitChat User"
                }.take(80),
                "memberUids" to chat.memberUids,
                "text" to safeText,
                "messageType" to messageType.name,
                "readBy" to listOf(uid),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val privateSettings = db.collection("users").document(uid).get().await()
            if (privateSettings.getBoolean("disappearingMessagesEnabled") == true) {
                msgPayload["expiresAt"] = Timestamp(
                    java.util.Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
                )
            }

            if (replyTo != null && replyTo.id.isNotBlank()) {
                msgPayload["replyToId"] = replyTo.id.take(128)
                msgPayload["replyToText"] = replyTo.text.take(200)
                msgPayload["replyToSender"] = replyTo.senderName.take(80)
            }

            if (!mediaPath.isNullOrBlank()) {
                msgPayload["mediaPath"] = mediaPath.take(500)
                msgPayload["mediaName"] = mediaName?.take(120) ?: "Attachment"
                msgPayload["mediaMimeType"] = mediaMimeType?.take(120) ?: "application/octet-stream"
                msgPayload["mediaSize"] = mediaSize.coerceAtLeast(0L)
            }

            val updatedUnreads = chat.memberUids.associate { memberId ->
                val currentCount = chat.unreadFor(memberId)
                memberId to if (memberId == uid) {
                    0L
                } else {
                    (currentCount + 1).toLong()
                }
            }

            val batch = db.batch()

            batch.set(msgRef, msgPayload)

            batch.update(
                chatRef,
                mapOf(
                    "lastMessageText" to safeText.take(500),
                    "lastMessageSenderId" to uid,
                    "lastMessageId" to msgRef.id,
                    "lastMessageReadBy" to listOf(uid),
                    "lastMessageType" to messageType.name,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "unreadCounts" to updatedUnreads,
                    "hiddenFor" to FieldValue.arrayRemove(*chat.memberUids.toTypedArray()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()

            sendPushNotification(
                chatId = chat.id,
                messageId = msgRef.id,
                messageType = messageType
            )

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }


    suspend fun uploadAndSendMedia(
        context: Context,
        chat: Chat,
        senderName: String,
        uri: android.net.Uri
    ): Result<Unit> {
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("Please sign in again.")
            val token = user.getIdToken(false).await().token
                ?: throw IllegalStateException("Could not verify your sign-in.")
            val media = MediaStorage.upload(context, uri, chat.id, token)
            val sendResult = sendMessage(
                chat = chat,
                senderName = senderName,
                text = media.name,
                messageType = MessageType.MEDIA,
                mediaPath = media.path,
                mediaName = media.name,
                mediaMimeType = media.mimeType,
                mediaSize = media.size
            )
            if (sendResult.isFailure) {
                try {
                    MediaStorage.deleteUploadedMedia(media.path, chat.id, token)
                } catch (cleanupError: CancellationException) {
                    throw cleanupError
                } catch (cleanupError: Exception) {
                    android.util.Log.w(
                        "ChitChatMedia",
                        "Could not clean up an unreferenced upload",
                        cleanupError
                    )
                }
            }
            sendResult
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markChatRead(
        chat: Chat,
        messages: List<Message>
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)

        val unreadMessages = messages.filter {
            it.senderId != uid && !it.readBy.contains(uid)
        }
        val senderReceiptPreferences = mutableMapOf<String, Boolean>()
        unreadMessages.map { it.senderId }.distinct().forEach { senderId ->
            val senderProfile = runCatching {
                db.collection("user_receipt_preferences").document(senderId).get().await()
            }.getOrNull()
            senderReceiptPreferences[senderId] =
                senderProfile?.getBoolean("readReceiptsEnabled") ?: true
        }
        val receiptEnabledMessages = unreadMessages.filter {
            senderReceiptPreferences[it.senderId] != false
        }

        val needsChatReset = chat.unreadFor(uid) > 0

        if (unreadMessages.isEmpty() && !needsChatReset) {
            return Result.success(Unit)
        }

        return try {
            val batch = db.batch()

            if (needsChatReset) {
                val updatedUnreads = chat.memberUids.associate { memberId ->
                    memberId to if (memberId == uid) {
                        0L
                    } else {
                        chat.unreadFor(memberId).toLong()
                    }
                }

                batch.update(
                    db.collection("chats").document(chat.id),
                    mapOf(
                        "unreadCounts" to updatedUnreads,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (chat.lastMessageId.isNotBlank() &&
                receiptEnabledMessages.any { it.id == chat.lastMessageId } &&
                senderReceiptPreferences[chat.lastMessageSenderId] != false
            ) {
                batch.update(
                    db.collection("chats").document(chat.id),
                    mapOf(
                        "lastMessageReadBy" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            receiptEnabledMessages.take(25).forEach { msg ->
                val newReadBy = (msg.readBy + uid).distinct().take(20)

                batch.update(
                    db.collection("chats").document(chat.id)
                        .collection("messages").document(msg.id),
                    mapOf(
                        "readBy" to newReadBy,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.UPDATE,
                "chats/${chat.id}"
            )
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(
        chatId: String,
        message: Message,
        emoji: String
    ): Result<Unit> {
        val path = "chats/$chatId/messages/${message.id}"

        return try {
            val uid = requireUserId()
            val updated = message.reactions.toMutableMap()

            if (updated[uid] == emoji) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji
            }

            db.collection("chats").document(chatId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reactions" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(
        chat: Chat,
        messageId: String,
        newText: String
    ): Result<Unit> {
        val safeText = newText.trim().take(2000)

        if (safeText.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Edited message cannot be empty.")
            )
        }

        val path = "chats/${chat.id}/messages/$messageId"

        return try {
            requireUserId()

            db.collection("chats").document(chat.id)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to safeText,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversationForMe(chatId: String): Result<Unit> {
        val path = "chats/$chatId"

        return try {
            val uid = requireUserId()
            val chatRef = db.collection("chats").document(chatId)
            val snapshot = chatRef.get().await()
            check(snapshot.exists()) { "Chat not found." }
            val members = snapshot.get("memberUids") as? List<*>
            check(members?.contains(uid) == true) { "You are not a member of this chat." }

            chatRef.update(
                mapOf(
                    "hiddenFor" to FieldValue.arrayUnion(uid),
                    "unreadCounts.$uid" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearChatForMe(chatId: String): Result<Unit> {
        val path = "chats/$chatId"

        return try {
            val uid = requireUserId()
            val chatRef = db.collection("chats").document(chatId)

            val chatSnapshot = chatRef.get().await()
            check(chatSnapshot.exists()) { "Chat not found." }
            val members = chatSnapshot.get("memberUids") as? List<*>
            check(members?.contains(uid) == true) { "You are not a member of this chat." }

            val messages = chatRef.collection("messages")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()

            // Firestore batches allow at most 500 writes. Keep a safety margin.
            messages.documents.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { message ->
                    batch.update(
                        message.reference,
                        mapOf(
                            "deletedFor" to FieldValue.arrayUnion(uid),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }

            // This timestamp is per-user, so the other member's chat preview is untouched.
            chatRef.update(
                mapOf(
                    "clearedAt.$uid" to FieldValue.serverTimestamp(),
                    "unreadCounts.$uid" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForMe(
        chatId: String,
        messageId: String
    ): Result<Unit> {
        val path = "chats/$chatId/messages/$messageId"

        return try {
            val uid = requireUserId()

            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "deletedFor" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(
        chat: Chat,
        messageId: String
    ): Result<Unit> {
        val path = "chats/${chat.id}/messages/$messageId"

        return try {
            val uid = requireUserId()

            val messageRef = db.collection("chats").document(chat.id)
                .collection("messages").document(messageId)

            val snapshot = messageRef.get().await()

            check(snapshot.exists()) {
                "Message not found."
            }

            check(snapshot.getString("senderId") == uid) {
                "You can only delete your own messages for everyone."
            }

            check(snapshot.getBoolean("deleted") != true) {
                "Message is already deleted."
            }

            val mediaPath = snapshot.getString("mediaPath")
            messageRef.update(
                mapOf(
                    "text" to "This message was deleted",
                    "deleted" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (!mediaPath.isNullOrBlank()) {
                val token = auth.currentUser?.getIdToken(false)?.await()?.token
                if (!token.isNullOrBlank()) {
                    try {
                        MediaStorage.deleteUploadedMedia(mediaPath, chat.id, token)
                    } catch (cleanupError: CancellationException) {
                        throw cleanupError
                    } catch (cleanupError: Exception) {
                        android.util.Log.w(
                            "ChitChatMedia",
                            "Could not remove media for a deleted message",
                            cleanupError
                        )
                    }
                }
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Status Updates ---

    fun observeStatuses(uid: String): Flow<List<StatusUpdate>> = flow {
        val path = "statuses"

        emitAll(
            db.collection(path)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        StatusUpdate::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending {
                        it.createdAt ?: Timestamp(0, 0)
                    }
                }
                .catch { error ->
                    logIfActiveUser(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun postStatus(
        author: PublicProfile,
        caption: String,
        bgStyle: String,
        mediaUrl: String? = null,
        mediaType: String? = null
    ): Result<Unit> {
        val safeCaption = caption.trim().take(300)
        if (safeCaption.isBlank() && mediaUrl.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Add a caption or choose a photo/video."))
        }
        if (!mediaUrl.isNullOrBlank() && mediaType !in setOf("IMAGE", "VIDEO")) {
            return Result.failure(IllegalArgumentException("Invalid status media type."))
        }

        val docRef = db.collection("statuses").document()

        return try {
            val uid = requireUserId()

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "authorName" to author.displayName.take(80),
                "authorAvatarColor" to author.avatarColor,
                "caption" to safeCaption,
                "bgStyle" to bgStyle,
                "viewerUids" to emptyList<String>(),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            mediaUrl?.takeIf { it.isNotBlank() }?.let { payload["mediaUrl"] = it.take(1000) }
            mediaType?.takeIf { it.isNotBlank() }?.let { payload["mediaType"] = it }

            author.photoUrl?.takeIf { it.isNotBlank() }?.let {
                payload["authorPhotoUrl"] = it.take(500)
            }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun markStatusViewed(
        status: StatusUpdate
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)

        if (
            status.userId == uid ||
            status.viewerUids.contains(uid) ||
            status.viewerUids.size >= 50
        ) {
            return Result.success(Unit)
        }

        val path = "statuses/${status.id}"

        return try {
            val updated = (status.viewerUids + uid).distinct().take(50)

            db.collection("statuses").document(status.id)
                .update(
                    mapOf(
                        "viewerUids" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> {
        val path = "statuses/$statusId"

        return try {
            requireUserId()

            db.collection("statuses").document(statusId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Call Logs ---

    fun observeCalls(uid: String): Flow<List<CallLog>> = flow {
        val path = "users/$uid/calls"

        emitAll(
            db.collection("users").document(uid)
                .collection("calls")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CallLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending {
                        it.createdAt ?: Timestamp(0, 0)
                    }
                }
                .catch { error ->
                    logIfActiveUser(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun logCall(
        peerId: String,
        peerName: String,
        peerAvatarColor: String,
        callType: CallType,
        direction: CallDirection,
        durationSeconds: Int
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(
                IllegalStateException("Not signed in.")
            )

        val docRef = db.collection("users").document(uid)
            .collection("calls").document()

        return try {
            docRef.set(
                mapOf(
                    "peerId" to peerId.take(128),
                    "peerName" to peerName.ifBlank {
                        "ChitChat User"
                    }.take(80),
                    "peerAvatarColor" to peerAvatarColor,
                    "callType" to callType.name,
                    "direction" to direction.name,
                    "durationSeconds" to durationSeconds.coerceIn(0, 86400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCallLog(callId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(
                IllegalStateException("Not signed in.")
            )

        val path = "users/$uid/calls/$callId"

        return try {
            db.collection("users").document(uid)
                .collection("calls").document(callId)
                .delete().await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logIfActiveUser(
        error: Throwable,
        op: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

        if (firestoreError == null && error is CancellationException) {
            return
        }

        val ex = firestoreError ?: (error as? Exception) ?: return

        if (auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(ex, op, path)
        }
    }
}
