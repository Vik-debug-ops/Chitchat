
package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ChatType {
    DIRECT, GROUP;

    companion object {
        fun safeValueOf(raw: String?): ChatType =
            entries.firstOrNull { it.name == raw } ?: DIRECT
    }
}

enum class MessageType {
    TEXT, MEDIA, CALL, SYSTEM;

    companion object {
        fun safeValueOf(raw: String?): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class CallType {
    VOICE, VIDEO;

    companion object {
        fun safeValueOf(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: VOICE
    }
}

enum class CallDirection {
    OUTGOING, INCOMING, MISSED;

    companion object {
        fun safeValueOf(raw: String?): CallDirection =
            entries.firstOrNull { it.name == raw } ?: OUTGOING
    }
}

@Keep
@IgnoreExtraProperties
data class UserPrivate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val about: String = "Hey there! I am using ChitChat.",
    val avatarColor: String = "#008069",
    val photoUrl: String? = null,
    val nameSetupComplete: Boolean = false,
    val lastSeenVisibility: String = "CONTACTS",
    val readReceiptsEnabled: Boolean = true,
    val disappearingMessagesEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val about: String = "Hey there! I am using ChitChat.",
    val avatarColor: String = "#008069",
    val photoUrl: String? = null,
    val discoverable: Boolean = true,
    val online: Boolean = false,
    val readReceiptsEnabled: Boolean = true,
    val lastSeenVisibility: String = "CONTACTS",
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Chat(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberColors: Map<String, String> = emptyMap(),
    val memberPhotos: Map<String, String> = emptyMap(),
    val chatType: String = "DIRECT",
    val groupTitle: String? = null,
    val createdBy: String = "",
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageId: String = "",
    val lastMessageReadBy: List<String> = emptyList(),
    val lastMessageType: String = "TEXT",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val unreadCounts: Map<String, Long> = emptyMap(),
    val clearedAt: Map<String, Timestamp> = emptyMap(),
    val hiddenFor: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isGroup(): Boolean = ChatType.safeValueOf(chatType) == ChatType.GROUP

    fun isSelfChat(currentUserId: String): Boolean =
        !isGroup() && memberUids.distinct().size == 1 &&
            memberUids.contains(currentUserId)

    fun titleFor(currentUserId: String): String {
        if (isGroup()) return groupTitle?.takeIf { it.isNotBlank() } ?: "Group Chat"
        if (isSelfChat(currentUserId)) return "${memberNames[currentUserId] ?: "You"} (You)"
        val peerId = memberUids.firstOrNull { it != currentUserId } ?: currentUserId
        return memberNames[peerId]?.takeIf { it.isNotBlank() } ?: "ChitChat User"
    }

    fun avatarColorFor(currentUserId: String): String {
        if (isGroup()) return "#008069"
        val peerId = memberUids.firstOrNull { it != currentUserId } ?: currentUserId
        return memberColors[peerId] ?: "#008069"
    }

    fun avatarPhotoFor(currentUserId: String): String? {
        if (isGroup()) return null
        val peerId = memberUids.firstOrNull { it != currentUserId } ?: currentUserId
        return memberPhotos[peerId]?.takeIf { it.isNotBlank() }
    }

    fun unreadFor(currentUserId: String): Int =
        (unreadCounts[currentUserId] as? Number)?.toInt() ?: 0

    fun peerIdFor(currentUserId: String): String =
        memberUids.firstOrNull { it != currentUserId } ?: currentUserId
}

@Keep
@IgnoreExtraProperties
data class Message(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val messageType: String = "TEXT",
    val mediaPath: String? = null,
    val mediaName: String? = null,
    val mediaMimeType: String? = null,
    val mediaSize: Long = 0L,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val replyToSender: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val readBy: List<String> = emptyList(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val deletedFor: List<String> = emptyList(),
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusUpdate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val authorName: String = "",
    val authorAvatarColor: String = "#008069",
    val authorPhotoUrl: String? = null,
    val caption: String = "",
    val bgStyle: String = "EMERALD",
    val mediaUrl: String? = null,
    val mediaType: String? = null,
    val viewerUids: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallLog(
    @DocumentId val id: String = "",
    val peerId: String = "",
    val peerName: String = "",
    val peerAvatarColor: String = "#008069",
    val callType: String = "VOICE",
    val direction: String = "OUTGOING",
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class ActiveCallSession(
    val peerId: String,
    val peerName: String,
    val peerAvatarColor: String,
    val callType: CallType,
    val chatId: String? = null,
    val isMuted: Boolean = false,
    val isCameraOn: Boolean = true,
    val isSpeakerOn: Boolean = false,
    val isConnected: Boolean = false,
    val elapsedSeconds: Int = 0,
    val callId: String? = null,
    val isIncoming: Boolean = false
)

enum class ChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    GROUPS("Groups"),
    FAVOURITES("Favourites")
}

enum class MainTab(val label: String) {
    CHATS("Chats"),
    UPDATES("Updates"),
    CALLS("Calls"),
    PROFILE("Profile")
}
