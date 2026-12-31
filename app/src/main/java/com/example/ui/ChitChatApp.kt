
package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.net.Uri
import com.google.firebase.firestore.FieldValue
import com.google.firebase.auth.FirebaseAuth
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.notifications.CallReminderReceiver
import com.example.auth.signOutUser
import com.example.data.CallType
import com.example.data.CallSignal
import com.example.data.ChatRepository
import com.example.data.MainTab
import com.example.data.Message
import com.example.data.MediaStorage
import com.example.data.PublicProfile
import com.example.data.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.UserAvatar
import com.example.ui.screens.ActiveCallDialog
import com.example.ui.screens.CallsTab
import com.example.ui.screens.IncomingCallDialog
import com.example.ui.screens.ChatThreadScreen
import com.example.ui.screens.ChatsTab
import com.example.ui.screens.NewChatSheet
import com.example.ui.screens.NewCallSheet
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.NameSetupScreen
import com.example.ui.screens.UpdatesTab
import com.example.ui.theme.ChitChatThemeExtras
import com.example.viewmodel.ChitChatViewModel
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun ChitChatApp(
    currentUser: FirebaseUser,
    incomingCallId: String? = null,
    onIncomingCallHandled: () -> Unit = {},
    onSignedOut: () -> Unit,
    onAppLockToggle: (Boolean, (Boolean) -> Unit) -> Unit
) {
    val uid = currentUser.uid
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaRepository = remember { ChatRepository(FirebaseFirestore.getInstance()) }

    val viewModel: ChitChatViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val db = FirebaseFirestore.getInstance()
                ChitChatViewModel(
                    repository = ChatRepository(db),
                    currentUserId = uid,
                    firebaseUser = currentUser,
                    context = context
                )
            }
        }
    )

    val myPrivateState by viewModel.myPrivateProfile.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryProfiles.collectAsStateWithLifecycle()
    val filteredChatsState by viewModel.filteredChatsState.collectAsStateWithLifecycle()
    val allChatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val totalUnread by viewModel.totalUnreadCount.collectAsStateWithLifecycle()
    val selectedChat by viewModel.selectedChat.collectAsStateWithLifecycle()
    val activeMessagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val statusesState by viewModel.statusesState.collectAsStateWithLifecycle()
    val callsState by viewModel.callsState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val chatFilter by viewModel.chatFilter.collectAsStateWithLifecycle()
    val favouriteChatIds by viewModel.favouriteChatIds.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingToMessage.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val incomingCall by viewModel.incomingCall.collectAsStateWithLifecycle()
    val remoteVideoTrack by viewModel.remoteVideoTrack.collectAsStateWithLifecycle()
    val callEglContext by viewModel.callEglContext.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val directory = (directoryState as? UiState.Success)?.data ?: emptyList()
    val knownContactIds = remember(allChatsState, uid) {
        (allChatsState as? UiState.Success)?.data.orEmpty()
            .filter { it.chatType == "DIRECT" }
            .flatMap { it.memberUids }
            .filter { it != uid }
            .toSet()
    }

    var currentTab by remember { mutableStateOf(MainTab.CHATS) }
    LaunchedEffect(incomingCallId) {
        val callId = incomingCallId ?: return@LaunchedEffect
        viewModel.focusIncomingCall(callId)
        currentTab = MainTab.CALLS
        onIncomingCallHandled()
    }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showNewCallSheet by remember { mutableStateOf(false) }
    var showCreateStatusSheet by remember { mutableStateOf(false) }
    var pendingCallRequest by remember { mutableStateOf<PendingCallRequest?>(null) }
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val request = pendingCallRequest
        pendingCallRequest = null
        if (request != null && results.values.all { it }) {
            if (request.acceptIncoming) viewModel.acceptIncomingCall(request.peerName, request.peerAvatarColor)
            else viewModel.startCall(
                request.peerId,
                request.peerName,
                request.peerAvatarColor,
                request.callType,
                request.chatId
            )
        } else if (request != null) {
            android.widget.Toast.makeText(context, "Microphone and camera permission are required for this call.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun beginCall(
        peerId: String,
        peerName: String,
        peerAvatarColor: String,
        type: CallType,
        chatId: String? = null
    ) {
        val required = if (type == CallType.VIDEO) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        val missing = required.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            viewModel.startCall(peerId, peerName, peerAvatarColor, type, chatId)
        } else {
            pendingCallRequest = PendingCallRequest(peerId, peerName, peerAvatarColor, type, chatId)
            callPermissionLauncher.launch(missing.toTypedArray())
        }
    }
    fun answerIncomingCall() {
        val incoming = incomingCall ?: return
        val type = CallType.safeValueOf(incoming.callType)
        val required = if (type == CallType.VIDEO) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        val missing = required.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) viewModel.acceptIncomingCall(
            directory.firstOrNull { it.userId == incoming.callerId }?.displayName ?: "ChitChat User",
            directory.firstOrNull { it.userId == incoming.callerId }?.avatarColor ?: "#008069"
        )
        else {
            pendingCallRequest = PendingCallRequest(
                incoming.callerId, directory.firstOrNull { it.userId == incoming.callerId }?.displayName ?: "ChitChat User", directory.firstOrNull { it.userId == incoming.callerId }?.avatarColor ?: "#008069", type, acceptIncoming = true
            )
            callPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val myPrivate = (myPrivateState as? UiState.Success)?.data
    val myPublic = directory.firstOrNull { it.userId == uid } ?: PublicProfile(
        userId = uid,
        displayName = myPrivate?.displayName ?: currentUser.displayName ?: "You",
        about = myPrivate?.about ?: "Hey there! I am using ChitChat.",
        avatarColor = myPrivate?.avatarColor ?: "#008069",
        photoUrl = myPrivate?.photoUrl ?: currentUser.photoUrl?.toString(),
        discoverable = true,
        online = true
    )

    LaunchedEffect(myPrivate?.appLockEnabled, uid) {
        context.getSharedPreferences("chitchat_app_lock", android.content.Context.MODE_PRIVATE)
            .edit()
            .putBoolean("app_lock_enabled_$uid", myPrivate?.appLockEnabled == true)
            .apply()
    }

    val needsNameSetup = myPrivate?.nameSetupComplete == false

    if (needsNameSetup) {
        NameSetupScreen(
            suggestedName = currentUser.displayName
                ?.takeIf { it.isNotBlank() }
                ?: currentUser.email?.substringBefore("@").orEmpty(),
            isBusy = isBusy,
            onContinue = { name ->
                viewModel.saveProfile(
                    displayName = name,
                    about = myPrivate?.about ?: "Hey there! I am using ChitChat.",
                    avatarColor = myPrivate?.avatarColor ?: "#008069"
                )
            }
        )
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp
            val useRail = maxWidth >= 600.dp

            // On compact screens, open ChatThreadScreen full-screen
            val openChat = selectedChat
            if (!isExpanded && openChat != null) {
                ChatThreadScreen(
                    chat = openChat,
                    messagesState = activeMessagesState,
                    currentUserId = uid,
                    replyingTo = replyingTo,
                    editingMessage = editingMessage,
                    showBackButton = true,
                    onBack = { viewModel.closeChat() },
                    onSendOrEdit = { viewModel.sendOrEditMessage(it) },
                    onSendAttachment = { uri ->
                        scope.launch {
                            val result = mediaRepository.uploadAndSendMedia(
                                context = context,
                                chat = openChat,
                                senderName = currentUser.displayName ?: "ChitChat User",
                                uri = uri
                            )
                            result.onFailure { error ->
                                android.widget.Toast.makeText(
                                    context,
                                    error.message ?: "File upload failed",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    onOpenAttachment = { message: Message ->
                        scope.launch {
                            try {
                                val token = currentUser.getIdToken(false).await().token
                                    ?: throw IllegalStateException("Sign-in expired. Please sign in again.")
                                val mediaPath = message.mediaPath
                                    ?: throw IllegalStateException("Attachment path is missing.")
                                val signedUrl = MediaStorage.downloadUrl(mediaPath, openChat.id, token)
                                val safeFileName = (message.mediaName ?: "attachment")
                                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    .take(100)
                                    .ifBlank { "attachment" }
                                val request = android.app.DownloadManager.Request(android.net.Uri.parse(signedUrl))
                                    .setTitle(safeFileName)
                                    .setMimeType(message.mediaMimeType ?: "application/octet-stream")
                                    .setDescription("Downloading from ChitChat")
                                    .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                    .setDestinationInExternalPublicDir(
                                        android.os.Environment.DIRECTORY_DOWNLOADS,
                                        "ChitChat/" + safeFileName
                                    )
                                val manager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                                manager.enqueue(request)
                                android.widget.Toast.makeText(context, "Download started. Check Downloads/ChitChat.", android.widget.Toast.LENGTH_SHORT).show()
                            } catch (error: Exception) {
                                android.widget.Toast.makeText(context, error.message ?: "Download failed", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onCancelContext = {
                        viewModel.setReplyingTo(null)
                        viewModel.setEditingMessage(null)
                    },
                    onStartReply = { viewModel.setReplyingTo(it) },
                    onStartEdit = { viewModel.setEditingMessage(it) },
                    onReact = { msg, emoji -> viewModel.reactToMessage(msg, emoji) },
                    onDeleteMessage = { viewModel.deleteMessage(it) },
                    onDeleteForMe = { viewModel.deleteMessageForMe(it) },
                    onMarkRead = { c, msgs -> viewModel.markActiveChatRead(c, msgs) },
                    onStartCall = { type ->
                        beginCall(
                            peerId = openChat.peerIdFor(uid),
                            peerName = openChat.titleFor(uid),
                            peerAvatarColor = openChat.avatarColorFor(uid),
                            type = type,
                            chatId = openChat.id
                        )
                    },
                    onNotify = { msg ->
                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onRenameGroup = { title -> viewModel.renameGroup(openChat, title) },
                    onRemoveGroupMember = { memberId -> viewModel.removeGroupMember(openChat, memberId) },
                    onDeleteGroup = { viewModel.deleteGroup(openChat) },
                    directoryProfiles = directory,
                    onAddGroupMembers = { members -> viewModel.addGroupMembers(openChat, members) }
                )
            } else {
                val ext = ChitChatThemeExtras.colors
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(Modifier.statusBarsPadding())
                            IconButton(
                                onClick = { currentTab = MainTab.PROFILE },
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                UserAvatar(
                                    name = myPublic.displayName,
                                    colorHex = myPublic.avatarColor,
                                    photoUrl = myPublic.photoUrl,
                                    size = 36.dp
                                )
                            }
                            Spacer(Modifier.padding(vertical = 6.dp))
                            MainTab.entries.forEach { tab ->
                                val selected = tab == currentTab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { TabIcon(tab, selected, totalUnread) },
                                    label = { Text(tab.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedIconColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                        VerticalDivider(thickness = 0.5.dp, color = ext.subtleDivider)
                    }

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        contentWindowInsets = WindowInsets.navigationBars,
                        topBar = {
                            if (currentTab != MainTab.PROFILE) Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.background)
                                    .statusBarsPadding()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (currentTab == MainTab.CHATS) "ChitChat" else currentTab.label,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = if (currentTab == MainTab.CHATS) ext.headerBrand
                                        else MaterialTheme.colorScheme.onBackground,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!useRail && currentTab != MainTab.PROFILE) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clickable { currentTab = MainTab.PROFILE }
                                                .testTag("profile_avatar_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            UserAvatar(
                                                name = myPublic.displayName,
                                                colorHex = myPublic.avatarColor,
                                                photoUrl = myPublic.photoUrl,
                                                size = 36.dp
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = ext.subtleDivider)
                            }
                        },
                        bottomBar = {
                            if (!useRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 2.dp,
                                    modifier = Modifier.height(76.dp)
                                ) {
                                    MainTab.entries.forEach { tab ->
                                        val selected = tab == currentTab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = { TabIcon(tab, selected, totalUnread) },
                                            label = {
                                                Text(
                                                    text = tab.label,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                selectedTextColor = MaterialTheme.colorScheme.onSurface
                                            ),
                                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        },
                        floatingActionButton = {
                            if (currentTab == MainTab.CALLS) {
                                ExtendedFloatingActionButton(
                                    onClick = { showNewCallSheet = true },
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Rounded.AddIcCall,
                                            contentDescription = null
                                        )
                                    },
                                    text = { Text("New call") },
                                    shape = RoundedCornerShape(24.dp),
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.height(48.dp).testTag("primary_fab")
                                )
                            } else if (currentTab != MainTab.PROFILE) {
                                FloatingActionButton(
                                    onClick = {
                                        when (currentTab) {
                                            MainTab.CHATS -> showNewChatSheet = true
                                            MainTab.UPDATES -> showCreateStatusSheet = true
                                            MainTab.CALLS, MainTab.PROFILE -> Unit
                                        }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("primary_fab")
                                ) {
                                    Icon(
                                        imageVector = when (currentTab) {
                                            MainTab.CHATS -> Icons.Rounded.AddComment
                                            MainTab.UPDATES -> Icons.Rounded.Edit
                                            MainTab.CALLS -> Icons.Rounded.AddIcCall
                                            MainTab.PROFILE -> Icons.Rounded.Person
                                        },
                                        contentDescription = when (currentTab) {
                                            MainTab.CHATS -> "New chat"
                                            MainTab.UPDATES -> "Post status"
                                            MainTab.CALLS -> "New call"
                                            MainTab.PROFILE -> "Profile"
                                        }
                                    )
                                }
                            }
                        },
                        modifier = if (isExpanded && currentTab != MainTab.PROFILE) Modifier.width(380.dp) else Modifier.fillMaxSize()
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (currentTab) {
                                MainTab.CHATS -> ChatsTab(
                                    chatsState = filteredChatsState,
                                    currentUserId = uid,
                                    selectedChatId = selectedChat?.id,
                                    searchQuery = searchQuery,
                                    activeFilter = chatFilter,
                                    favouriteChatIds = favouriteChatIds,
                                    onSearchChange = { viewModel.updateSearchQuery(it) },
                                    onFilterChange = { viewModel.setChatFilter(it) },
                                    onToggleFavourite = { viewModel.toggleFavouriteChat(it.id) },
                                    onChatClick = { viewModel.openChat(it.id) },
                                    onNewChatClick = { showNewChatSheet = true },
                                    onSelfChatClick = { viewModel.startSelfChat() },
                                    onClearChat = { viewModel.clearChat(it) },
                                    onDeleteConversation = { viewModel.deleteConversation(it) }
                                )

                                MainTab.UPDATES -> UpdatesTab(
                                    statusesState = statusesState,
                                    myProfile = myPublic,
                                    currentUserId = uid,
                                    showCreateSheet = showCreateStatusSheet,
                                    onDismissCreateSheet = { showCreateStatusSheet = false },
                                    onOpenCreateSheet = { showCreateStatusSheet = true },
                                    onPostStatus = { caption, style, mediaUri -> viewModel.postStatus(caption, style, mediaUri) },
                                    isBusy = isBusy,
                                    onMarkViewed = { viewModel.markStatusViewed(it) },
                                    onDeleteStatus = { viewModel.deleteStatus(it) }
                                )

                                MainTab.CALLS -> CallsTab(
                                    callsState = callsState,
                                    onRedial = { log ->
                                        beginCall(
                                            log.peerId,
                                            log.peerName,
                                            log.peerAvatarColor,
                                            CallType.safeValueOf(log.callType)
                                        )
                                    },
                                    onDeleteLog = { viewModel.deleteCallLog(it) }
                                )

                                MainTab.PROFILE -> {
                                            ProfileSettingsScreen(
                                                profile = myPrivate,
                                                fallbackEmail = currentUser.email,
                                                fallbackPhoto = currentUser.photoUrl?.toString(),
                                                fallbackName = currentUser.displayName ?: "ChitChat User",
                                                isBusy = isBusy,
                                                onBack = { currentTab = MainTab.CHATS },
                                                onSave = { name, about, color ->
                                                    viewModel.saveProfile(name, about, color) { currentTab = MainTab.CHATS }
                                                },
                                                onSignOut = {
                                                    val cm = CredentialManager.create(context)
                                                    signOutUser(cm, scope, onSignOutComplete = onSignedOut)
                                                },
                                                userId = uid,
                                                onUploadPhoto = { uri -> viewModel.uploadProfilePhoto(uri) },
                                                onAppLockToggle = onAppLockToggle,
                                                onApproveWebLink = { rawQr ->
                                                    scope.launch {
                                                        try {
                                                            val uri = Uri.parse(rawQr)
                                                            require(uri.scheme == "chitchat") { "This is not a ChitChat QR code." }
                                                            val sessionId = uri.getQueryParameter("session")
                                                                ?: error("QR session is missing.")
                                                            require(sessionId.matches(Regex("^[a-f0-9]{64}$"))) { "Invalid QR session." }
                                    
                                                            if (uri.host == "web-login") {
                                                                val token = FirebaseAuth.getInstance().currentUser
                                                                    ?.getIdToken(false)?.await()?.token
                                                                    ?: error("Sign-in expired. Please sign in again.")
                                                                val pairingRef = FirebaseFirestore.getInstance()
                                                                    .collection("web_pairing").document(sessionId)
                                                                pairingRef.set(
                                                                    mapOf(
                                                                        "uid" to uid,
                                                                        "status" to "pending",
                                                                        "createdAt" to FieldValue.serverTimestamp(),
                                                                        "expiresAt" to com.google.firebase.Timestamp(
                                                                            java.util.Date(System.currentTimeMillis() + 120000)
                                                                        ),
                                                                        "browserLabel" to "ChitChat Web QR login"
                                                                    )
                                                                ).await()
                                                                pairingRef.update(
                                                                    mapOf(
                                                                        "status" to "linked",
                                                                        "linkedAt" to FieldValue.serverTimestamp(),
                                                                        "deviceLabel" to "Web browser"
                                                                    )
                                                                ).await()
                                                                MediaStorage.approveWebLogin(sessionId, token)
                                                                snackbarHostState.showSnackbar("ChitChat Web login approved.")
                                                            } else {
                                                                require(uri.host == "link") { "Unsupported ChitChat QR code." }
                                                                val qrUid = uri.getQueryParameter("uid")
                                                                    ?: error("Account information is missing.")
                                                                require(qrUid == uid) { "This QR belongs to a different ChitChat account." }
                                                                val pairingRef = FirebaseFirestore.getInstance()
                                                                    .collection("web_pairing").document(sessionId)
                                                                val snapshot = pairingRef.get().await()
                                                                require(snapshot.exists() && snapshot.getString("uid") == uid) {
                                                                    "Pairing request not found."
                                                                }
                                                                require(snapshot.getString("status") == "pending") {
                                                                    "This QR has already been used or expired."
                                                                }
                                                                val expiresAt = snapshot.getTimestamp("expiresAt")
                                                                require(expiresAt != null && expiresAt.toDate().time > System.currentTimeMillis()) {
                                                                    "QR expired. Refresh it on ChitChat Web."
                                                                }
                                                                pairingRef.update(
                                                                    mapOf(
                                                                        "status" to "linked",
                                                                        "linkedAt" to FieldValue.serverTimestamp(),
                                                                        "deviceLabel" to "Android device"
                                                                    )
                                                                ).await()
                                                                snackbarHostState.showSnackbar("ChitChat Web linked successfully.")
                                                            }
                                                        } catch (error: Exception) {
                                                            snackbarHostState.showSnackbar(error.localizedMessage ?: "Could not approve web login.")
                                                        }
                                                    }
                                                }
                                            )
                                    
                                }
                            }
                        }
                    }

                    // Expanded / Tablet detail pane
                    if (isExpanded && currentTab != MainTab.PROFILE) {
                        VerticalDivider(thickness = 0.5.dp, color = ext.subtleDivider)
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            if (openChat != null) {
                                ChatThreadScreen(
                                    chat = openChat,
                                    messagesState = activeMessagesState,
                                    currentUserId = uid,
                                    replyingTo = replyingTo,
                                    editingMessage = editingMessage,
                                    showBackButton = false,
                                    onBack = {},
                                    onSendOrEdit = { viewModel.sendOrEditMessage(it) },
                    onSendAttachment = { uri ->
                        scope.launch {
                            val result = mediaRepository.uploadAndSendMedia(
                                context = context,
                                chat = openChat,
                                senderName = currentUser.displayName ?: "ChitChat User",
                                uri = uri
                            )
                            result.onFailure { error ->
                                android.widget.Toast.makeText(
                                    context,
                                    error.message ?: "File upload failed",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    onOpenAttachment = { message: Message ->
                        scope.launch {
                            try {
                                val token = currentUser.getIdToken(false).await().token
                                    ?: throw IllegalStateException("Sign-in expired. Please sign in again.")
                                val mediaPath = message.mediaPath
                                    ?: throw IllegalStateException("Attachment path is missing.")
                                val signedUrl = MediaStorage.downloadUrl(mediaPath, openChat.id, token)
                                val request = android.app.DownloadManager.Request(android.net.Uri.parse(signedUrl))
                                    .setTitle(message.mediaName ?: "ChitChat attachment")
                                    .setDescription("Downloading from ChitChat")
                                    .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                    .setDestinationInExternalPublicDir(
                                        android.os.Environment.DIRECTORY_DOWNLOADS,
                                        "ChitChat/" + (message.mediaName ?: "attachment").replace("/", "_")
                                    )
                                val manager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                                manager.enqueue(request)
                                android.widget.Toast.makeText(context, "Download started. Check Downloads/ChitChat.", android.widget.Toast.LENGTH_SHORT).show()
                            } catch (error: Exception) {
                                android.widget.Toast.makeText(context, error.message ?: "Download failed", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                                    onCancelContext = {
                                        viewModel.setReplyingTo(null)
                                        viewModel.setEditingMessage(null)
                                    },
                                    onStartReply = { viewModel.setReplyingTo(it) },
                                    onStartEdit = { viewModel.setEditingMessage(it) },
                                    onReact = { msg, emoji -> viewModel.reactToMessage(msg, emoji) },
                                    onDeleteMessage = { viewModel.deleteMessage(it) },
                                    onDeleteForMe = { viewModel.deleteMessageForMe(it) },
                                    onMarkRead = { c, msgs -> viewModel.markActiveChatRead(c, msgs) },
                                    onStartCall = { type ->
                                        beginCall(
                                            peerId = openChat.peerIdFor(uid),
                                            peerName = openChat.titleFor(uid),
                                            peerAvatarColor = openChat.avatarColorFor(uid),
                                            type = type,
                                            chatId = openChat.id
                                        )
                                    },
                                    onNotify = {},
                                    onRenameGroup = { title -> viewModel.renameGroup(openChat, title) },
                                    onRemoveGroupMember = { memberId -> viewModel.removeGroupMember(openChat, memberId) },
                                    onDeleteGroup = { viewModel.deleteGroup(openChat) }
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(ext.chatBackground),
                                    contentAlignment = Alignment.Center
                                ) {
                                    EmptyStatePanel(
                                        icon = Icons.Outlined.ChatBubbleOutline,
                                        title = "ChitChat on large screen",
                                        subtitle = "Select a conversation from the left or tap the chat button to start messaging."
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewCallSheet) {
        NewCallSheet(
            directory = directory,
            currentUserId = uid,
            knownContactIds = knownContactIds,
            onDismiss = { showNewCallSheet = false },
            onCall = { peer, type ->
                showNewCallSheet = false
                beginCall(peer.userId, peer.displayName, peer.avatarColor, type)
            }
        )
    }

    if (showNewChatSheet) {
        NewChatSheet(
            directory = directory,
            currentUserId = uid,
            knownContactIds = knownContactIds,
            isBusy = isBusy,
            onDismiss = { showNewChatSheet = false },
            onSelectPeer = { peer ->
                showNewChatSheet = false
                viewModel.startDirectChat(peer) { currentTab = MainTab.CHATS }
            },
            onSelectSelf = {
                showNewChatSheet = false
                viewModel.startSelfChat { currentTab = MainTab.CHATS }
            },
            onCreateGroup = { title, members ->
                showNewChatSheet = false
                viewModel.createGroup(title, members) { currentTab = MainTab.CHATS }
            }
        )
    }

    val call = activeCall
    if (call != null) {
        ActiveCallDialog(
            session = call,
            onToggleMute = { viewModel.toggleCallMute() },
            onToggleSpeaker = { viewModel.toggleCallSpeaker() },
            onToggleCamera = { viewModel.toggleCallCamera() },
            onEndCall = { viewModel.endActiveCall() },
            remoteVideoTrack = remoteVideoTrack,
            eglContext = callEglContext
        )
    }
    val ringing = incomingCall
    if (ringing != null && call == null) {
        IncomingCallDialog(
            callerName = directory.firstOrNull { it.userId == ringing.callerId }?.displayName ?: "ChitChat User",
            avatarColor = directory.firstOrNull { it.userId == ringing.callerId }?.avatarColor ?: "#008069",
            callerPhotoUrl = directory.firstOrNull { it.userId == ringing.callerId }?.photoUrl,
            callType = CallType.safeValueOf(ringing.callType),
            onAnswer = { answerIncomingCall() },
            onDecline = { viewModel.rejectIncomingCall() },
            onMessage = {
                val caller = directory.firstOrNull { it.userId == ringing.callerId }
                if (caller != null) {
                    viewModel.rejectIncomingCall()
                    viewModel.startDirectChat(caller) { currentTab = MainTab.CHATS }
                }
            },
            onRemind = {
                val callerName = directory.firstOrNull { it.userId == ringing.callerId }?.displayName ?: "ChitChat User"
                CallReminderReceiver.schedule(context, callerName, CallType.safeValueOf(ringing.callType))
                viewModel.rejectIncomingCall()
                android.widget.Toast.makeText(context, "Reminder set for 5 minutes", android.widget.Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun TabIcon(tab: MainTab, selected: Boolean, unreadCount: Int) {
    val icon = when (tab) {
        MainTab.CHATS -> if (selected) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline
        MainTab.UPDATES -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
        MainTab.CALLS -> if (selected) Icons.Rounded.Call else Icons.Outlined.Call
        MainTab.PROFILE -> if (selected) Icons.Rounded.Person else Icons.Outlined.Person
    }
    if (tab == MainTab.CHATS && unreadCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = ChitChatThemeExtras.colors.unreadBadge,
                    contentColor = androidx.compose.ui.graphics.Color.White
                ) {
                    Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label)
    }
}


private data class PendingCallRequest(
    val peerId: String,
    val peerName: String,
    val peerAvatarColor: String,
    val callType: CallType,
    val chatId: String? = null,
    val acceptIncoming: Boolean = false
)
