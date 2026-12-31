package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallLog
import com.example.data.CallType
import com.example.data.PublicProfile
import com.example.data.UiState
import com.example.ui.components.CenteredLoadingPanel
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBannerPanel
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatChatTimestamp
import com.example.ui.components.formatDuration
import com.example.ui.theme.CallRed
import com.example.ui.theme.ChitChatThemeExtras
import org.webrtc.EglBase
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun CallsTab(
    callsState: UiState<List<CallLog>>,
    contacts: List<PublicProfile>,
    currentUserId: String,
    onCallContact: (PublicProfile, CallType) -> Unit,
    onRedial: (CallLog) -> Unit,
    onDeleteLog: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = ChitChatThemeExtras.colors
    var showMissedOnly by remember { mutableStateOf(false) }
    var historyPeer by remember { mutableStateOf<CallLog?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Text(
            text = "CALL HISTORY",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Row(
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !showMissedOnly,
                onClick = { showMissedOnly = false },
                label = { Text("All") },
                shape = RoundedCornerShape(20.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor = ext.pillBackground,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                border = null,
                modifier = Modifier.testTag("calls_filter_all")
            )
            FilterChip(
                selected = showMissedOnly,
                onClick = { showMissedOnly = true },
                label = { Text("Missed") },
                shape = RoundedCornerShape(20.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor = ext.pillBackground,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                border = null,
                modifier = Modifier.testTag("calls_filter_missed")
            )
        }

        when (callsState) {
            is UiState.Loading -> CenteredLoadingPanel(modifier = Modifier.weight(1f))
            is UiState.Error -> ErrorBannerPanel(callsState.message)
            is UiState.Success -> {
                val logs = callsState.data
                val visibleLogs = if (showMissedOnly) {
                    logs.filter { CallDirection.safeValueOf(it.direction) == CallDirection.MISSED }
                } else logs
                val otherContacts = contacts.filter { it.userId != currentUserId }

                if (visibleLogs.isEmpty() && (showMissedOnly || otherContacts.isEmpty())) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.Call,
                        title = if (showMissedOnly) "No missed calls" else "No calls yet",
                        subtitle = if (showMissedOnly) {
                            "Missed calls will appear here when someone cannot reach you."
                        } else {
                            "Start a voice or video call from any chat. Your call history stays private to your account."
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        if (otherContacts.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Start a call",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 10.dp)
                                )
                            }
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                                ) {
                                    items(otherContacts, key = { "quick_call_${it.userId}" }) { peer ->
                                        Column(
                                            modifier = Modifier.width(100.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            UserAvatar(
                                                name = peer.displayName,
                                                colorHex = peer.avatarColor,
                                                photoUrl = peer.photoUrl,
                                                size = 54.dp
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = peer.displayName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                IconButton(
                                                    onClick = { onCallContact(peer, CallType.VOICE) },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Call,
                                                        contentDescription = "Voice call ${peer.displayName}",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onCallContact(peer, CallType.VIDEO) },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Videocam,
                                                        contentDescription = "Video call ${peer.displayName}",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (visibleLogs.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Recent calls",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                            items(visibleLogs, key = { it.id }) { log ->
                                CallLogRow(
                                    log = log,
                                    onRedial = { onRedial(log) },
                                    onOpenHistory = { historyPeer = log },
                                    onDelete = { onDeleteLog(log.id) }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                                    thickness = 0.5.dp,
                                    color = ext.subtleDivider
                                )
                            }
                        } else {
                            item {
                                Text(
                                    text = if (showMissedOnly) "No missed calls" else "Your recent calls will appear here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                                )
                            }
                        }
                    }
                    historyPeer?.let { peer ->
                        val peerHistory = logs.filter { it.peerId == peer.peerId }
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { historyPeer = null },
                            title = { Text(peer.peerName) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        "Call history",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    peerHistory.forEach { entry ->
                                        val entryDirection = CallDirection.safeValueOf(entry.direction)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "${entryDirection.name.lowercase().replaceFirstChar { it.uppercase() }} ${CallType.safeValueOf(entry.callType).name.lowercase()}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (entryDirection == CallDirection.MISSED) CallRed else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    formatChatTimestamp(entry.createdAt),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (entry.durationSeconds > 0) {
                                                Text(
                                                    formatDuration(entry.durationSeconds.toInt()),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { historyPeer = null }) { Text("Close") }
                            },
                            dismissButton = {
                                TextButton(onClick = { onRedial(peer); historyPeer = null }) { Text("Call") }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallLogRow(
    log: CallLog,
    onRedial: () -> Unit,
    onOpenHistory: () -> Unit,
    onDelete: () -> Unit
) {
    val direction = CallDirection.safeValueOf(log.direction)
    val callType = CallType.safeValueOf(log.callType)
    val arrowIcon = when (direction) {
        CallDirection.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade
        CallDirection.INCOMING -> Icons.AutoMirrored.Rounded.CallReceived
        CallDirection.MISSED -> Icons.AutoMirrored.Rounded.CallMissed
    }
    val arrowTint = if (direction == CallDirection.MISSED) CallRed else MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenHistory)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(
            name = log.peerName,
            colorHex = log.peerAvatarColor,
            size = 48.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = log.peerName,
                style = MaterialTheme.typography.titleMedium,
                color = if (direction == CallDirection.MISSED) CallRed else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = arrowIcon,
                    contentDescription = direction.name,
                    tint = arrowTint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = buildString {
                        append(formatChatTimestamp(log.createdAt))
                        append(" • ")
                        append(if (callType == CallType.VIDEO) "Video call" else "Voice call")
                        if (log.durationSeconds > 0) {
                            append(" • ")
                            append(formatDuration(log.durationSeconds.toInt()))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete call log",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onRedial) {
            Icon(
                imageVector = if (callType == CallType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                contentDescription = "Call again",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun IncomingCallDialog(
    callerName: String,
    avatarColor: String,
    callerPhotoUrl: String? = null,
    callType: CallType,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onMessage: () -> Unit = {},
    onRemind: () -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDecline,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.96f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 24.dp)
        ) {
            val compactLayout = maxHeight < 700.dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = if (compactLayout) 12.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (callType == CallType.VIDEO) "Incoming video call" else "Incoming voice call",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(if (compactLayout) 20.dp else 44.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.18f),
                        modifier = Modifier.size(if (compactLayout) 124.dp else 156.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            UserAvatar(name = callerName, colorHex = avatarColor, photoUrl = callerPhotoUrl, size = if (compactLayout) 104.dp else 128.dp)
                        }
                    }
                    Spacer(Modifier.height(if (compactLayout) 14.dp else 24.dp))
                    Text(
                        text = callerName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "ChitChat call",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onMessage,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Message instead", color = MaterialTheme.colorScheme.onPrimary)
                        }
                        TextButton(
                            onClick = onRemind,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Remind me in 5 min", color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = CircleShape,
                            color = CallRed,
                            modifier = Modifier.size(76.dp).clip(CircleShape).clickable(onClick = onDecline)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.CallEnd, contentDescription = "Decline call", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Decline", color = MaterialTheme.colorScheme.onPrimary)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(76.dp).clip(CircleShape).clickable(onClick = onAnswer)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (callType == CallType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                    contentDescription = "Answer call",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Answer", color = MaterialTheme.colorScheme.onPrimary)
                    }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveCallDialog(
    session: ActiveCallSession,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onEndCall: () -> Unit,
    remoteVideoTrack: VideoTrack? = null,
    eglContext: EglBase.Context? = null
) {
    Dialog(
        onDismissRequest = onEndCall,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        if (session.callType == CallType.VIDEO) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                if (remoteVideoTrack != null && eglContext != null) {
                    val rendererState = remember { mutableStateOf<SurfaceViewRenderer?>(null) }
                    AndroidView(
                        factory = { viewContext ->
                            SurfaceViewRenderer(viewContext).also { renderer ->
                                renderer.init(eglContext, null)
                                renderer.setEnableHardwareScaler(true)
                                renderer.setMirror(false)
                                rendererState.value = renderer
                                remoteVideoTrack.addSink(renderer)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    DisposableEffect(remoteVideoTrack) {
                        onDispose {
                            rendererState.value?.let { renderer ->
                                remoteVideoTrack.removeSink(renderer)
                                renderer.release()
                            }
                            rendererState.value = null
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            UserAvatar(
                                name = session.peerName,
                                colorHex = session.peerAvatarColor,
                                size = 116.dp
                            )
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = session.peerName,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Waiting for video…",
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.62f),
                                0.22f to Color.Transparent,
                                0.68f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.78f)
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = session.peerName,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (session.isConnected) formatDuration(session.elapsedSeconds)
                            else if (session.isIncoming) "Connecting…" else "Calling…",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlCircle(
                            icon = if (session.isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                            label = "Speaker",
                            active = session.isSpeakerOn,
                            onClick = onToggleSpeaker
                        )
                        CallControlCircle(
                            icon = if (session.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = if (session.isMuted) "Unmute" else "Mute",
                            active = session.isMuted,
                            onClick = onToggleMute
                        )
                        CallControlCircle(
                            icon = if (session.isCameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            label = if (session.isCameraOn) "Camera on" else "Camera off",
                            active = session.isCameraOn,
                            onClick = onToggleCamera
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                shape = CircleShape,
                                color = CallRed,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .clickable { onEndCall() }
                                    .testTag("end_call_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.CallEnd,
                                        contentDescription = "End call",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "End",
                                color = Color.White.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF0A241E), Color(0xFF0B141A), Color(0xFF091A16))
                        )
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 32.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.White.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = "Voice call • Peer connection",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.88f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                        Spacer(Modifier.height(36.dp))
                        UserAvatar(
                            name = session.peerName,
                            colorHex = session.peerAvatarColor,
                            size = 112.dp
                        )
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = session.peerName,
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (session.isConnected) formatDuration(session.elapsedSeconds)
                            else if (session.isIncoming) "Connecting…" else "Calling…",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFA7C7BD),
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlCircle(
                            icon = if (session.isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                            label = "Speaker",
                            active = session.isSpeakerOn,
                            onClick = onToggleSpeaker
                        )
                        CallControlCircle(
                            icon = if (session.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = if (session.isMuted) "Unmute" else "Mute",
                            active = session.isMuted,
                            onClick = onToggleMute
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                shape = CircleShape,
                                color = CallRed,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .clickable { onEndCall() }
                                    .testTag("end_call_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.CallEnd,
                                        contentDescription = "End call",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("End", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControlCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = if (active) Color.White else Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .clickable { onClick() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) Color(0xFF0B141A) else Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
    }
}
