package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PublicProfile
import com.example.ui.components.UserAvatar
import com.example.ui.theme.ChitChatThemeExtras

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewChatSheet(
    directory: List<PublicProfile>,
    currentUserId: String,
    knownContactIds: Set<String> = emptySet(),
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSelectPeer: (PublicProfile) -> Unit,
    onSelectSelf: () -> Unit,
    onCreateGroup: (String, List<PublicProfile>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val ext = ChitChatThemeExtras.colors
    var groupMode by remember { mutableStateOf(false) }
    var groupTitle by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    val selectedUids = remember { mutableStateListOf<String>() }

    val peers = remember(directory, currentUserId, filter) {
        val q = filter.trim().lowercase()
        directory.filter { it.userId != currentUserId }.filter {
            q.isEmpty() || it.displayName.lowercase().contains(q) || it.about.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (groupMode) "New group" else "New chat",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = {
                    groupMode = !groupMode
                    selectedUids.clear()
                }) {
                    Text(if (groupMode) "Direct chat" else "New group")
                }
            }

            if (groupMode) {
                OutlinedTextField(
                    value = groupTitle,
                    onValueChange = { if (it.length <= 80) groupTitle = it },
                    label = { Text("Group name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_title_input")
                )
                Spacer(Modifier.height(10.dp))
            }

            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Search people...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (!groupMode) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectSelf() }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("sheet_self_chat_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Message yourself", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Notes, reminders & drafts synced to your account",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item {
                        HorizontalDivider(color = ext.subtleDivider, modifier = Modifier.padding(vertical = 6.dp))
                    }
                }

                if (peers.isEmpty()) {
                    item {
                        Text(
                            text = if (groupMode) "Create a group now and start posting notes, or invite others to sign in to ChitChat."
                            else "No other contacts yet. When friends sign in to ChitChat, they'll appear right here!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp)
                        )
                    }
                } else {
                    items(peers, key = { it.userId }) { peer ->
                        val checked = selectedUids.contains(peer.userId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (groupMode) {
                                        if (checked) selectedUids.remove(peer.userId)
                                        else if (selectedUids.size < 19) selectedUids.add(peer.userId)
                                    } else {
                                        onSelectPeer(peer)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(
                                name = peer.displayName,
                                colorHex = peer.avatarColor,
                                photoUrl = peer.photoUrl,
                                size = 46.dp,
                                showOnlineDot = peer.online && (peer.lastSeenVisibility == "EVERYONE" || (peer.lastSeenVisibility == "CONTACTS" && peer.userId in knownContactIds))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = peer.about,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (groupMode) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { want ->
                                        if (want && selectedUids.size < 19) selectedUids.add(peer.userId)
                                        else if (!want) selectedUids.remove(peer.userId)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (groupMode) {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val members = peers.filter { selectedUids.contains(it.userId) }
                        onCreateGroup(groupTitle, members)
                    },
                    enabled = groupTitle.isNotBlank() && !isBusy,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("create_group_button")
                ) {
                    Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (selectedUids.isEmpty()) "Create group" else "Create group (${selectedUids.size + 1})",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
