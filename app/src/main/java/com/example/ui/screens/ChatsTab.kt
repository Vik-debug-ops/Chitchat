package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Chat
import com.example.data.ChatFilter
import com.example.data.UiState
import com.example.ui.components.CenteredLoadingPanel
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBannerPanel
import com.example.ui.components.MessageReadTicks
import com.example.ui.components.UnreadBadge
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatChatTimestamp
import com.example.ui.theme.ChitChatThemeExtras

@Composable
fun ChatsTab(
    chatsState: UiState<List<Chat>>,
    currentUserId: String,
    selectedChatId: String?,
    searchQuery: String,
    activeFilter: ChatFilter,
    favouriteChatIds: Set<String>,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ChatFilter) -> Unit,
    onToggleFavourite: (Chat) -> Unit,
    onChatClick: (Chat) -> Unit,
    onNewChatClick: () -> Unit,
    onSelfChatClick: () -> Unit,
    onClearChat: (Chat) -> Unit,
    onDeleteConversation: (Chat) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = ChitChatThemeExtras.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Modern WhatsApp pill search bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ext.pillBackground)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search chats",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search chats or messages...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chats_search_input")
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Filter Chips row (All / Unread / Groups)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ChatFilter.entries) { filter ->
                val selected = filter == activeFilter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterChange(filter) },
                    label = {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        containerColor = ext.pillBackground,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    border = null,
                    modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        when (chatsState) {
            is UiState.Loading -> CenteredLoadingPanel(modifier = Modifier.weight(1f))
            is UiState.Error -> ErrorBannerPanel(chatsState.message)
            is UiState.Success -> {
                val chats = chatsState.data
                if (chats.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        EmptyStatePanel(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            title = if (searchQuery.isNotBlank() || activeFilter != ChatFilter.ALL) {
                                "No matching chats"
                            } else {
                                "Start your first conversation"
                            },
                            subtitle = if (searchQuery.isNotBlank() || activeFilter != ChatFilter.ALL) {
                                "Try clearing your search or switching back to All."
                            } else {
                                "Message friends in real time, create a group, or jot notes to yourself."
                            },
                            ctaLabel = "New chat",
                            onCtaClick = onNewChatClick
                        )
                        if (searchQuery.isBlank() && activeFilter == ChatFilter.ALL) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .padding(horizontal = 24.dp)
                                    .clickable { onSelfChatClick() }
                                    .testTag("quick_self_chat_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Message yourself",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Save notes, links, and reminders right here",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        items(chats, key = { it.id }) { chat ->
                            val isSelected = chat.id == selectedChatId
                            ChatListRow(
                                chat = chat,
                                currentUserId = currentUserId,
                                isSelected = isSelected,
                                isFavourite = chat.id in favouriteChatIds,
                                onClick = { onChatClick(chat) },
                                onToggleFavourite = { onToggleFavourite(chat) },
                                onClearChat = { onClearChat(chat) },
                                onDeleteConversation = { onDeleteConversation(chat) }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                                thickness = 0.5.dp,
                                color = ext.subtleDivider
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatListRow(
    chat: Chat,
    currentUserId: String,
    isSelected: Boolean,
    isFavourite: Boolean,
    onClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onClearChat: () -> Unit,
    onDeleteConversation: () -> Unit
) {
    val ext = ChitChatThemeExtras.colors
    var menuExpanded by remember { mutableStateOf(false) }
    var showClearConfirmation by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val unread = chat.unreadFor(currentUserId)
    val title = chat.titleFor(currentUserId)
    val clearedAt = chat.clearedAt[currentUserId]
    val previewCleared = clearedAt != null && (
        chat.lastMessageAt == null ||
            !chat.lastMessageAt.toDate().after(clearedAt.toDate())
        )
    val previewText = if (previewCleared) "" else chat.lastMessageText
    val sentByMe = !previewCleared &&
        chat.lastMessageSenderId == currentUserId &&
        previewText.isNotBlank()
    val otherMembers = chat.memberUids.filterNot { it == currentUserId }
    val peerRead = sentByMe && otherMembers.isNotEmpty() &&
        otherMembers.all { it in chat.lastMessageReadBy }
    val rowBg by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else MaterialTheme.colorScheme.background,
        label = "chat-row-selection"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .animateContentSize()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_row_${chat.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(
            name = title,
            colorHex = chat.avatarColorFor(currentUserId),
            photoUrl = chat.avatarPhotoFor(currentUserId),
            size = 50.dp,
            isGroup = chat.isGroup()
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isFavourite) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = "Favourite chat",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatChatTimestamp(chat.lastMessageAt ?: chat.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unread > 0) ext.unreadBadge else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread > 0) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (sentByMe && chat.lastMessageType != "SYSTEM") {
                    MessageReadTicks(isReadByPeer = peerRead)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = previewText.ifBlank { "Tap to start chatting" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unread > 0) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread > 0) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (unread > 0) {
                    Spacer(Modifier.width(8.dp))
                    UnreadBadge(count = unread)
                }
            }
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Chat options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text(if (isFavourite) "Remove from favourites" else "Add to favourites") },
                    onClick = {
                        menuExpanded = false
                        onToggleFavourite()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Clear chat") },
                    onClick = {
                        menuExpanded = false
                        showClearConfirmation = true
                    }
                )
                DropdownMenuItem(
                    text = { Text("Delete conversation") },
                    onClick = {
                        menuExpanded = false
                        showDeleteConfirmation = true
                    }
                )
            }
        }
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Clear this chat?") },
            text = {
                Text("All messages will be hidden only from your account. The other person will still see the conversation.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmation = false
                        onClearChat()
                    }
                ) { Text("Clear chat") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }
    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete this conversation?") },
            text = {
                Text("This conversation will disappear from your chat list only. The other person will still have their chat. It can reappear when a new message is sent.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmation = false
                        onDeleteConversation()
                    }
                ) { Text("Delete conversation") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
