
package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallLog
import com.example.data.CallSignal
import com.example.data.CallSignalingRepository
import com.example.data.CallType
import com.example.data.Chat
import com.example.data.ChatFilter
import com.example.data.ChatRepository
import com.example.data.Message
import com.example.data.MessageType
import com.example.data.MediaStorage
import com.example.data.PublicProfile
import com.example.data.StatusUpdate
import com.example.data.UiState
import com.example.data.UserPrivate
import com.example.data.WebRtcCallClient
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@OptIn(ExperimentalCoroutinesApi::class)
class ChitChatViewModel(
    private val repository: ChatRepository,
    val currentUserId: String,
    private val firebaseUser: FirebaseUser?,
    context: Context
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _chatFilter = MutableStateFlow(ChatFilter.ALL)
    val chatFilter: StateFlow<ChatFilter> = _chatFilter.asStateFlow()

    private val favouritePreferences =
        context.applicationContext.getSharedPreferences("chitchat_chat_preferences_$currentUserId", Context.MODE_PRIVATE)
    private val _favouriteChatIds = MutableStateFlow(
        favouritePreferences.getStringSet("favourite_chat_ids", emptySet()).orEmpty().toSet()
    )
    val favouriteChatIds: StateFlow<Set<String>> = _favouriteChatIds.asStateFlow()

    private val _selectedChatId = MutableStateFlow<String?>(null)
    val selectedChatId: StateFlow<String?> = _selectedChatId.asStateFlow()

    private val _replyingToMessage = MutableStateFlow<Message?>(null)
    val replyingToMessage: StateFlow<Message?> = _replyingToMessage.asStateFlow()

    private val _editingMessage = MutableStateFlow<Message?>(null)
    val editingMessage: StateFlow<Message?> = _editingMessage.asStateFlow()

    private val _activeCall = MutableStateFlow<ActiveCallSession?>(null)
    val activeCall: StateFlow<ActiveCallSession?> = _activeCall.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private var callTimerJob: Job? = null
    private val appContext = context.applicationContext
    private val callSignaling = CallSignalingRepository()
    private var webRtcClient: WebRtcCallClient? = null
    private val _incomingCall = MutableStateFlow<CallSignal?>(null)
    val incomingCall: StateFlow<CallSignal?> = _incomingCall.asStateFlow()
    private var latestIncomingCalls: List<CallSignal> = emptyList()
    private var requestedIncomingCallId: String? = null
    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()
    private val _callEglContext = MutableStateFlow<EglBase.Context?>(null)
    val callEglContext: StateFlow<EglBase.Context?> = _callEglContext.asStateFlow()

    init {
        viewModelScope.launch {
            callSignaling.observeIncomingCalls(currentUserId).collect { calls ->
                latestIncomingCalls = calls
                _incomingCall.value = calls.firstOrNull { it.id == requestedIncomingCallId }
                    ?: if (requestedIncomingCallId == null) calls.firstOrNull() else null
            }
        }
        if (firebaseUser != null) {
            viewModelScope.launch {
                val res = repository.ensureUserProfile(firebaseUser)
                res.onFailure { err ->
                    val fsCode = generateSequence(err) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                        ?.code
                        ?.name
                        ?: err::class.java.simpleName
                    _snackbarMessage.tryEmit(
                        "Profile sync issue ($fsCode): ${err.localizedMessage ?: "Retry later"}"
                    )
                }
            }
        }
    }

    val myPrivateProfile: StateFlow<UiState<UserPrivate?>> =
        repository.observeMyPrivateProfile(currentUserId)
            .map<UserPrivate?, UiState<UserPrivate?>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToError(error, "Failed to load profile")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val directoryProfiles: StateFlow<UiState<List<PublicProfile>>> =
        repository.observeDirectoryProfiles(currentUserId)
            .map<List<PublicProfile>, UiState<List<PublicProfile>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToError(error, "Failed to load contacts")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val chatsState: StateFlow<UiState<List<Chat>>> =
        repository.observeChats(currentUserId)
            .map<List<Chat>, UiState<List<Chat>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToError(error, "Failed to load chats")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val filteredChatsState: StateFlow<UiState<List<Chat>>> =
        combine(chatsState, _searchQuery, _chatFilter, _favouriteChatIds) { state, query, filter, favourites ->
            when (state) {
                is UiState.Success -> {
                    val trimmed = query.trim().lowercase()
                    val filtered = state.data.filter { chat ->
                        val matchesFilter = when (filter) {
                            ChatFilter.ALL -> true
                            ChatFilter.UNREAD -> chat.unreadFor(currentUserId) > 0
                            ChatFilter.GROUPS -> chat.isGroup()
                            ChatFilter.FAVOURITES -> chat.id in favourites
                        }
                        val matchesSearch = trimmed.isEmpty() ||
                            chat.titleFor(currentUserId).lowercase().contains(trimmed) ||
                            chat.lastMessageText.lowercase().contains(trimmed)
                        matchesFilter && matchesSearch
                    }
                    UiState.Success(filtered)
                }
                else -> state
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val totalUnreadCount: StateFlow<Int> = chatsState.map { state ->
        if (state is UiState.Success) state.data.sumOf { it.unreadFor(currentUserId) } else 0
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val selectedChat: StateFlow<Chat?> = combine(chatsState, _selectedChatId) { state, id ->
        if (id == null || state !is UiState.Success) null
        else state.data.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val activeMessagesState: StateFlow<UiState<List<Message>>> =
        _selectedChatId.flatMapLatest { chatId ->
            if (chatId == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(chatId, currentUserId)
                    .map<List<Message>, UiState<List<Message>>> { UiState.Success(it) }
                    .catch { error -> emit(unwrapToError(error, "Failed to load messages")) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val statusesState: StateFlow<UiState<List<StatusUpdate>>> =
        repository.observeStatuses(currentUserId)
            .map<List<StatusUpdate>, UiState<List<StatusUpdate>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToError(error, "Failed to load updates")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val callsState: StateFlow<UiState<List<CallLog>>> =
        repository.observeCalls(currentUserId)
            .map<List<CallLog>, UiState<List<CallLog>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapToError(error, "Failed to load call logs")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    fun currentPublicProfile(): PublicProfile {
        val priv = (myPrivateProfile.value as? UiState.Success)?.data
        val fromDir = (directoryProfiles.value as? UiState.Success)?.data
            ?.firstOrNull { it.userId == currentUserId }
        return fromDir ?: PublicProfile(
            userId = currentUserId,
            displayName = priv?.displayName
                ?: firebaseUser?.displayName?.takeIf { it.isNotBlank() }
                ?: "ChitChat User",
            about = priv?.about ?: "Hey there! I am using ChitChat.",
            avatarColor = priv?.avatarColor ?: "#008069",
            photoUrl = priv?.photoUrl ?: firebaseUser?.photoUrl?.toString(),
            discoverable = true,
            online = true
        )
    }

    fun focusIncomingCall(callId: String) {
        if (callId.isBlank()) return
        requestedIncomingCallId = callId
        _incomingCall.value = latestIncomingCalls.firstOrNull { it.id == callId }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setChatFilter(filter: ChatFilter) {
        _chatFilter.value = filter
    }

    fun toggleFavouriteChat(chatId: String) {
        if (chatId.isBlank()) return
        val updated = _favouriteChatIds.value.toMutableSet().apply {
            if (!add(chatId)) remove(chatId)
        }
        _favouriteChatIds.value = updated
        favouritePreferences.edit().putStringSet("favourite_chat_ids", updated.toSet()).apply()
    }

    fun openChat(chatId: String) {
        _selectedChatId.value = chatId
        _replyingToMessage.value = null
        _editingMessage.value = null
    }

    fun closeChat() {
        _selectedChatId.value = null
        _replyingToMessage.value = null
        _editingMessage.value = null
    }

    fun setReplyingTo(message: Message?) {
        _replyingToMessage.value = message
        if (message != null) _editingMessage.value = null
    }

    fun setEditingMessage(message: Message?) {
        _editingMessage.value = message
        if (message != null) _replyingToMessage.value = null
    }

    fun startDirectChat(peer: PublicProfile, onOpened: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.getOrCreateDirectChat(currentPublicProfile(), peer)
            _isBusy.value = false
            result.onSuccess { chatId ->
                openChat(chatId)
                onOpened()
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't open chat")
            }
        }
    }

    fun startSelfChat(onOpened: () -> Unit = {}) {
        val me = currentPublicProfile()
        startDirectChat(me, onOpened)
    }

    fun createGroup(title: String, selectedMembers: List<PublicProfile>, onCreated: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createGroupChat(currentPublicProfile(), title, selectedMembers)
            _isBusy.value = false
            result.onSuccess { chatId ->
                openChat(chatId)
                onCreated()
                _snackbarMessage.tryEmit("Group \"$title\" created")
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't create group")
            }
        }
    }

    fun renameGroup(chat: Chat, title: String) {
        viewModelScope.launch {
            repository.updateGroupTitle(chat.id, title)
                .onSuccess { _snackbarMessage.tryEmit("Group name updated") }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't rename group") }
        }
    }

    fun addGroupMembers(chat: Chat, members: List<PublicProfile>) {
        viewModelScope.launch {
            repository.addGroupMembers(chat.id, members)
                .onSuccess { _snackbarMessage.tryEmit("Members added to group") }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't add members") }
        }
    }

    fun deleteGroup(chat: Chat) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteGroup(chat.id)
                .onSuccess {
                    _selectedChatId.value = null
                    _replyingToMessage.value = null
                    _editingMessage.value = null
                    _snackbarMessage.tryEmit("Group and its messages deleted")
                }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't delete group") }
            _isBusy.value = false
        }
    }

    fun removeGroupMember(chat: Chat, memberId: String) {
        viewModelScope.launch {
            repository.removeGroupMember(chat.id, memberId)
                .onSuccess { _snackbarMessage.tryEmit("Member removed from group") }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't remove member") }
        }
    }

    fun sendOrEditMessage(text: String) {
        val chat = selectedChat.value ?: return
        val editing = _editingMessage.value
        val replyTo = _replyingToMessage.value
        val myName = currentPublicProfile().displayName

        viewModelScope.launch {
            if (editing != null) {
                val res = repository.editMessage(chat, editing.id, text)
                res.onSuccess { _editingMessage.value = null }
                    .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: "Failed to edit message") }
            } else {
                val res = repository.sendMessage(
                    chat = chat,
                    senderName = myName,
                    text = text,
                    messageType = MessageType.TEXT,
                    replyTo = replyTo
                )
                res.onSuccess { _replyingToMessage.value = null }
                    .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: "Failed to send message") }
            }
        }
    }

    fun markActiveChatRead(chat: Chat, messages: List<Message>) {
        viewModelScope.launch {
            repository.markChatRead(chat, messages)
        }
    }

    fun reactToMessage(message: Message, emoji: String) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            val res = repository.toggleReaction(chatId, message, emoji)
            res.onFailure { _snackbarMessage.tryEmit("Couldn't add reaction") }
        }
    }

    // Delete for everyone: sender's message is deleted for all chat members.
    fun deleteMessage(message: Message) {
        val chat = selectedChat.value ?: return
        viewModelScope.launch {
            val res = repository.deleteMessageForEveryone(chat, message.id)
            res.onSuccess {
                if (_editingMessage.value?.id == message.id) _editingMessage.value = null
                if (_replyingToMessage.value?.id == message.id) _replyingToMessage.value = null
                _snackbarMessage.tryEmit("Message deleted for everyone")
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't delete message")
            }
        }
    }

    // Delete for me: message is hidden only for the current user.
    fun deleteMessageForMe(message: Message) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            val res = repository.deleteMessageForMe(chatId, message.id)
            res.onSuccess {
                if (_editingMessage.value?.id == message.id) _editingMessage.value = null
                if (_replyingToMessage.value?.id == message.id) _replyingToMessage.value = null
                _snackbarMessage.tryEmit("Message deleted for you")
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't delete message")
            }
        }
    }

    fun clearChat(chat: Chat) {
        viewModelScope.launch {
            val result = repository.clearChatForMe(chat.id)
            result.onSuccess {
                _snackbarMessage.tryEmit("Chat cleared for you")
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't clear chat")
            }
        }
    }

    fun deleteConversation(chat: Chat) {
        viewModelScope.launch {
            val result = repository.deleteConversationForMe(chat.id)
            result.onSuccess {
                if (_selectedChatId.value == chat.id) closeChat()
                _snackbarMessage.tryEmit("Conversation deleted from your chat list")
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't delete conversation")
            }
        }
    }

    fun postStatus(
        caption: String,
        bgStyle: String,
        mediaUri: Uri? = null,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = try {
                val uploaded = if (mediaUri != null) {
                    val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                        ?: throw IllegalStateException("Not signed in.")
                    val token = user.getIdToken(false).await().token
                        ?: throw IllegalStateException("Sign-in expired. Please sign in again.")
                    MediaStorage.uploadStatusMedia(appContext, mediaUri, token)
                } else null
                repository.postStatus(
                    currentPublicProfile(), caption, bgStyle,
                    mediaUrl = uploaded?.first, mediaType = uploaded?.second
                )
            } catch (error: Exception) {
                Result.failure(error)
            }
            _isBusy.value = false
            res.onSuccess {
                onDone()
                _snackbarMessage.tryEmit("Status posted")
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't post status")
            }
        }
    }

    fun markStatusViewed(status: StatusUpdate) {
        viewModelScope.launch {
            repository.markStatusViewed(status)
        }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            val res = repository.deleteStatus(statusId)
            res.onSuccess { _snackbarMessage.tryEmit("Status deleted") }
                .onFailure { _snackbarMessage.tryEmit("Couldn't delete status") }
        }
    }

    fun uploadProfilePhoto(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateProfilePhoto(appContext, uri)
            _isBusy.value = false
            result.onSuccess {
                _snackbarMessage.tryEmit("Profile photo updated")
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't upload profile photo")
            }
        }
    }

    fun saveProfile(displayName: String, about: String, avatarColor: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateProfile(displayName, about, avatarColor)
            _isBusy.value = false
            res.onSuccess {
                _snackbarMessage.tryEmit("Profile updated")
                onDone()
            }.onFailure {
                _snackbarMessage.tryEmit(it.localizedMessage ?: "Couldn't update profile")
            }
        }
    }

    fun startCall(
        peerId: String,
        peerName: String,
        peerAvatarColor: String,
        callType: CallType,
        chatId: String? = null
    ) {
        if (webRtcClient != null) {
            _snackbarMessage.tryEmit("A call is already active.")
            return
        }
        viewModelScope.launch {
            var client: WebRtcCallClient? = null
            try {
                client = createWebRtcClient()
                webRtcClient = client
                _activeCall.value = ActiveCallSession(
                    peerId = peerId,
                    peerName = peerName,
                    peerAvatarColor = peerAvatarColor,
                    callType = callType,
                    chatId = chatId
                )
                val callId = client.startOutgoing(peerId, callType, currentUserId)
                _activeCall.value = _activeCall.value?.copy(callId = callId)
                _snackbarMessage.tryEmit("Calling $peerName…")
            } catch (error: Exception) {
                client?.close()
                webRtcClient = null
                _activeCall.value = null
                _remoteVideoTrack.value = null
                _callEglContext.value = null
                _snackbarMessage.tryEmit(error.localizedMessage ?: "Could not start call.")
            }
        }
    }

    fun acceptIncomingCall(
        peerName: String = "ChitChat User",
        peerAvatarColor: String = "#008069"
    ) {
        val incoming = _incomingCall.value ?: return
        if (webRtcClient != null) return
        viewModelScope.launch {
            var client: WebRtcCallClient? = null
            try {
                client = createWebRtcClient()
                webRtcClient = client
                _activeCall.value = ActiveCallSession(
                    peerId = incoming.callerId,
                    peerName = peerName,
                    peerAvatarColor = peerAvatarColor,
                    callType = CallType.safeValueOf(incoming.callType),
                    callId = incoming.id,
                    isIncoming = true
                )
                client.acceptIncoming(incoming, currentUserId)
                _incomingCall.value = null
            } catch (error: Exception) {
                client?.close()
                webRtcClient = null
                _activeCall.value = null
                _remoteVideoTrack.value = null
                _callEglContext.value = null
                _snackbarMessage.tryEmit(error.localizedMessage ?: "Could not answer call.")
            }
        }
    }

    fun rejectIncomingCall() {
        val incoming = _incomingCall.value ?: return
        viewModelScope.launch {
            callSignaling.rejectCall(incoming.id, currentUserId)
                .onSuccess { _incomingCall.value = null }
                .onFailure { _snackbarMessage.tryEmit(it.localizedMessage ?: "Could not reject call.") }
        }
    }

    private fun createWebRtcClient(): WebRtcCallClient {
        val client = WebRtcCallClient(
        context = appContext,
        signaling = callSignaling,
        scope = viewModelScope,
        onConnected = {
            val current = _activeCall.value
            if (current != null) {
                _activeCall.value = current.copy(isConnected = true)
                if (callTimerJob == null) startConnectedCallTimer()
            }
        },
        onDisconnected = {
            if (_activeCall.value != null) endActiveCall()
        },
        onRemoteVideoTrack = { track -> _remoteVideoTrack.value = track },
        onError = { message -> _snackbarMessage.tryEmit(message) }
        )
        _callEglContext.value = client.eglContext
        return client
    }

    private fun startConnectedCallTimer() {
        callTimerJob?.cancel()
        callTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val active = _activeCall.value ?: break
                _activeCall.value = active.copy(elapsedSeconds = active.elapsedSeconds + 1)
            }
        }
    }

    fun toggleCallMute() {
        val current = _activeCall.value ?: return
        val muted = !current.isMuted
        webRtcClient?.setMuted(muted)
        _activeCall.value = current.copy(isMuted = muted)
    }

    fun toggleCallSpeaker() {
        val current = _activeCall.value ?: return
        val enabled = !current.isSpeakerOn
        webRtcClient?.setSpeaker(enabled)
        _activeCall.value = current.copy(isSpeakerOn = enabled)
    }

    fun toggleCallCamera() {
        val current = _activeCall.value ?: return
        if (current.callType != CallType.VIDEO) return
        val enabled = !current.isCameraOn
        webRtcClient?.setCameraEnabled(enabled)
        _activeCall.value = current.copy(isCameraOn = enabled)
    }

    fun endActiveCall() {
        callTimerJob?.cancel()
        callTimerJob = null
        val ended = _activeCall.value ?: return
        _activeCall.value = null
        val client = webRtcClient
        webRtcClient = null
        _remoteVideoTrack.value = null
        _callEglContext.value = null
        viewModelScope.launch {
            runCatching { client?.endCall(currentUserId) }
            repository.logCall(
                peerId = ended.peerId,
                peerName = ended.peerName,
                peerAvatarColor = ended.peerAvatarColor,
                callType = ended.callType,
                direction = if (ended.isIncoming) CallDirection.INCOMING else CallDirection.OUTGOING,
                durationSeconds = ended.elapsedSeconds
            )
        }
    }

    fun deleteCallLog(callId: String) {
        viewModelScope.launch {
            repository.deleteCallLog(callId)
        }
    }

    private fun unwrapToError(error: Throwable, fallback: String): UiState.Error {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, fallback, rootError)
        return UiState.Error(rootError.message ?: fallback)
    }

    override fun onCleared() {
        super.onCleared()
        callTimerJob?.cancel()
        webRtcClient?.close()
        webRtcClient = null
        _remoteVideoTrack.value = null
        _callEglContext.value = null
    }

    private companion object {
        const val TAG = "ChitChatVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
