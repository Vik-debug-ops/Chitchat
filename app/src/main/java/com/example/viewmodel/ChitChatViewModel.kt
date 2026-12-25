package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallLog
import com.example.data.CallType
import com.example.data.Chat
import com.example.data.ChatFilter
import com.example.data.ChatRepository
import com.example.data.Message
import com.example.data.MessageType
import com.example.data.PublicProfile
import com.example.data.StatusUpdate
import com.example.data.UiState
import com.example.data.UserPrivate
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

@OptIn(ExperimentalCoroutinesApi::class)
class ChitChatViewModel(
    private val repository: ChatRepository,
    val currentUserId: String,
    private val firebaseUser: FirebaseUser?
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _chatFilter = MutableStateFlow(ChatFilter.ALL)
    val chatFilter: StateFlow<ChatFilter> = _chatFilter.asStateFlow()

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

    init {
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
                    _snackbarMessage.tryEmit("Profile sync issue ($fsCode):${err.localizedMessage ?: "Retry later"}")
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
        combine(chatsState, _searchQuery, _chatFilter) { state, query, filter ->
            when (state) {
                is UiState.Success -> {
                    val trimmed = query.trim().lowercase()
                    val filtered = state.data.filter { chat ->
                        val matchesFilter = when (filter) {
                            ChatFilter.ALL -> true
                            ChatFilter.UNREAD -> chat.unreadFor(currentUserId) > 0
                            ChatFilter.GROUPS -> chat.isGroup()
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

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setChatFilter(filter: ChatFilter) {
        _chatFilter.value = filter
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
        if (message != null) _editingMessage.value
