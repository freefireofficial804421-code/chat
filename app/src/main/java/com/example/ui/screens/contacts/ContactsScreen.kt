package com.example.ui.screens.contacts

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.DeviceContact
import com.example.domain.model.MatchedContact
import com.example.domain.model.PublicProfile
import com.example.domain.util.ChatIdGenerator
import com.example.ui.components.CountryCodePickerDialog
import com.example.ui.components.CountryCodeSelectorChip
import com.example.ui.components.EmptyStateView
import com.example.ui.components.InfoBanner
import com.example.ui.components.LoadingStateView
import com.example.ui.components.SearchBarField
import com.example.ui.components.UserAvatar
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueLight
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OceanBlue
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
  viewModel: ContactsViewModel,
  onNavigateBack: () -> Unit,
  onSelectContact: (chatId: String, otherUserId: String) -> Unit,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var showContactsRationale by remember { mutableStateOf(false) }
  var showCountryPicker by remember { mutableStateOf(false) }

  val inviteMessage = stringResource(R.string.invite_message_template)
  val inviteUrl = stringResource(R.string.invite_link_url)

  val contactsPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        viewModel.syncPhoneContacts()
      } else {
        viewModel.onContactsPermissionDenied()
      }
    }

  fun openShareSheet(customContactName: String? = null) {
    val text =
      if (customContactName.isNullOrBlank()) {
        inviteMessage
      } else {
        "Hey $customContactName, join me on WOWO Chat for private end-to-end encrypted messaging: $inviteUrl"
      }
    val sendIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Join me on WOWO Chat")
        putExtra(Intent.EXTRA_TEXT, text)
      }
    context.startActivity(Intent.createChooser(sendIntent, "Invite to WOWO Chat"))
  }

  val queryTrimmed = uiState.searchQuery.trim()
  val canLookupUserId = viewModel.canLookupUserId(uiState.searchQuery)
  val showExactLookupRow =
    queryTrimmed.isNotEmpty() && (queryTrimmed.contains("@") || queryTrimmed.any(Char::isDigit)) && !canLookupUserId
  val canLookupExact = viewModel.canPerformExactLookup(uiState.searchQuery)

  val syncedIds = remember(uiState.syncedRegistered) { uiState.syncedRegistered.map { it.profile.uid }.toSet() }
  val filteredDiscoverable =
    remember(uiState.discoverableUsers, syncedIds) {
      uiState.discoverableUsers.filterNot { it.uid in syncedIds }
    }
  val filteredSynced =
    remember(uiState.syncedRegistered, queryTrimmed) {
      if (queryTrimmed.isBlank()) uiState.syncedRegistered
      else {
        val q = queryTrimmed.lowercase()
        uiState.syncedRegistered.filter {
          it.contactName.lowercase().contains(q) ||
            it.profile.name.lowercase().contains(q) ||
            it.profile.about.lowercase().contains(q)
        }
      }
    }
  val filteredInviteList =
    remember(uiState.syncedInviteList, queryTrimmed) {
      if (queryTrimmed.isBlank()) uiState.syncedInviteList
      else {
        val q = queryTrimmed.lowercase()
        uiState.syncedInviteList.filter {
          it.displayName.lowercase().contains(q) || it.normalizedPhone.contains(q)
        }
      }
    }

  Scaffold(
    containerColor = SoftWhite,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MidnightNavy,
            titleContentColor = PureWhite,
            navigationIconContentColor = PureWhite,
            actionIconContentColor = PureWhite,
          ),
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("contacts_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        title = {
          Text(
            text = stringResource(R.string.contacts_title),
            style = MaterialTheme.typography.titleLarge,
            color = PureWhite,
          )
        },
        actions = {
          IconButton(
            onClick = viewModel::refresh,
            enabled = !uiState.isLoadingDiscoverable,
            modifier = Modifier.testTag("contacts_refresh_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = "Refresh users",
            )
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxSize()) {
        SearchBarField(
          query = uiState.searchQuery,
          onQueryChange = viewModel::onSearchQueryChange,
          placeholder = stringResource(R.string.contacts_search_hint),
          testTag = "contacts_search_input",
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )

        if (canLookupUserId) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilledTonalButton(
              onClick = { viewModel.lookupUserById() },
              enabled = !uiState.isLookingUpExact,
              modifier = Modifier.fillMaxWidth().testTag("contacts_uid_lookup_button"),
              shape = RoundedCornerShape(12.dp),
              colors =
                ButtonDefaults.filledTonalButtonColors(
                  containerColor = ElectricBlueLight,
                  contentColor = OceanBlue,
                ),
            ) {
              if (uiState.isLookingUpExact) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Looking up WOWO ID…")
              } else {
                Icon(
                  imageVector = Icons.Outlined.Badge,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Find by WOWO User ID", maxLines = 1)
              }
            }
          }
        } else if (showExactLookupRow) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (!queryTrimmed.contains("@")) {
              CountryCodeSelectorChip(
                selectedCountry = uiState.selectedCountry,
                onClick = { showCountryPicker = true },
                testTag = "contacts_country_selector",
              )
            }
            FilledTonalButton(
              onClick = viewModel::lookupExactUser,
              enabled = canLookupExact && !uiState.isLookingUpExact,
              modifier = Modifier.weight(1f).testTag("contacts_exact_lookup_button"),
              shape = RoundedCornerShape(12.dp),
              colors =
                ButtonDefaults.filledTonalButtonColors(
                  containerColor = ElectricBlueLight,
                  contentColor = OceanBlue,
                ),
            ) {
              if (uiState.isLookingUpExact) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Searching directory…")
              } else {
                Icon(
                  imageVector = Icons.Outlined.PersonSearch,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text =
                    if (queryTrimmed.contains("@")) "Lookup Exact Email"
                    else "Lookup Exact Phone",
                  maxLines = 1,
                )
              }
            }
          }
        }

        LazyColumn(
          modifier = Modifier.fillMaxSize().testTag("contacts_lazy_column"),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (uiState.errorMessage != null) {
            item(key = "error_banner") {
              InfoBanner(text = uiState.errorMessage!!, isError = true)
            }
          }
          if (uiState.backendNotice != null) {
            item(key = "backend_notice") {
              InfoBanner(text = uiState.backendNotice!!, isError = false)
            }
          }

          // Compact Contact Sync + Invitation Quick Actions Card
          item(key = "sync_invite_card") {
            SyncAndInviteCard(
              isSyncing = uiState.isSyncingContacts,
              hasSynced = uiState.hasSyncedContacts,
              permissionDenied = uiState.contactsPermissionDenied,
              onSyncClick = {
                if (viewModel.hasContactsPermission()) {
                  viewModel.syncPhoneContacts()
                } else {
                  showContactsRationale = true
                }
              },
              onOpenSettings = {
                val intent =
                  Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                  )
                context.startActivity(intent)
              },
              onShareInvite = { openShareSheet() },
              onCopyInviteLink = {
                clipboardManager.setText(AnnotatedString(inviteUrl))
                scope.launch {
                  snackbarHostState.showSnackbar("Invite link copied to clipboard")
                }
              },
            )
          }

          // Exact Phone/Email Lookup Section
          if (uiState.exactLookupAttempted) {
            item(key = "exact_lookup_header") {
              SectionHeader(title = "Exact Directory Match")
            }
            val exactProfile = uiState.exactLookupProfile
            if (exactProfile != null) {
              item(key = "exact_match_${exactProfile.uid}") {
                val hasExistingChat = exactProfile.uid in uiState.existingChatUserIds
                PublicProfileRowCard(
                  displayTitle = exactProfile.name,
                  subtitle = exactProfile.about.ifBlank { "Verified WOWO Chat account" },
                  photoUrl = exactProfile.profileImage,
                  badgeText = if (hasExistingChat) "Open Chat" else "Verified Match",
                  isEncrypted = exactProfile.publicKey.isNotBlank(),
                  testTag = "exact_match_card",
                  onClick = {
                    val chatId = ChatIdGenerator.generate(viewModel.currentUserId, exactProfile.uid)
                    onSelectContact(chatId, exactProfile.uid)
                  },
                )
              }
            } else {
              item(key = "exact_match_none") {
                InfoBanner(
                  text = "No WOWO Chat account matched that lookup. Check the User ID, email, or phone number, or share an invite below.",
                  isError = false,
                )
              }
            }
          }

          // Registered on WOWO Chat (Live Firestore User Directory)
          val totalRegisteredCount = filteredSynced.size + filteredDiscoverable.size
          val hasAnyRegistered = totalRegisteredCount > 0

          item(key = "section_registered_header") {
            SectionHeader(
              title = "Registered on WOWO Chat",
              countBadge =
                if (!uiState.isLoadingDiscoverable && uiState.discoverableError == null) {
                  if (queryTrimmed.isBlank()) "$totalRegisteredCount" else "$totalRegisteredCount found"
                } else {
                  null
                },
              modifier = Modifier.testTag("section_registered_header"),
            )
          }

          if (uiState.isLoadingDiscoverable && !hasAnyRegistered) {
            item(key = "loading_discoverable") {
              Box(modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
                LoadingStateView("Loading WOWO Chat users…")
              }
            }
          } else if (uiState.discoverableError != null && !hasAnyRegistered) {
            item(key = "directory_error") {
              DirectoryErrorCard(
                message = uiState.discoverableError!!,
                onRetry = viewModel::refresh,
              )
            }
          } else if (!hasAnyRegistered) {
            item(key = "registered_empty") {
              EmptyStateView(
                icon = Icons.Outlined.Group,
                title =
                  if (queryTrimmed.isBlank()) stringResource(R.string.contacts_empty_title)
                  else "No matching users found",
                subtitle =
                  if (queryTrimmed.isBlank()) stringResource(R.string.contacts_empty_subtitle)
                  else "No discoverable WOWO Chat user matched \"$queryTrimmed\". Try another name, or look up an exact phone, email, or WOWO ID.",
                actionLabel = if (queryTrimmed.isNotBlank()) "Clear Search" else null,
                onAction = if (queryTrimmed.isNotBlank()) viewModel::clearSearch else null,
                modifier = Modifier.testTag("contacts_empty_directory"),
              )
            }
          } else {
            if (uiState.discoverableError != null) {
              item(key = "directory_error_banner") {
                InfoBanner(text = uiState.discoverableError!!, isError = true)
              }
            }
            items(
              items = filteredSynced,
              key = { "matched_${it.profile.uid}" },
            ) { matched: MatchedContact ->
              val hasExistingChat = matched.profile.uid in uiState.existingChatUserIds
              PublicProfileRowCard(
                displayTitle = matched.contactName,
                subtitle =
                  matched.profile.about.ifBlank { "In your contacts • End-to-end encrypted" },
                photoUrl = matched.profile.profileImage,
                badgeText = if (hasExistingChat) "Open Chat" else "Contact",
                isEncrypted = matched.profile.publicKey.isNotBlank(),
                testTag = "contact_item_${matched.profile.uid}",
                onClick = {
                  val chatId =
                    ChatIdGenerator.generate(viewModel.currentUserId, matched.profile.uid)
                  onSelectContact(chatId, matched.profile.uid)
                },
              )
            }

            items(
              items = filteredDiscoverable,
              key = { "discover_${it.uid}" },
            ) { user ->
              val hasExistingChat = user.uid in uiState.existingChatUserIds
              PublicProfileRowCard(
                displayTitle = user.name.ifBlank { "WOWO User" },
                subtitle = user.about.ifBlank { "Tap to start an encrypted chat" },
                photoUrl = user.profileImage,
                badgeText = if (hasExistingChat) "Open Chat" else "Start Chat",
                isEncrypted = user.publicKey.isNotBlank(),
                testTag = "contact_item_${user.uid}",
                onClick = {
                  val chatId = ChatIdGenerator.generate(viewModel.currentUserId, user.uid)
                  onSelectContact(chatId, user.uid)
                },
              )
            }
          }

          // Invite to WOWO Chat Section
          if (filteredInviteList.isNotEmpty()) {
            item(key = "section_invite_header") {
              Spacer(modifier = Modifier.height(6.dp))
              SectionHeader(
                title = "Invite to WOWO Chat",
                countBadge = "${filteredInviteList.size}",
                modifier = Modifier.testTag("section_invite_header"),
              )
            }
            items(
              items = filteredInviteList,
              key = { "invite_${it.normalizedPhone}" },
            ) { contact ->
              InviteContactRowCard(
                contact = contact,
                onInviteClick = { openShareSheet(contact.displayName) },
              )
            }
          }

          item(key = "my_wowo_id_card") {
            Spacer(modifier = Modifier.height(4.dp))
            MyWowoIdCard(
              uid = viewModel.currentUserId,
              onCopyUid = {
                clipboardManager.setText(AnnotatedString(viewModel.currentUserId))
                scope.launch {
                  snackbarHostState.showSnackbar("WOWO User ID copied")
                }
              },
            )
          }
        }
      }
    }
  }

  if (showContactsRationale) {
    AlertDialog(
      onDismissRequest = { showContactsRationale = false },
      modifier = Modifier.testTag("contacts_rationale_dialog"),
      title = { Text("Find Friends Privately") },
      text = {
        Text(
          "WOWO Chat requests Contacts permission only when you tap Sync Phone Contacts. Phone numbers are checked securely against verified accounts and your address book is never stored on our servers."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showContactsRationale = false
            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
          },
          modifier = Modifier.testTag("contacts_rationale_continue"),
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
        ) {
          Text("Continue")
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showContactsRationale = false },
          modifier = Modifier.testTag("contacts_rationale_dismiss"),
        ) {
          Text("Not Now")
        }
      },
    )
  }

  if (showCountryPicker) {
    CountryCodePickerDialog(
      selectedCountry = uiState.selectedCountry,
      onSelect = viewModel::onCountrySelected,
      onDismiss = { showCountryPicker = false },
    )
  }
}

