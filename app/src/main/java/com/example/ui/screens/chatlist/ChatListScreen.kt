package com.example.ui.screens.chatlist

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.ChatSummary
import com.example.domain.model.UiState
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateView
import com.example.ui.components.LoadingStateView
import com.example.ui.components.SearchBarField
import com.example.ui.components.TimestampFormatter
import com.example.ui.components.UserAvatar
import com.example.ui.components.WowoBrandLogo
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
  viewModel: ChatListViewModel,
  onOpenChat: (chatId: String, otherUserId: String) -> Unit,
  onOpenContacts: () -> Unit,
  onOpenProfile: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val currentUserProfile by viewModel.currentUserProfile.collectAsStateWithLifecycle()

  Scaffold(
    containerColor = SoftWhite,
    topBar = {
      TopAppBar(
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MidnightNavy,
            titleContentColor = PureWhite,
            actionIconContentColor = PureWhite,
          ),
        title = {
          Row(verticalAlignment = Alignment.CenterVertically) {
            WowoBrandLogo(size = 34.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = stringResource(id = R.string.app_name),
              style = MaterialTheme.typography.titleLarge,
              color = PureWhite,
            )
          }
        },
        actions = {
          IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("nav_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Settings,
              contentDescription = "Settings",
              tint = PureWhite,
            )
          }
          IconButton(
            onClick = onOpenProfile,
            modifier = Modifier.padding(end = 6.dp).testTag("nav_profile_button"),
          ) {
            UserAvatar(
              name = currentUserProfile?.name ?: "Me",
              photoUrl = currentUserProfile?.profileImage.orEmpty(),
              size = 34.dp,
            )
          }
        },
      )
    },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = onOpenContacts,
        containerColor = ElectricBlue,
        contentColor = PureWhite,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.testTag("new_chat_fab"),
        icon = {
          Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = null,
          )
        },
        text = { Text(text = "New Chat", style = MaterialTheme.typography.labelLarge) },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier.widthIn(max = 600.dp).fillMaxSize(),
      ) {
        SearchBarField(
          query = searchQuery,
          onQueryChange = viewModel::onSearchQueryChange,
          placeholder = stringResource(R.string.chats_search_hint),
          testTag = "chats_search_input",
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )

        when (val state = chatsState) {
          is UiState.Loading -> LoadingStateView("Loading conversations…")
          is UiState.Error -> ErrorStateView(message = state.message)
          is UiState.Success -> {
            if (state.data.isEmpty()) {
              EmptyStateView(
                icon = Icons.Outlined.ChatBubbleOutline,
                title =
                  if (searchQuery.isBlank()) stringResource(R.string.chats_empty_title)
                  else "No matching conversations",
                subtitle =
                  if (searchQuery.isBlank()) stringResource(R.string.chats_empty_subtitle)
                  else "Try a different contact name or message keyword.",
                actionLabel = if (searchQuery.isBlank()) "Start a Chat" else null,
                onAction = if (searchQuery.isBlank()) onOpenContacts else null,
              )
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                items(
                  items = state.data,
                  key = { it.chatId },
                ) { chat ->
                  val otherId = chat.otherParticipantId(viewModel.currentUserId)
                  ChatListItemCard(
                    chat = chat,
                    currentUserId = viewModel.currentUserId,
                    onClick = {
                      if (otherId.isNotBlank()) {
                        onOpenChat(chat.chatId, otherId)
                      }
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ChatListItemCard(
  chat: ChatSummary,
  currentUserId: String,
  onClick: () -> Unit,
) {
  val contactName = chat.otherParticipantName(currentUserId)
  val contactPhoto = chat.otherParticipantPhoto(currentUserId)
  val unreadCount = chat.unreadCountFor(currentUserId)
  val timeText = TimestampFormatter.formatChatListTime(chat.lastMessageTime)
  val previewPrefix = if (chat.lastSenderId == currentUserId) "You: " else ""

  Card(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .testTag("chat_item_${chat.chatId}"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      UserAvatar(name = contactName, photoUrl = contactPhoto, size = 50.dp)
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = contactName,
            style = MaterialTheme.typography.titleMedium,
            color = MidnightNavy,
            fontWeight = if (unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Text(
            text = timeText,
            style = MaterialTheme.typography.labelSmall,
            color = if (unreadCount > 0) ElectricBlue else SlateGrey,
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (chat.lastMessageE2eeVersion >= 1 && chat.lastMessageCiphertext.isNotBlank()) {
            Icon(
              imageVector = Icons.Outlined.Lock,
              contentDescription = "End-to-end encrypted",
              tint = SlateGrey,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
          }
          Text(
            text = "$previewPrefix${chat.displayLastMessage}",
            style = MaterialTheme.typography.bodyMedium,
            color = if (unreadCount > 0) MidnightNavy else SlateGrey,
            fontWeight = if (unreadCount > 0) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          if (unreadCount > 0) {
            Surface(
              shape = CircleShape,
              color = ElectricBlue,
              modifier = Modifier.size(22.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                  style = MaterialTheme.typography.labelSmall,
                  color = PureWhite,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        }
      }
    }
  }
}
