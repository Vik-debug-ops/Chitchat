package com.example.ui.screens

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.PublicProfile
import com.example.data.StatusUpdate
import com.example.data.UiState
import com.example.ui.components.CenteredLoadingPanel
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBannerPanel
import com.example.ui.components.StatusRingAvatar
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatChatTimestamp
import com.example.ui.theme.ChitChatThemeExtras
import com.example.ui.theme.statusPaletteFor
import kotlinx.coroutines.delay

private val StatusStyles = listOf("EMERALD", "SUNSET", "OCEAN", "INDIGO", "SLATE", "ROSE")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesTab(
    statusesState: UiState<List<StatusUpdate>>,
    myProfile: PublicProfile,
    currentUserId: String,
    showCreateSheet: Boolean,
    onDismissCreateSheet: () -> Unit,
    onOpenCreateSheet: () -> Unit,
    onPostStatus: (String, String, Uri?) -> Unit,
    isBusy: Boolean,
    onMarkViewed: (StatusUpdate) -> Unit,
    onDeleteStatus: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = ChitChatThemeExtras.colors
    var viewingStatus by remember { mutableStateOf<StatusUpdate?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Text(
            text = "MY STATUS",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        // My Status Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenCreateSheet() }
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("add_status_row"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                UserAvatar(
                    name = myProfile.displayName,
                    colorHex = myProfile.avatarColor,
                    photoUrl = myProfile.photoUrl,
                    size = 54.dp
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add status",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "My status",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Tap to share a status update",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        HorizontalDivider(color = ext.subtleDivider, thickness = 0.5.dp)

        when (statusesState) {
            is UiState.Loading -> CenteredLoadingPanel(modifier = Modifier.weight(1f))
            is UiState.Error -> ErrorBannerPanel(statusesState.message)
            is UiState.Success -> {
                val allStatuses = statusesState.data
                val myStatuses = allStatuses.filter { it.userId == currentUserId }
                val others = allStatuses.filter { it.userId != currentUserId }

                if (allStatuses.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "No updates yet",
                        subtitle = "Post a quick status note to let everyone know what you're up to.",
                        ctaLabel = "Share status",
                        onCtaClick = onOpenCreateSheet,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        if (myStatuses.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Your updates",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp)
                                )
                            }
                            items(myStatuses, key = { it.id }) { status ->
                                StatusListRow(
                                    status = status,
                                    isMine = true,
                                    viewed = false,
                                    onClick = { viewingStatus = status }
                                )
                            }
                        }

                        if (others.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Recent updates",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp)
                                )
                            }
                            items(others, key = { it.id }) { status ->
                                val viewed = status.viewerUids.contains(currentUserId)
                                StatusListRow(
                                    status = status,
                                    isMine = false,
                                    viewed = viewed,
                                    onClick = {
                                        onMarkViewed(status)
                                        viewingStatus = status
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var caption by remember { mutableStateOf("") }
        var selectedStyle by remember { mutableStateOf("EMERALD") }
        var selectedMediaUri by remember { mutableStateOf<Uri?>(null) }
        var selectedMediaType by remember { mutableStateOf<String?>(null) }
        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) { selectedMediaUri = uri; selectedMediaType = "IMAGE" }
        }
        val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) { selectedMediaUri = uri; selectedMediaType = "VIDEO" }
        }
        val palette = statusPaletteFor(selectedStyle)

        ModalBottomSheet(
            onDismissRequest = onDismissCreateSheet,
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "New status update",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { imagePicker.launch("image/*") },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Add photo") }
                    androidx.compose.material3.OutlinedButton(
                        onClick = { videoPicker.launch("video/*") },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Add video") }
                }
                if (selectedMediaUri != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (selectedMediaType == "VIDEO") "Video selected" else "Photo selected",
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        IconButton(onClick = { selectedMediaUri = null; selectedMediaType = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove selected media")
                        }
                    }
                }
                Text("Images and videos up to 30 MB", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))

                // Live Preview Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(palette.start, palette.end)))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = caption.ifBlank { "Type your status..." },
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White.copy(alpha = if (caption.isBlank()) 0.65f else 1f),
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.height(14.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(StatusStyles) { styleKey ->
                        val p = statusPaletteFor(styleKey)
                        val isSelected = styleKey == selectedStyle
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(p.start, p.end)))
                                .then(
                                    if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier
                                )
                                .clickable { selectedStyle = styleKey }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = caption,
                    onValueChange = { if (it.length <= 300) caption = it },
                    label = { Text("Share a thought") },
                    supportingText = { Text("${caption.length}/300") },
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("status_caption_input")
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (caption.isNotBlank()) {
                            onPostStatus(caption, selectedStyle, selectedMediaUri)
                            onDismissCreateSheet()
                        }
                    },
                    enabled = (caption.isNotBlank() || selectedMediaUri != null) && !isBusy,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("post_status_button")
                ) {
                    Text(if (isBusy) "Uploading..." else "Post status")
                }
            }
        }
    }

    val activeStatus = viewingStatus
    if (activeStatus != null) {
        StatusViewerDialog(
            status = activeStatus,
            isMine = activeStatus.userId == currentUserId,
            onDismiss = { viewingStatus = null },
            onDelete = {
                onDeleteStatus(activeStatus.id)
                viewingStatus = null
            }
        )
    }
}

@Composable
private fun StatusListRow(
    status: StatusUpdate,
    isMine: Boolean,
    viewed: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusRingAvatar(
            name = status.authorName,
            colorHex = status.authorAvatarColor,
            photoUrl = status.authorPhotoUrl,
            viewed = viewed,
            size = 48.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isMine) "My update" else status.authorName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = formatChatTimestamp(status.createdAt) + if (isMine) " • ${status.viewerUids.size} views" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusViewerDialog(
    status: StatusUpdate,
    isMine: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = statusPaletteFor(status.bgStyle)
    var progress by remember(status.id) { mutableFloatStateOf(0f) }

    LaunchedEffect(status.id) {
        val duration = if (status.mediaType == "VIDEO") 30000L else 5000L
        val steps = (duration / 100L).toInt()
        repeat(steps) {
            delay(100L)
            progress = (it + 1) / steps.toFloat()
        }
        onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.start, palette.end)))
                .statusBarsPadding()
                .navigationBarsPadding()
                ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UserAvatar(
                        name = status.authorName,
                        colorHex = status.authorAvatarColor,
                        photoUrl = status.authorPhotoUrl,
                        size = 42.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isMine) "You" else status.authorName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = formatChatTimestamp(status.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    if (isMine) {
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete status",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close status",
                            tint = Color.White
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        status.mediaType == "IMAGE" && !status.mediaUrl.isNullOrBlank() -> {
                            AsyncImage(model = status.mediaUrl, contentDescription = "Status photo",
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)))
                        }
                        status.mediaType == "VIDEO" && !status.mediaUrl.isNullOrBlank() -> {
                            AndroidView(
                                factory = { viewContext ->
                                    VideoView(viewContext).apply {
                                        setVideoURI(Uri.parse(status.mediaUrl))
                                        setOnPreparedListener { player -> player.isLooping = true; start() }
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                                onRelease = { videoView -> videoView.stopPlayback() }
                            )
                        }
                        else -> Text(status.caption, style = MaterialTheme.typography.displaySmall,
                            color = Color.White, textAlign = TextAlign.Center)
                    }
                }
                if (status.caption.isNotBlank() && status.mediaUrl != null) {
                    Text(status.caption, color = Color.White, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp))
                }

                if (isMine) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${status.viewerUids.size} views",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
