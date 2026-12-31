
package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaRecorder
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import android.os.Build
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CallType
import com.example.data.Chat
import com.example.data.Message
import com.example.data.MessageType
import com.example.data.MediaStorage
import com.example.data.PublicProfile
import com.example.data.UiState
import com.example.ui.components.CenteredLoadingPanel
import com.example.ui.components.ErrorBannerPanel
import com.example.ui.components.MessageReadTicks
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatDayHeader
import com.example.ui.components.formatMessageTime
import com.example.ui.components.formatChatTimestamp
import com.example.ui.components.sameCalendarDay
import com.example.ui.theme.ChitChatThemeExtras
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await

private val QuickReactions = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

private val EmojiTrayItems = listOf(
    "😀", "😁", "😂", "🤣", "😊", "😍", "🥰", "😎", "🤩", "🙏",
    "👍", "👎", "👏", "🔥", "🎉", "💯", "❤️", "✨", "🤔", "😴",
    "🙌", "💪", "🤝", "☕", "⭐", "🎶", "📸", "🚀"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatThreadScreen(
    chat: Chat,
    messagesState: UiState<List<Message>>,
    currentUserId: String,
    replyingTo: Message?,
    editingMessage: Message?,
    showBackButton: Boolean = true,
    onBack: () -> Unit,
    onSendOrEdit: (String) -> Unit,
    onSendAttachment: (android.net.Uri) -> Unit,
    onOpenAttachment: (Message) -> Unit,
    onCancelContext: () -> Unit,
    onStartReply: (Message) -> Unit,
    onStartEdit: (Message) -> Unit,
    onReact: (Message, String) -> Unit,
    onDeleteMessage: (Message) -> Unit,
    onDeleteForMe: (Message) -> Unit,
    onMarkRead: (Chat, List<Message>) -> Unit,
    onStartCall: (CallType) -> Unit,
    onNotify: (String) -> Unit,
    onRenameGroup: (String) -> Unit,
    onRemoveGroupMember: (String) -> Unit,
    onDeleteGroup: () -> Unit = {},
    directoryProfiles: List<PublicProfile> = emptyList(),
    onAddGroupMembers: (List<PublicProfile>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (showBackButton) {
        BackHandler { onBack() }
    }

    val context = LocalContext.current
    var voiceRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voiceRecordingFile by remember { mutableStateOf<File?>(null) }

    fun startVoiceRecording() {
        runCatching {
            val file = File(context.cacheDir, "chitchat_voice_${System.currentTimeMillis()}.m4a")
            val recorder = MediaRecorder()
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(96_000)
            recorder.setAudioSamplingRate(44_100)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
            voiceRecordingFile = file
            voiceRecorder = recorder
        }.onFailure {
            voiceRecorder?.release()
            voiceRecorder = null
            voiceRecordingFile = null
            onNotify("Couldn't start voice recording. Please try again.")
        }
    }

    fun stopVoiceRecording(send: Boolean) {
        val recorder = voiceRecorder ?: return
        val file = voiceRecordingFile
        voiceRecorder = null
        voiceRecordingFile = null
        runCatching { recorder.stop() }
            .onFailure { onNotify("Voice recording was too short. Try recording again.") }
        runCatching { recorder.release() }
        if (send && file != null && file.exists() && file.length() > 0L) {
            onSendAttachment(Uri.fromFile(file))
        }
    }

    val voicePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecording()
        else onNotify("Microphone permission is required to record a voice message.")
    }
    DisposableEffect(Unit) {
        onDispose { stopVoiceRecording(send = false) }
    }

    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onSendAttachment(uri)
    }
    val cameraCapture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            runCatching {
                val imageFile = File(context.cacheDir, "chitchat_camera_${System.currentTimeMillis()}.jpg")
                FileOutputStream(imageFile).use { output ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
                }
                Uri.fromFile(imageFile)
            }.onSuccess(onSendAttachment)
                .onFailure { onNotify("Couldn't capture photo. Please try again.") }
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val chatImageLoader = remember(context) {
        ImageLoader.Builder(context.applicationContext)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
    }
    val mediaPreferences = remember {
        context.getSharedPreferences("chitchat_media_preferences", android.content.Context.MODE_PRIVATE)
    }
    var autoDownloadPhotos by remember {
        mutableStateOf(mediaPreferences.getBoolean("auto_download_photos", true))
    }
    var showMediaSettings by remember { mutableStateOf(false) }
    var showGroupInfo by remember(chat.id) { mutableStateOf(false) }
    var showDeleteGroupConfirmation by remember(chat.id) { mutableStateOf(false) }
    var showAddMembersDialog by remember(chat.id) { mutableStateOf(false) }
    var selectedNewMemberIds by remember(chat.id) { mutableStateOf<Set<String>>(emptySet()) }

    val ext = ChitChatThemeExtras.colors
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var draft by remember(chat.id) { mutableStateOf("") }
    var showEmojiTray by remember(chat.id) { mutableStateOf(false) }
    var showSearch by remember(chat.id) { mutableStateOf(false) }
    var searchTerm by remember(chat.id) { mutableStateOf("") }
    var actionTarget by remember { mutableStateOf<Message?>(null) }

    var deleteConfirmationTarget by remember { mutableStateOf<Message?>(null) }
    var deleteForEveryoneSelected by remember { mutableStateOf(false) }
    var memberPendingRemoval by remember(chat.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(editingMessage?.id) {
        if (editingMessage != null) {
            draft = editingMessage.text
        }
    }

    LaunchedEffect(messagesState) {
        if (messagesState is UiState.Success) {
            onMarkRead(chat, messagesState.data)
            if (messagesState.data.isNotEmpty() && searchTerm.isBlank()) {
                listState.animateScrollToItem(messagesState.data.lastIndex)
            }
        }
    }

    var knownMediaMessageIds by remember(chat.id) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(messagesState, autoDownloadPhotos) {
        val currentMessages = (messagesState as? UiState.Success)?.data ?: return@LaunchedEffect
        val previousIds = knownMediaMessageIds
        if (previousIds != null && autoDownloadPhotos) {
            currentMessages
                .filter { message ->
                    message.id !in previousIds &&
                        message.senderId != currentUserId &&
                        !message.deleted &&
                        message.messageType == "MEDIA" &&
                        message.mediaMimeType.orEmpty().startsWith("image/")
                }
                .forEach(onOpenAttachment)
        }
        knownMediaMessageIds = currentMessages.mapTo(mutableSetOf()) { it.id }
    }

    val chatTitle = chat.titleFor(currentUserId)
    val peerProfile = remember(directoryProfiles, chat.id, currentUserId) {
        directoryProfiles.firstOrNull { it.userId == chat.peerIdFor(currentUserId) }
    }
    val canShowPeerPresence = !chat.isGroup() &&
        !chat.isSelfChat(currentUserId) &&
        peerProfile != null &&
        peerProfile.lastSeenVisibility != "NOBODY"
    val subtitle = when {
        chat.isGroup() -> "${chat.memberUids.size} members"
        chat.isSelfChat(currentUserId) -> "Notes & reminders"
        !canShowPeerPresence -> ""
        peerProfile?.online == true -> "online"
        peerProfile?.lastSeenAt != null -> "last seen ${formatChatTimestamp(peerProfile.lastSeenAt)}"
        else -> "ChitChat"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ext.chatBackground)
            .imePadding()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                if (showSearch) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            showSearch = false
                            searchTerm = ""
                        }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Close search"
                            )
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            if (searchTerm.isEmpty()) {
                                Text(
                                    "Search in conversation...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            BasicTextField(
                                value = searchTerm,
                                onValueChange = { searchTerm = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (searchTerm.isNotEmpty()) {
                            IconButton(onClick = { searchTerm = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showBackButton) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("chat_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back to chats"
                                )
                            }
                        } else {
                            Spacer(Modifier.width(12.dp))
                        }

                        UserAvatar(
                            name = chatTitle,
                            colorHex = chat.avatarColorFor(currentUserId),
                            photoUrl = chat.avatarPhotoFor(currentUserId),
                            size = 40.dp,
                            isGroup = chat.isGroup()
                        )

                        Spacer(Modifier.width(10.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = chat.isGroup()) { showGroupInfo = true }
                                .testTag("group_info_button")
                        ) {
                            Text(
                                text = chatTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!chat.isSelfChat(currentUserId)) {
                            IconButton(
                                onClick = { onStartCall(CallType.VIDEO) },
                                modifier = Modifier.testTag("video_call_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = "Video call"
                                )
                            }

                            IconButton(
                                onClick = { onStartCall(CallType.VOICE) },
                                modifier = Modifier.testTag("voice_call_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = "Voice call"
                                )
                            }
                        }

                        IconButton(
                            onClick = { showMediaSettings = true },
                            modifier = Modifier.testTag("media_download_settings_button")
                        ) {
                            Icon(
                                Icons.Rounded.DownloadForOffline,
                                contentDescription = "Media download settings",
                                tint = if (autoDownloadPhotos) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { showSearch = true },
                            modifier = Modifier.testTag("in_chat_search_button")
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Search messages"
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AsyncImage(
                model = R.drawable.img_chat_wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (ext.isDark) 0.08f else 0.78f)
            )

            when (messagesState) {
                is UiState.Loading -> CenteredLoadingPanel()

                is UiState.Error -> ErrorBannerPanel(messagesState.message)

                is UiState.Success -> {
                    val displayed = remember(messagesState.data, searchTerm) {
                        val q = searchTerm.trim().lowercase()
                        if (q.isEmpty()) messagesState.data
                        else messagesState.data.filter {
                            it.text.lowercase().contains(q)
                        }
                    }

                    if (displayed.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                tonalElevation = 1.dp
                            ) {
                                Text(
                                    text = if (searchTerm.isNotBlank()) {
                                        "No messages match \"$searchTerm\""
                                    } else {
                                        "Say hello to start chatting!"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(
                                        horizontal = 18.dp,
                                        vertical = 12.dp
                                    )
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                horizontal = 12.dp,
                                vertical = 10.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                displayed,
                                key = { _, m -> m.id }
                            ) { index, msg ->
                                val prev = displayed.getOrNull(index - 1)
                                val showDayPill =
                                    prev == null || !sameCalendarDay(prev.createdAt, msg.createdAt)

                                if (showDayPill) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                            tonalElevation = 1.dp
                                        ) {
                                            Text(
                                                text = formatDayHeader(msg.createdAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(
                                                    horizontal = 12.dp,
                                                    vertical = 5.dp
                                                )
                                            )
                                        }
                                    }
                                }

                                if (MessageType.safeValueOf(msg.messageType) == MessageType.SYSTEM) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                        ) {
                                            Text(
                                                text = msg.text,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(
                                                    horizontal = 12.dp,
                                                    vertical = 5.dp
                                                )
                                            )
                                        }
                                    }
                                } else {
                                    val isMine = msg.senderId == currentUserId
                                    val showSenderName =
                                        chat.isGroup() &&
                                            !isMine &&
                                            (prev == null || prev.senderId != msg.senderId)

                                    val isReadByAllPeers =
                                        if (chat.isSelfChat(currentUserId)) true
                                        else chat.memberUids
                                            .filter { it != currentUserId }
                                            .all { msg.readBy.contains(it) }

                                    MessageBubble(
                                        message = msg,
                                        chatId = chat.id,
                                        imageLoader = chatImageLoader,
                                        isMine = isMine,
                                        showSenderName = showSenderName,
                                        isReadByPeer = isReadByAllPeers,
                                        onTap = {
                                            if (!msg.deleted && msg.messageType == "MEDIA" && !msg.mediaPath.isNullOrBlank()) {
                                                onOpenAttachment(msg)
                                            } else if (!msg.deleted) {
                                                actionTarget = msg
                                            }
                                        },
                                        onLongPress = {
                                            if (!msg.deleted) actionTarget = msg
                                        },
                                        onSwipeReply = {
                                            if (!msg.deleted) onStartReply(msg)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Transparent)
                .animateContentSize()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            AnimatedVisibility(
                visible = replyingTo != null || editingMessage != null
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 12.dp,
                                end = 4.dp,
                                top = 8.dp,
                                bottom = 8.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )

                        Spacer(Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (editingMessage != null) {
                                    "Editing message"
                                } else {
                                    replyingTo?.senderName ?: ""
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                text = (editingMessage?.text ?: replyingTo?.text).orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(onClick = {
                            if (editingMessage != null) draft = ""
                            onCancelContext()
                        }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Cancel",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    shadowElevation = 1.dp,
                    modifier = Modifier.weight(1f).animateContentSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { attachmentPicker.launch("*/*") },
                            enabled = editingMessage == null
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = "Attach photo, video or document",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { cameraCapture.launch(null) },
                            enabled = editingMessage == null,
                            modifier = Modifier.testTag("camera_capture_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "Take a photo",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = {
                                if (voiceRecorder != null) {
                                    stopVoiceRecording(send = true)
                                } else if (ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED) {
                                    startVoiceRecording()
                                } else {
                                    voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = editingMessage == null,
                            modifier = Modifier.testTag("voice_record_button")
                        ) {
                            Icon(
                                imageVector = if (voiceRecorder != null) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (voiceRecorder != null) "Stop and send voice message" else "Record voice message",
                                tint = if (voiceRecorder != null) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { showEmojiTray = !showEmojiTray },
                            modifier = Modifier.testTag("emoji_toggle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EmojiEmotions,
                                contentDescription = "Emoji picker",
                                tint = if (showEmojiTray) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp, horizontal = 4.dp)
                        ) {
                            if (draft.isEmpty()) {
                                Text(
                                    text = "Message",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            BasicTextField(
                                value = draft,
                                onValueChange = {
                                    if (it.length <= 2000) draft = it
                                },
                                maxLines = 5,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 24.dp, max = 112.dp)
                                    .testTag("message_input")
                            )
                        }

                        Spacer(Modifier.width(8.dp))
                    }
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(
                        alpha = if (draft.isNotBlank()) 1f else 0.45f
                    ),
                    shadowElevation = if (draft.isNotBlank()) 2.dp else 0.dp,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = draft.isNotBlank(),
                            role = Role.Button
                        ) {
                            onSendOrEdit(draft)
                            draft = ""
                            showEmojiTray = false
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        }
                        .testTag("send_message_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (editingMessage != null) {
                                Icons.Rounded.Edit
                            } else {
                                Icons.AutoMirrored.Rounded.Send
                            },
                            contentDescription = if (editingMessage != null) {
                                "Save edit"
                            } else {
                                "Send message"
                            },
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showEmojiTray) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(
                            horizontal = 10.dp,
                            vertical = 10.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(EmojiTrayItems) { emoji ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { draft += emoji }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(text = emoji, fontSize = 22.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGroupInfo && chat.isGroup()) {
        var editedGroupTitle by remember(chat.id, chat.groupTitle) {
            mutableStateOf(chat.groupTitle.orEmpty())
        }
        val isGroupAdmin = chat.createdBy == currentUserId
        BackHandler { showGroupInfo = false }

        Dialog(
            onDismissRequest = { showGroupInfo = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { showGroupInfo = false }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                        Text(
                            "Group info",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 28.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                UserAvatar(
                                    name = chat.titleFor(currentUserId),
                                    colorHex = chat.avatarColorFor(currentUserId),
                                    photoUrl = chat.avatarPhotoFor(currentUserId),
                                    size = 104.dp
                                )
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    chat.titleFor(currentUserId),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    "${chat.memberUids.size} participants",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Members",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                chat.memberUids.size.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        chat.memberUids.forEach { memberId ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(
                                    name = chat.memberNames[memberId] ?: "ChitChat member",
                                    colorHex = chat.memberColors[memberId] ?: "#008069",
                                    photoUrl = chat.memberPhotos[memberId],
                                    size = 48.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        chat.memberNames[memberId] ?: "ChitChat member",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (memberId == chat.createdBy) "Group admin" else "Member",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isGroupAdmin && memberId != currentUserId) {
                                    TextButton(onClick = { memberPendingRemoval = memberId }) {
                                        Text("Remove", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        if (isGroupAdmin) {
                            Spacer(Modifier.height(16.dp))
                            Text(
                                "Creator controls",
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    OutlinedTextField(
                                        value = editedGroupTitle,
                                        onValueChange = { if (it.length <= 80) editedGroupTitle = it },
                                        label = { Text("Edit group name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (chat.memberUids.size < 20) {
                                        Spacer(Modifier.height(8.dp))
                                        TextButton(
                                            onClick = {
                                                selectedNewMemberIds = emptySet()
                                                showAddMembersDialog = true
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Add or remove members")
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    TextButton(onClick = { showDeleteGroupConfirmation = true }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Delete group", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    if (isGroupAdmin) {
                        Surface(shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { showGroupInfo = false }) {
                                    Text("Cancel")
                                }
                                androidx.compose.material3.Button(
                                    onClick = {
                                        val cleanedTitle = editedGroupTitle.trim()
                                        if (cleanedTitle.isNotEmpty() && cleanedTitle != chat.groupTitle.orEmpty()) {
                                            onRenameGroup(cleanedTitle)
                                        }
                                        showGroupInfo = false
                                    },
                                    enabled = editedGroupTitle.isNotBlank() &&
                                        editedGroupTitle.trim() != chat.groupTitle.orEmpty()
                                ) {
                                    Text("Save changes")
                                }
                            }
                        }
                    }
                }
            }
        }
    }


    if (showDeleteGroupConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteGroupConfirmation = false },
            title = { Text("Delete this group?") },
            text = { Text("This permanently deletes the group and its message history for every member. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteGroupConfirmation = false
                    showGroupInfo = false
                    onDeleteGroup()
                }) { Text("Delete group", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteGroupConfirmation = false }) { Text("Cancel") } }
        )
    }

    if (showAddMembersDialog) {
        val availableMembers = directoryProfiles
            .filter { it.userId.isNotBlank() && it.userId !in chat.memberUids }
            .sortedBy { it.displayName.lowercase() }
        val remainingSlots = (20 - chat.memberUids.size).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { showAddMembersDialog = false },
            title = { Text("Add group members") },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text("Choose up to $remainingSlots people", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    if (availableMembers.isEmpty()) {
                        Text("No new contacts available to add.")
                    } else availableMembers.forEach { profile ->
                        val checked = profile.userId in selectedNewMemberIds
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                selectedNewMemberIds = if (checked) selectedNewMemberIds - profile.userId
                                else if (selectedNewMemberIds.size < remainingSlots) selectedNewMemberIds + profile.userId
                                else selectedNewMemberIds
                            }.padding(horizontal = 4.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(name = profile.displayName, colorHex = profile.avatarColor, photoUrl = profile.photoUrl, size = 40.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(profile.displayName.ifBlank { "ChitChat member" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Checkbox(checked = checked, onCheckedChange = { value ->
                                selectedNewMemberIds = if (value && selectedNewMemberIds.size < remainingSlots) selectedNewMemberIds + profile.userId
                                else selectedNewMemberIds - profile.userId
                            })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = selectedNewMemberIds.isNotEmpty(), onClick = {
                    val selected = availableMembers.filter { it.userId in selectedNewMemberIds }
                    showAddMembersDialog = false
                    onAddGroupMembers(selected)
                }) { Text("Add ${selectedNewMemberIds.size}") }
            },
            dismissButton = { TextButton(onClick = { showAddMembersDialog = false }) { Text("Cancel") } }
        )
    }

    memberPendingRemoval?.let { memberId ->
        val memberName = chat.memberNames[memberId]?.takeIf { it.isNotBlank() } ?: "this member"
        AlertDialog(
            onDismissRequest = { memberPendingRemoval = null },
            title = { Text("Remove group member?") },
            text = { Text("$memberName will no longer be part of this group.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        memberPendingRemoval = null
                        onRemoveGroupMember(memberId)
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { memberPendingRemoval = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showMediaSettings) {
        AlertDialog(
            onDismissRequest = { showMediaSettings = false },
            title = { Text("Media download settings") },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-download photos and GIFs", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Automatically save new incoming images to Downloads.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoDownloadPhotos,
                        onCheckedChange = { enabled ->
                            autoDownloadPhotos = enabled
                            mediaPreferences.edit().putBoolean("auto_download_photos", enabled).apply()
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showMediaSettings = false }) { Text("Done") }
            }
        )
    }

    val target = actionTarget

    if (target != null && !target.deleted) {
        val sheetState = rememberModalBottomSheetState()
        val isMine = target.senderId == currentUserId

        ModalBottomSheet(
            onDismissRequest = { actionTarget = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        QuickReactions.forEach { emoji ->
                            val selected = target.reactions[currentUserId] == emoji

                            Surface(
                                shape = CircleShape,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onReact(target, emoji)
                                        actionTarget = null
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(emoji, fontSize = 22.sp)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                ActionSheetRow(
                    Icons.AutoMirrored.Rounded.Reply,
                    "Reply"
                ) {
                    onStartReply(target)
                    actionTarget = null
                }

                ActionSheetRow(
                    Icons.Rounded.ContentCopy,
                    "Copy text"
                ) {
                    clipboard.setText(AnnotatedString(target.text))
                    onNotify("Copied to clipboard")
                    actionTarget = null
                }

                if (isMine) {
                    ActionSheetRow(
                        Icons.Rounded.Edit,
                        "Edit message"
                    ) {
                        onStartEdit(target)
                        actionTarget = null
                    }
                }

                ActionSheetRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete for me",
                    tint = MaterialTheme.colorScheme.error
                ) {
                    deleteConfirmationTarget = target
                    deleteForEveryoneSelected = false
                    actionTarget = null
                }

                if (isMine) {
                    ActionSheetRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Delete for everyone",
                        tint = MaterialTheme.colorScheme.error
                    ) {
                        deleteConfirmationTarget = target
                        deleteForEveryoneSelected = true
                        actionTarget = null
                    }
                }
            }
        }
    }

    val deleteTarget = deleteConfirmationTarget

    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = {
                deleteConfirmationTarget = null
            },
            title = {
                Text(
                    if (deleteForEveryoneSelected) {
                        "Delete for everyone?"
                    } else {
                        "Delete for me?"
                    }
                )
            },
            text = {
                Text(
                    if (deleteForEveryoneSelected) {
                        "This message will be deleted for everyone in this chat."
                    } else {
                        "This message will be deleted only from your chat."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (deleteForEveryoneSelected) {
                            onDeleteMessage(deleteTarget)
                        } else {
                            onDeleteForMe(deleteTarget)
                        }
                        deleteConfirmationTarget = null
                    }
                ) {
                    Text(
                        "Delete",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        deleteConfirmationTarget = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }


}

@Composable
private fun MessageBubble(
    message: Message,
    chatId: String,
    imageLoader: ImageLoader,
    isMine: Boolean,
    showSenderName: Boolean,
    isReadByPeer: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onSwipeReply: () -> Unit
) {
    val ext = ChitChatThemeExtras.colors
    val bubbleColor = if (isMine) ext.outgoingBubble else ext.incomingBubble
    var mediaPreviewUrl by remember(message.id) { mutableStateOf<String?>(null) }
    var showImagePreview by remember(message.id) { mutableStateOf(false) }
    val isImageAttachment = !message.deleted &&
        message.messageType == "MEDIA" &&
        message.mediaMimeType.orEmpty().startsWith("image/")

    LaunchedEffect(message.id, message.mediaPath, message.mediaMimeType) {
        val path = message.mediaPath
        if (!message.deleted && message.mediaMimeType.orEmpty().startsWith("image/") && !path.isNullOrBlank()) {
            mediaPreviewUrl = runCatching {
                val token = FirebaseAuth.getInstance().currentUser
                    ?.getIdToken(false)?.await()?.token
                    ?: throw IllegalStateException("Sign-in required")
                MediaStorage.downloadUrl(path, chatId, token)
            }.getOrNull()
        } else {
            mediaPreviewUrl = null
        }
    }

    val replyThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val bubbleShape = RoundedCornerShape(
        topStart = if (isMine) 14.dp else 4.dp,
        topEnd = if (isMine) 4.dp else 14.dp,
        bottomStart = 14.dp,
        bottomEnd = 14.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            shadowElevation = 0.8.dp,
            modifier = Modifier
                .widthIn(min = 84.dp, max = 300.dp)
                .clip(bubbleShape)
                .pointerInput(message.id, replyThresholdPx) {
                    var dragDistance = 0f
                    var replyTriggered = false
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            if (dragAmount > 0f && !replyTriggered) {
                                dragDistance += dragAmount
                                if (dragDistance >= replyThresholdPx) {
                                    replyTriggered = true
                                    onSwipeReply()
                                }
                                change.consume()
                            }
                        },
                        onDragEnd = {
                            dragDistance = 0f
                            replyTriggered = false
                        },
                        onDragCancel = {
                            dragDistance = 0f
                            replyTriggered = false
                        }
                    )
                }
                .combinedClickable(
                    onClick = {
                        if (isImageAttachment) showImagePreview = true else onTap()
                    },
                    onLongClick = onLongPress
                )
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 7.dp
                )
            ) {
                if (showSenderName) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                }

                if (!message.replyToText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 5.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = 8.dp,
                                vertical = 5.dp
                            )
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )

                            Spacer(Modifier.width(7.dp))

                            Column {
                                Text(
                                    text = message.replyToSender ?: "Message",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )

                                Text(
                                    text = message.replyToText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (message.messageType == "MEDIA" && !message.deleted) {
                    val isImage = message.mediaMimeType.orEmpty().startsWith("image/")
                    if (isImage && mediaPreviewUrl != null) {
                        AsyncImage(
                            model = mediaPreviewUrl,
                            imageLoader = imageLoader,
                            contentDescription = message.mediaName ?: "Shared image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(240.dp)
                                .height(180.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showImagePreview = true }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when {
                                        isImage -> Icons.Rounded.Photo
                                        message.mediaMimeType.orEmpty().startsWith("video/") -> Icons.Rounded.Videocam
                                        message.mediaMimeType.orEmpty().startsWith("audio/") -> Icons.Rounded.Mic
                                        else -> Icons.Rounded.AttachFile
                                    },
                                    contentDescription = "Attachment",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (message.mediaMimeType.orEmpty().startsWith("audio/")) {
                                    "Voice message"
                                } else {
                                    message.mediaName ?: message.text
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${(message.mediaSize / 1024).coerceAtLeast(1)} KB • Tap to save",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontStyle = if (message.deleted) FontStyle.Italic else FontStyle.Normal
                        ),
                        color = if (message.deleted) ext.bubbleMeta else MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(Modifier.height(3.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (message.edited && !message.deleted) {
                        Text(
                            text = "Edited • ",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.bubbleMeta
                        )
                    }

                    Text(
                        text = formatMessageTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.bubbleMeta
                    )

                    if (isMine && !message.deleted) {
                        Spacer(Modifier.width(4.dp))
                        MessageReadTicks(isReadByPeer = isReadByPeer)
                    }
                }
            }
        }

        if (message.reactions.isNotEmpty() && !message.deleted) {
            val grouped = message.reactions.values.groupingBy { it }.eachCount()

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .padding(top = 2.dp)
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 6.dp,
                        vertical = 2.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    grouped.forEach { (emoji, count) ->
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }

    if (showImagePreview && isImageAttachment) {
        Dialog(onDismissRequest = { showImagePreview = false }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (mediaPreviewUrl != null) {
                        AsyncImage(
                            model = mediaPreviewUrl,
                            imageLoader = imageLoader,
                            contentDescription = message.mediaName ?: "Shared image",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 560.dp)
                        )
                    } else {
                        Text(
                            "Loading image preview...",
                            modifier = Modifier.padding(vertical = 32.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showImagePreview = false }) {
                            Text("Close")
                        }
                        TextButton(onClick = onTap) {
                            Text("Download")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint
        )

        Spacer(Modifier.width(16.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}