@Composable
private fun MyWowoIdCard(
  uid: String,
  onCopyUid: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("contacts_my_uid_card"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Outlined.Badge,
        contentDescription = null,
        tint = OceanBlue,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Your WOWO User ID",
          style = MaterialTheme.typography.labelMedium,
          color = MidnightNavy,
        )
        Text(
          text = uid,
          style = MaterialTheme.typography.bodySmall,
          fontFamily = FontFamily.Monospace,
          color = SlateGrey,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(
        onClick = onCopyUid,
        modifier = Modifier.testTag("contacts_copy_uid_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.ContentCopy,
          contentDescription = "Copy WOWO User ID",
          tint = ElectricBlue,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text("Copy ID", color = ElectricBlue)
      }
    }
  }
}

@Composable
private fun SectionHeader(
  title: String,
  countBadge: String? = null,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall,
      color = OceanBlue,
    )
    if (!countBadge.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = ElectricBlueLight,
      ) {
        Text(
          text = countBadge,
          style = MaterialTheme.typography.labelSmall,
          color = OceanBlue,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
      }
    }
  }
}

@Composable
private fun DirectoryErrorCard(
  message: String,
  onRetry: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("contacts_directory_error"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(18.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.ErrorOutline,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(30.dp),
      )
      Text(
        text = "Unable to load user directory",
        style = MaterialTheme.typography.titleMedium,
        color = MidnightNavy,
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = SlateGrey,
      )
      Button(
        onClick = onRetry,
        modifier = Modifier.testTag("contacts_retry_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
      ) {
        Icon(
          imageVector = Icons.Outlined.Refresh,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text("Retry")
      }
    }
  }
}

@Composable
private fun SyncAndInviteCard(
  isSyncing: Boolean,
  hasSynced: Boolean,
  permissionDenied: Boolean,
  onSyncClick: () -> Unit,
  onOpenSettings: () -> Unit,
  onShareInvite: () -> Unit,
  onCopyInviteLink: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("contacts_sync_card"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (permissionDenied) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = SoftWhite,
          border = BorderStroke(1.dp, DividerGrey),
          modifier = Modifier.fillMaxWidth().testTag("contacts_permission_denied_banner"),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text =
                "Contacts permission was declined. You can still search users above, run exact phone/email lookup, or share an invite link.",
              style = MaterialTheme.typography.bodySmall,
              color = MidnightNavy,
            )
            TextButton(onClick = onOpenSettings, contentPadding = PaddingValues(0.dp)) {
              Text("Open App Settings to Enable Contacts", color = ElectricBlue)
            }
          }
        }
      }

      Button(
        onClick = onSyncClick,
        enabled = !isSyncing,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("contacts_sync_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
      ) {
        if (isSyncing) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = PureWhite,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Matching Contacts…")
        } else {
          Icon(
            imageVector = Icons.Outlined.Contacts,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(if (hasSynced) "Refresh Phone Contacts" else "Sync Phone Contacts")
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onShareInvite,
          modifier = Modifier.weight(1f).height(48.dp).testTag("contacts_share_invite_button"),
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, DividerGrey),
        ) {
          Icon(
            imageVector = Icons.Outlined.Share,
            contentDescription = null,
            tint = ElectricBlue,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Share Invite", color = MidnightNavy, maxLines = 1)
        }
        OutlinedButton(
          onClick = onCopyInviteLink,
          modifier = Modifier.weight(1f).height(48.dp).testTag("contacts_copy_invite_button"),
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, DividerGrey),
        ) {
          Icon(
            imageVector = Icons.Outlined.ContentCopy,
            contentDescription = null,
            tint = OceanBlue,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Copy Link", color = MidnightNavy, maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun PublicProfileRowCard(
  displayTitle: String,
  subtitle: String,
  photoUrl: String,
  badgeText: String,
  isEncrypted: Boolean = true,
  testTag: String,
  onClick: () -> Unit,
) {
  Card(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .testTag(testTag),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      UserAvatar(name = displayTitle, photoUrl = photoUrl, size = 48.dp)
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = displayTitle.ifBlank { "WOWO User" },
            style = MaterialTheme.typography.titleMedium,
            color = MidnightNavy,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (isEncrypted) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
              imageVector = Icons.Outlined.Lock,
              contentDescription = "End-to-end encrypted",
              tint = OnlineGreen,
              modifier = Modifier.size(14.dp),
            )
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = SlateGrey,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = ElectricBlueLight,
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.ChatBubbleOutline,
            contentDescription = null,
            tint = OceanBlue,
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall,
            color = OceanBlue,
          )
        }
      }
      Spacer(modifier = Modifier.width(4.dp))
      Icon(
        imageVector = Icons.Outlined.ChevronRight,
        contentDescription = "Start chat with $displayTitle",
        tint = SlateGrey,
      )
    }
  }
}

@Composable
private fun InviteContactRowCard(
  contact: DeviceContact,
  onInviteClick: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("invite_item_${contact.contactId}"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      UserAvatar(name = contact.displayName, photoUrl = "", size = 44.dp)
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = contact.displayName,
          style = MaterialTheme.typography.titleSmall,
          color = MidnightNavy,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = contact.normalizedPhone,
          style = MaterialTheme.typography.bodySmall,
          color = SlateGrey,
          maxLines = 1,
        )
      }
      FilledTonalButton(
        onClick = onInviteClick,
        modifier = Modifier.height(40.dp).testTag("invite_button_${contact.contactId}"),
        shape = RoundedCornerShape(10.dp),
        colors =
          ButtonDefaults.filledTonalButtonColors(
            containerColor = ElectricBlueLight,
            contentColor = OnlineGreen,
          ),
      ) {
        Text(text = "Invite", color = OceanBlue)
      }
    }
  }
}
