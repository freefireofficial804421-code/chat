package com.example.ui.screens.chat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.media.MediaFileHelper
import com.example.domain.crypto.E2eeCryptoEngine
import com.example.domain.model.ChatMessage
import com.example.domain.model.LiveLocationState
import com.example.domain.model.PublicProfile
import com.example.domain.model.TransferProgress
import com.example.domain.model.UiState
import com.example.domain.util.ValidationUtils
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateView
import com.example.ui.components.LoadingStateView
import com.example.ui.components.SearchBarField
import com.example.ui.components.TimestampFormatter
import com.example.ui.components.UserAvatar
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueLight
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
  viewModel: ChatDetailViewModel,
  onNavigateBack: () -> Unit,
) {
  val context = LocalContext.current
  val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
  val otherUser by viewModel.otherUser.collectAsStateWithLifecycle()
  val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
  val composerState by viewModel.composerState.collectAsStateWithLifecycle()
  val isOtherTyping by viewModel.isOtherTyping.collectAsStateWithLifecycle()
  val isSearchVisible by viewModel.isSearchVisible.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val isLoadingOlder by viewModel.isLoadingOlder.collectAsStateWithLifecycle()
  val hasMoreOlder by viewModel.hasMoreOlder.collectAsStateWithLifecycle()
  val starredIds by viewModel.starredMessageIds.collectAsStateWithLifecycle()
  val forwardTargets by viewModel.forwardTargets.collectAsStateWithLifecycle()
  val activeUploads by viewModel.activeUploads.collectAsStateWithLifecycle()
  val downloadingStates by viewModel.downloadingStates.collectAsStateWithLifecycle()
  val cachedFiles by viewModel.cachedFiles.collectAsStateWithLifecycle()
  val myLiveLocation by viewModel.myLiveLocation.collectAsStateWithLifecycle()
  val otherLiveLocation by viewModel.otherLiveLocation.collectAsStateWithLifecycle()
  val locationPreviewState by viewModel.locationPreviewState.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  val listState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()
  val clipboardManager = LocalClipboardManager.current

  var showSecurityDialog by remember { mutableStateOf(false) }
  var showAttachmentMenu by remember { mutableStateOf(false) }
  var showLocationPicker by remember { mutableStateOf(false) }
  var selectedActionMessage by remember { mutableStateOf<ChatMessage?>(null) }
  var messageToForward by remember { mutableStateOf<ChatMessage?>(null) }
  var highlightedMessageId by remember { mutableStateOf<String?>(null) }
  var photoViewerMessage by remember { mutableStateOf<ChatMessage?>(null) }
  var videoPlayerPair by remember { mutableStateOf<Pair<ChatMessage, File>?>(null) }
  var pendingCameraTarget by remember { mutableStateOf<Pair<Uri, File>?>(null) }
  var capturedCameraPreview by remember { mutableStateOf<Pair<Uri, File>?>(null) }

  val galleryLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
      if (uris.isNotEmpty()) {
        viewModel.sendGalleryUris(context, uris)
      }
    }

  val documentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
      if (uri != null) {
        viewModel.sendDocumentUri(context, uri)
      }
    }

  val cameraTakePictureLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.TakePicture()
    ) { success ->
      val target = pendingCameraTarget
      pendingCameraTarget = null
      if (success && target != null) {
        capturedCameraPreview = target
      } else {
        target?.second?.delete()
      }
    }

  val launchCameraCapture = {
    val target = MediaFileHelper.createTempCameraImageUri(context)
    pendingCameraTarget = target
    cameraTakePictureLauncher.launch(target.first)
  }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
      if (granted) {
        launchCameraCapture()
      } else {
        coroutineScope.launch {
          snackbarHostState.showSnackbar("Camera permission is required to take a photo.")
        }
      }
    }

  val locationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
      val granted =
        grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
          grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
      if (granted) {
        showLocationPicker = true
        viewModel.loadCurrentLocationPreview()
      } else {
        coroutineScope.launch {
          snackbarHostState.showSnackbar("Location permission is required to share your location.")
        }
      }
    }

  LaunchedEffect(composerState.sendError) {
    val err = composerState.sendError
    if (err != null) {
      snackbarHostState.showSnackbar(err)
      viewModel.clearSendError()
    }
  }

  LaunchedEffect(Unit) {
    viewModel.snackbarEvents.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  LaunchedEffect(highlightedMessageId) {
    if (highlightedMessageId != null) {
      delay(1400L)
      highlightedMessageId = null
    }
  }

  val messageList = (messagesState as? UiState.Success)?.data.orEmpty()
  val messageCount = messageList.size
  LaunchedEffect(messageCount, searchQuery) {
    if (messageCount > 0 && searchQuery.isBlank()) {
      listState.animateScrollToItem(messageCount)
    }
  }
  LaunchedEffect(messageList) {
    messageList.forEach { msg ->
      if (msg.attachment?.isMediaFile == true) {
        viewModel.refreshCachedStatus(context, msg)
      }
    }
  }

  val contactName = otherUser?.name?.takeIf { it.isNotBlank() } ?: "WOWO User"
  val contactPhoto = otherUser?.profileImage.orEmpty()
  val isE2eeReady =
    !otherUser?.publicKey.isNullOrBlank() && !currentUser?.publicKey.isNullOrBlank()

  Scaffold(
    containerColor = SoftWhite,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
            modifier = Modifier.testTag("chat_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { showSecurityDialog = true },
          ) {
            UserAvatar(name = contactName, photoUrl = contactPhoto, size = 38.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = contactName,
                style = MaterialTheme.typography.titleMedium,
                color = PureWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (isOtherTyping) {
                TypingHeaderSubtitle()
              } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = if (isE2eeReady) OnlineGreen else SoftWhite.copy(alpha = 0.7f),
                    modifier = Modifier.size(12.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(
                    text = if (isE2eeReady) "End-to-end encrypted" else "Checking security key…",
                    style = MaterialTheme.typography.labelSmall,
                    color = SoftWhite.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        },
        actions = {
          IconButton(
            onClick = viewModel::toggleSearchVisibility,
            modifier = Modifier.testTag("chat_search_toggle_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Search,
              contentDescription = stringResource(R.string.cd_search_messages),
              tint = PureWhite,
            )
          }
          IconButton(
            onClick = { showSecurityDialog = true },
            modifier = Modifier.testTag("chat_security_info_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.VerifiedUser,
              contentDescription = "Encryption info",
              tint = PureWhite,
            )
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding).background(SoftWhite),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
      ) {
        AnimatedVisibility(visible = isSearchVisible) {
          Surface(
            color = PureWhite,
            border = BorderStroke(1.dp, DividerGrey),
            modifier = Modifier.fillMaxWidth(),
          ) {
            SearchBarField(
              query = searchQuery,
              onQueryChange = viewModel::onSearchQueryChanged,
              placeholder = stringResource(R.string.chat_search_hint),
              testTag = "chat_search_input",
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
          }
        }

        ActiveLiveLocationBanner(
          myLive = myLiveLocation,
          otherLive = otherLiveLocation,
          otherName = contactName,
          onStopSharing = viewModel::stopLiveLocation,
          onOpenMaps = { lat, lng, label ->
            openCoordinatesInMaps(context, lat, lng, label) { err ->
              coroutineScope.launch { snackbarHostState.showSnackbar(err) }
            }
          },
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          when (val state = messagesState) {
            is UiState.Loading -> LoadingStateView("Loading encrypted messages…")
            is UiState.Error -> ErrorStateView(message = state.message)
            is UiState.Success -> {
              if (state.data.isEmpty()) {
                EmptyStateView(
                  icon = Icons.Outlined.Forum,
                  title =
                    if (searchQuery.isBlank()) stringResource(R.string.chat_empty_title)
                    else "No matching messages",
                  subtitle =
                    if (searchQuery.isBlank()) {
                      "Messages in this chat are secured with end-to-end encryption. Say hello to start!"
                    } else {
                      "Try a different keyword or load earlier encrypted history."
                    },
                  actionLabel =
                    if (searchQuery.isNotBlank() && hasMoreOlder) stringResource(R.string.chat_load_earlier)
                    else null,
                  onAction =
                    if (searchQuery.isNotBlank() && hasMoreOlder) viewModel::loadOlderMessages
                    else null,
                )
              } else {
                LazyColumn(
                  state = listState,
                  modifier = Modifier.fillMaxSize(),
                  contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  item(key = "e2ee_notice_banner") {
                    Column(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalAlignment = Alignment.CenterHorizontally,
                      verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricBlueLight,
                        modifier = Modifier.fillMaxWidth(),
                      ) {
                        Row(
                          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.Center,
                        ) {
                          Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MidnightNavy,
                            modifier = Modifier.size(14.dp),
                          )
                          Spacer(modifier = Modifier.width(6.dp))
                          Text(
                            text =
                              "Messages are end-to-end encrypted (ECDH P-256 + AES-256-GCM). Tap header to verify safety number.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MidnightNavy,
                          )
                        }
                      }
                      if (hasMoreOlder) {
                        OutlinedButton(
                          onClick = viewModel::loadOlderMessages,
                          enabled = !isLoadingOlder,
                          shape = RoundedCornerShape(20.dp),
                          modifier = Modifier.testTag("chat_load_earlier_button"),
                        ) {
                          if (isLoadingOlder) {
                            CircularProgressIndicator(
                              modifier = Modifier.size(14.dp),
                              strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                          }
                          Text(
                            text = stringResource(R.string.chat_load_earlier),
                            style = MaterialTheme.typography.labelMedium,
                          )
                        }
                      }
                    }
                  }
                  items(
                    items = state.data,
                    key = {
                      it.messageId.ifBlank {
                        "${it.senderId}_${it.timestamp}_${it.ciphertext.hashCode()}_${it.messageText.hashCode()}"
                      }
                    },
                  ) { message ->
                    val isSentByMe = message.senderId == viewModel.currentUserId
                    val isStarred = message.messageId in starredIds
                    val isHighlighted = message.messageId == highlightedMessageId
                    MessageBubbleRow(
                      message = message,
                      isSentByMe = isSentByMe,
                      isStarred = isStarred,
                      isHighlighted = isHighlighted,
                      cachedFile = cachedFiles[message.messageId],
                      downloadProgress = downloadingStates[message.messageId],
                      myLiveState = myLiveLocation,
                      otherLiveState = otherLiveLocation,
                      onLongPress = { selectedActionMessage = message },
                      onSwipeToReply = { viewModel.startReply(message) },
                      onQuotedReplyTap = { replyId ->
                        val targetIdx =
                          if (!replyId.isNullOrBlank()) {
                            state.data.indexOfFirst { it.messageId == replyId }
                          } else -1
                        if (targetIdx >= 0) {
                          highlightedMessageId = replyId
                          coroutineScope.launch {
                            listState.animateScrollToItem(targetIdx + 1)
                          }
                        } else {
                          viewModel.notifyMessageNotInConversation()
                        }
                      },
                      onImageClick = {
                        photoViewerMessage = message
                        viewModel.downloadMediaToCache(context, message)
                      },
                      onVideoClick = {
                        viewModel.downloadMediaToCache(context, message) { file ->
                          videoPlayerPair = message to file
                        }
                      },
                      onDocumentOpen = { viewModel.openDocumentAttachment(context, message) },
                      onDocumentSave = { viewModel.saveAttachmentToDownloads(context, message) },
                      onLocationOpenMaps = { lat, lng, label ->
                        openCoordinatesInMaps(context, lat, lng, label) { err ->
                          coroutineScope.launch { snackbarHostState.showSnackbar(err) }
                        }
                      },
                      onStopLiveLocation = viewModel::stopLiveLocation,
                    )
                  }
                }
              }
            }
          }
        }

        MessageComposerBar(
          text = composerState.draftText,
          isSending = composerState.isSending,
          replyingTo = composerState.replyingTo,
          editingMessage = composerState.editingMessage,
          activeUploads = activeUploads,
          currentUserId = viewModel.currentUserId,
          otherUserName = contactName,
          onCancelReply = viewModel::cancelReply,
          onCancelEdit = viewModel::cancelEdit,
          onDismissUploadError = viewModel::dismissUploadError,
          onOpenAttachments = { showAttachmentMenu = true },
          onTextChange = viewModel::onDraftChanged,
          onSend = viewModel::sendMessage,
        )
      }
    }
  }

  if (showAttachmentMenu) {
    AttachmentMenuSheet(
      onDismiss = { showAttachmentMenu = false },
      onSelectGallery = {
        showAttachmentMenu = false
        galleryLauncher.launch(
          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
      },
      onSelectCamera = {
        showAttachmentMenu = false
        val hasPermission =
          ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
          launchCameraCapture()
        } else {
          cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
      },
      onSelectDocument = {
        showAttachmentMenu = false
        documentLauncher.launch(arrayOf("*/*"))
      },
      onSelectLocation = {
        showAttachmentMenu = false
        val hasFine =
          ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasCoarse =
          ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
          showLocationPicker = true
          viewModel.loadCurrentLocationPreview()
        } else {
          locationPermissionLauncher.launch(
            arrayOf(
              Manifest.permission.ACCESS_FINE_LOCATION,
              Manifest.permission.ACCESS_COARSE_LOCATION,
            )
          )
        }
      },
    )
  }

  if (showLocationPicker) {
    LocationPickerSheet(
      locationState = locationPreviewState,
      onDismiss = {
        showLocationPicker = false
        viewModel.clearLocationPreview()
      },
      onRefreshLocation = viewModel::loadCurrentLocationPreview,
      onSendCurrentLocation = { point ->
        showLocationPicker = false
        viewModel.clearLocationPreview()
        viewModel.sendCurrentLocation(point)
      },
      onShareLiveLocation = { point, minutes ->
        showLocationPicker = false
        viewModel.clearLocationPreview()
        viewModel.startLiveLocation(point, minutes)
      },
    )
  }

  val cameraPreview = capturedCameraPreview
  if (cameraPreview != null) {
    CameraCaptionDialog(
      previewFile = cameraPreview.second,
      onDismiss = {
        capturedCameraPreview = null
        cameraPreview.second.delete()
      },
      onSend = { caption ->
        capturedCameraPreview = null
        viewModel.sendCameraPhoto(context, cameraPreview.first, cameraPreview.second, caption)
      },
    )
  }

  val activePhotoMsg = photoViewerMessage
  if (activePhotoMsg != null) {
    PhotoViewerDialog(
      message = activePhotoMsg,
      cachedFile = cachedFiles[activePhotoMsg.messageId],
      downloadProgress = downloadingStates[activePhotoMsg.messageId],
      onDismiss = { photoViewerMessage = null },
      onSaveToGallery = { viewModel.saveAttachmentToDownloads(context, activePhotoMsg) },
    )
  }

  val activeVideoPair = videoPlayerPair
  if (activeVideoPair != null) {
    VideoPlayerDialog(
      message = activeVideoPair.first,
      videoFile = activeVideoPair.second,
      onDismiss = { videoPlayerPair = null },
      onSaveToMovies = { viewModel.saveAttachmentToDownloads(context, activeVideoPair.first) },
    )
  }

  val activeActionMessage = selectedActionMessage
  if (activeActionMessage != null) {
    val isDeleted = activeActionMessage.isDeletedForEveryone
    val canEdit = activeActionMessage.canEdit(viewModel.currentUserId)
    val canDeleteEveryone = activeActionMessage.canDeleteForEveryone(viewModel.currentUserId)
    val isStarred = activeActionMessage.messageId in starredIds
    val hasMediaFile = activeActionMessage.attachment?.isMediaFile == true

    ModalBottomSheet(
      onDismissRequest = { selectedActionMessage = null },
      containerColor = PureWhite,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
      ) {
        if (!isDeleted) {
          ActionSheetItem(
            icon = Icons.AutoMirrored.Filled.Reply,
            label = "Reply",
            testTag = "action_reply",
            onClick = {
              viewModel.startReply(activeActionMessage)
              selectedActionMessage = null
            },
          )
          if (hasMediaFile) {
            ActionSheetItem(
              icon = Icons.Outlined.Download,
              label = "Save to device",
              testTag = "action_save_media",
              onClick = {
                viewModel.saveAttachmentToDownloads(context, activeActionMessage)
                selectedActionMessage = null
              },
            )
          }
          ActionSheetItem(
            icon = Icons.Outlined.ContentCopy,
            label = "Copy text",
            testTag = "action_copy",
            onClick = {
              clipboardManager.setText(AnnotatedString(activeActionMessage.displayContent))
              selectedActionMessage = null
            },
          )
          ActionSheetItem(
            icon = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
            label = if (isStarred) "Unstar message" else "Star message",
            testTag = "action_star",
            onClick = {
              viewModel.toggleStar(activeActionMessage)
              selectedActionMessage = null
            },
          )
          ActionSheetItem(
            icon = Icons.AutoMirrored.Filled.Forward,
            label = "Forward",
            testTag = "action_forward",
            onClick = {
              viewModel.loadForwardTargets()
              messageToForward = activeActionMessage
              selectedActionMessage = null
            },
          )
          if (canEdit) {
            ActionSheetItem(
              icon = Icons.Outlined.Edit,
              label = "Edit message",
              testTag = "action_edit",
              onClick = {
                viewModel.startEdit(activeActionMessage)
                selectedActionMessage = null
              },
            )
          }
        }
        if (canDeleteEveryone) {
          ActionSheetItem(
            icon = Icons.Outlined.DeleteForever,
            label = "Delete for everyone",
            tint = ErrorRed,
            testTag = "action_delete_everyone",
            onClick = {
              viewModel.deleteForEveryone(activeActionMessage)
              selectedActionMessage = null
            },
          )
        }
        ActionSheetItem(
          icon = Icons.Outlined.Delete,
          label = "Delete for me",
          tint = ErrorRed,
          testTag = "action_delete_me",
          onClick = {
            viewModel.deleteForMe(activeActionMessage)
            selectedActionMessage = null
          },
        )
      }
    }
  }

  val forwardingMsg = messageToForward
  if (forwardingMsg != null) {
    ForwardMessageDialog(
      targets = forwardTargets,
      onDismiss = { messageToForward = null },
      onSelectTarget = { target ->
        viewModel.forwardMessage(forwardingMsg, target)
        messageToForward = null
      },
    )
  }

  if (showSecurityDialog) {
    val safetyNumber =
      remember(currentUser?.publicKey, otherUser?.publicKey) {
        E2eeCryptoEngine.computePairSafetyNumber(
          currentUser?.publicKey.orEmpty(),
          otherUser?.publicKey.orEmpty(),
        )
      }
    AlertDialog(
      onDismissRequest = { showSecurityDialog = false },
      title = { Text("End-to-End Encryption") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text =
              "Messages, photos, videos, documents, and live locations between you and $contactName are encrypted on-device using ECDH P-256, HKDF-SHA256, and AES-256-GCM before reaching the server.",
            style = MaterialTheme.typography.bodySmall,
            color = SlateGrey,
          )
          if (safetyNumber.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = SoftWhite,
              border = BorderStroke(1.dp, DividerGrey),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp)) {
                Text(
                  text = "Verify Safety Number",
                  style = MaterialTheme.typography.labelMedium,
                  color = MidnightNavy,
                  fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text = safetyNumber,
                  style = MaterialTheme.typography.bodyMedium,
                  fontFamily = FontFamily.Monospace,
                  color = ElectricBlue,
                )
              }
            }
          } else {
            Text(
              text = "Safety number will appear once both participants have initialized encryption keys.",
              style = MaterialTheme.typography.bodySmall,
              color = SlateGrey,
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showSecurityDialog = false }) {
          Text("Done", color = ElectricBlue)
        }
      },
    )
  }
}

private fun openCoordinatesInMaps(
  context: Context,
  lat: Double,
  lng: Double,
  label: String,
  onError: (String) -> Unit,
) {
  val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
  val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  try {
    context.startActivity(geoIntent)
  } catch (_: Exception) {
    val webUri = Uri.parse("https://maps.google.com/?q=$lat,$lng")
    val webIntent = Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
      context.startActivity(webIntent)
    } catch (_: Exception) {
      onError("No maps or browser app available to open location.")
    }
  }
}

@Composable
private fun TypingHeaderSubtitle() {
  val transition = rememberInfiniteTransition(label = "typing_pulse")
  val alpha by
    transition.animateFloat(
      initialValue = 0.45f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(animation = tween(550), repeatMode = RepeatMode.Reverse),
      label = "typing_dot_alpha",
    )
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.testTag("chat_header_typing_status"),
  ) {
    Box(
      modifier =
        Modifier.size(7.dp).alpha(alpha).clip(CircleShape).background(OnlineGreen)
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = stringResource(R.string.chat_typing_status),
      style = MaterialTheme.typography.labelSmall,
      color = OnlineGreen,
      fontWeight = FontWeight.SemiBold,
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleRow(
  message: ChatMessage,
  isSentByMe: Boolean,
  isStarred: Boolean,
  isHighlighted: Boolean,
  cachedFile: File?,
  downloadProgress: TransferProgress?,
  myLiveState: LiveLocationState?,
  otherLiveState: LiveLocationState?,
  onLongPress: () -> Unit,
  onSwipeToReply: () -> Unit,
  onQuotedReplyTap: (String?) -> Unit,
  onImageClick: () -> Unit,
  onVideoClick: () -> Unit,
  onDocumentOpen: () -> Unit,
  onDocumentSave: () -> Unit,
  onLocationOpenMaps: (Double, Double, String) -> Unit,
  onStopLiveLocation: () -> Unit,
) {
  val bubbleShape =
    if (isSentByMe) {
      RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    } else {
      RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
    }

  val baseContainerColor = if (isSentByMe) ElectricBlue else PureWhite
  val highlightColor = if (isSentByMe) Color(0xFF1D4ED8) else ElectricBlueLight
  val containerColor by
    animateColorAsState(
      targetValue = if (isHighlighted) highlightColor else baseContainerColor,
      animationSpec = tween(250),
      label = "bubble_highlight",
    )
  val textColor =
    when {
      message.isDeletedForEveryone && isSentByMe -> PureWhite.copy(alpha = 0.78f)
      message.isDeletedForEveryone -> SlateGrey
      isSentByMe -> PureWhite
      else -> MidnightNavy
    }
  val timeColor = if (isSentByMe) PureWhite.copy(alpha = 0.78f) else SlateGrey

  var dragOffsetX by remember { mutableFloatStateOf(0f) }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .offset { IntOffset(dragOffsetX.roundToInt(), 0) }
        .pointerInput(message.messageId, message.isDeletedForEveryone) {
          if (message.isDeletedForEveryone) return@pointerInput
          detectHorizontalDragGestures(
            onDragEnd = {
              if (dragOffsetX >= 64f) {
                onSwipeToReply()
              }
              dragOffsetX = 0f
            },
            onDragCancel = { dragOffsetX = 0f },
            onHorizontalDrag = { _, dragAmount ->
              val updated = (dragOffsetX + dragAmount).coerceIn(0f, 88f)
              dragOffsetX = updated
            },
          )
        },
    horizontalArrangement = if (isSentByMe) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      modifier =
        Modifier.widthIn(max = 304.dp)
          .clip(bubbleShape)
          .combinedClickable(
            onClick = {},
            onLongClick = onLongPress,
          )
          .testTag("message_bubble_${message.messageId}"),
      shape = bubbleShape,
      color = containerColor,
      border = if (isSentByMe) null else BorderStroke(1.dp, DividerGrey),
      shadowElevation = if (isSentByMe) 1.dp else 0.5.dp,
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
      ) {
        if (message.isForwarded && !message.isDeletedForEveryone) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
              Modifier.padding(bottom = 4.dp)
                .testTag("message_forwarded_badge_${message.messageId}"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.Forward,
              contentDescription = null,
              tint = timeColor,
              modifier = Modifier.size(12.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.chat_forwarded_label),
              style = MaterialTheme.typography.labelSmall,
              fontStyle = FontStyle.Italic,
              color = timeColor,
            )
          }
        }

        val hasQuote =
          !message.isDeletedForEveryone &&
            (message.replyInfo != null || !message.replyToMessageId.isNullOrBlank())
        if (hasQuote) {
          val replyInfo = message.replyInfo
          val quoteBg = if (isSentByMe) PureWhite.copy(alpha = 0.16f) else SoftWhite
          val barColor = if (isSentByMe) PureWhite else ElectricBlue
          Surface(
            color = quoteBg,
            shape = RoundedCornerShape(10.dp),
            modifier =
              Modifier.fillMaxWidth()
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                  onQuotedReplyTap(replyInfo?.id ?: message.replyToMessageId)
                }
                .testTag("message_quote_${message.messageId}"),
          ) {
            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
              Box(
                modifier =
                  Modifier.width(3.dp)
                    .height(if (replyInfo != null) 34.dp else 20.dp)
                    .background(barColor, RoundedCornerShape(2.dp))
              )
              Spacer(modifier = Modifier.width(8.dp))
              if (replyInfo != null) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = replyInfo.senderName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSentByMe) PureWhite else ElectricBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = replyInfo.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSentByMe) PureWhite.copy(alpha = 0.85f) else SlateGrey,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              } else {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = timeColor,
                    modifier = Modifier.size(14.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = stringResource(R.string.chat_reply_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = timeColor,
                  )
                }
              }
            }
          }
        }

        if (message.isDeletedForEveryone) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.testTag("message_deleted_label_${message.messageId}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Block,
              contentDescription = null,
              tint = textColor,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.chat_message_deleted),
              style = MaterialTheme.typography.bodyMedium,
              fontStyle = FontStyle.Italic,
              color = textColor,
            )
          }
        } else if (message.attachment != null) {
          MediaBubbleContent(
            message = message,
            attachment = message.attachment,
            isSentByMe = isSentByMe,
            textColor = textColor,
            timeColor = timeColor,
            cachedFile = cachedFile,
            downloadProgress = downloadProgress,
            myLiveState = myLiveState,
            otherLiveState = otherLiveState,
            onImageClick = onImageClick,
            onVideoClick = onVideoClick,
            onDocumentOpen = onDocumentOpen,
            onDocumentSave = onDocumentSave,
            onLocationOpenMaps = onLocationOpenMaps,
            onStopLiveLocation = onStopLiveLocation,
          )
        } else {
          Text(
            text = message.displayContent,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
          )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(
          modifier = Modifier.align(Alignment.End),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (isStarred && !message.isDeletedForEveryone) {
            Icon(
              imageVector = Icons.Filled.Star,
              contentDescription = stringResource(R.string.cd_star_message),
              tint = if (isSentByMe) Color(0xFFFDE047) else Color(0xFFF59E0B),
              modifier = Modifier.size(12.dp).testTag("message_star_badge_${message.messageId}"),
            )
          }
          if (message.isEdited && !message.isDeletedForEveryone) {
            Text(
              text = stringResource(R.string.chat_edited_label),
              style = MaterialTheme.typography.labelSmall,
              fontStyle = FontStyle.Italic,
              color = timeColor,
              modifier = Modifier.testTag("message_edited_badge_${message.messageId}"),
            )
          }
          if (message.encrypted && !message.isDeletedForEveryone) {
            Icon(
              imageVector = Icons.Outlined.Lock,
              contentDescription = "Encrypted",
              tint = timeColor,
              modifier = Modifier.size(11.dp),
            )
          }
          Text(
            text = TimestampFormatter.formatMessageTime(message.timestamp),
            style = MaterialTheme.typography.labelSmall,
            color = timeColor,
          )
          if (isSentByMe && !message.isDeletedForEveryone) {
            DeliveryReceiptTicks(message = message, defaultColor = timeColor)
          }
        }
      }
    }
  }
}

@Composable
private fun DeliveryReceiptTicks(
  message: ChatMessage,
  defaultColor: Color,
) {
  val (icon, tint, label) =
    when {
      message.hasPendingWrites ->
        Triple(Icons.Outlined.Schedule, defaultColor, "Pending send")
      message.deliveryStatus == ChatMessage.STATUS_READ ->
        Triple(Icons.Filled.DoneAll, Color(0xFF7DD3FC), "Read")
      message.deliveryStatus == ChatMessage.STATUS_DELIVERED ->
        Triple(Icons.Filled.DoneAll, defaultColor, "Delivered")
      else ->
        Triple(Icons.Filled.Done, defaultColor, "Sent")
    }
  Icon(
    imageVector = icon,
    contentDescription = label,
    tint = tint,
    modifier = Modifier.size(14.dp).testTag("message_ticks_${message.messageId}"),
  )
}

@Composable
private fun ActionSheetItem(
  icon: ImageVector,
  label: String,
  testTag: String,
  tint: Color = MidnightNavy,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 14.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = tint,
      modifier = Modifier.size(22.dp),
    )
    Spacer(modifier = Modifier.width(16.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = tint,
    )
  }
}

@Composable
private fun ForwardMessageDialog(
  targets: List<PublicProfile>,
  onDismiss: () -> Unit,
  onSelectTarget: (PublicProfile) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("forward_recipient_dialog"),
    title = { Text(stringResource(R.string.chat_forward_title)) },
    text = {
      if (targets.isEmpty()) {
        Text(
          text = "No contacts with active encryption keys available to forward to.",
          style = MaterialTheme.typography.bodyMedium,
          color = SlateGrey,
        )
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().height(260.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(targets, key = { it.uid }) { profile ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { onSelectTarget(profile) }
                  .padding(horizontal = 8.dp, vertical = 10.dp)
                  .testTag("forward_recipient_${profile.uid}"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              UserAvatar(name = profile.name, photoUrl = profile.profileImage, size = 38.dp)
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = profile.name,
                  style = MaterialTheme.typography.bodyLarge,
                  color = MidnightNavy,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (profile.about.isNotBlank()) {
                  Text(
                    text = profile.about,
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateGrey,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
            HorizontalDivider(color = DividerGrey.copy(alpha = 0.5f))
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel", color = ElectricBlue)
      }
    },
  )
}

@Composable
private fun MessageComposerBar(
  text: String,
  isSending: Boolean,
  replyingTo: ChatMessage?,
  editingMessage: ChatMessage?,
  activeUploads: List<TransferProgress>,
  currentUserId: String,
  otherUserName: String,
  onCancelReply: () -> Unit,
  onCancelEdit: () -> Unit,
  onDismissUploadError: (String) -> Unit,
  onOpenAttachments: () -> Unit,
  onTextChange: (String) -> Unit,
  onSend: () -> Unit,
) {
  val canSend = ValidationUtils.isValidMessageText(text) && !isSending

  Surface(
    color = PureWhite,
    border = BorderStroke(1.dp, DividerGrey),
    shadowElevation = 4.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding(),
    ) {
      UploadProgressStrip(
        uploads = activeUploads,
        onDismissError = onDismissUploadError,
      )

      if (editingMessage != null) {
        ComposerContextBanner(
          title = "Editing message",
          snippet = editingMessage.displayContent,
          tag = "composer_edit_banner",
          cancelCd = stringResource(R.string.cd_clear_edit),
          onCancel = onCancelEdit,
        )
      } else if (replyingTo != null) {
        val senderLabel =
          if (replyingTo.senderId == currentUserId) "You" else otherUserName
        ComposerContextBanner(
          title = "Replying to $senderLabel",
          snippet = replyingTo.displayContent,
          tag = "composer_reply_banner",
          cancelCd = stringResource(R.string.cd_clear_reply),
          onCancel = onCancelReply,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        if (editingMessage == null) {
          Surface(
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
            color = SoftWhite,
            border = BorderStroke(1.dp, DividerGrey),
          ) {
            IconButton(
              onClick = onOpenAttachments,
              enabled = !isSending,
              modifier = Modifier.fillMaxSize().testTag("chat_attach_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = stringResource(R.string.cd_attach_media),
                tint = ElectricBlue,
              )
            }
          }
          Spacer(modifier = Modifier.width(8.dp))
        }

        OutlinedTextField(
          value = text,
          onValueChange = onTextChange,
          modifier = Modifier.weight(1f).testTag("message_input"),
          placeholder = {
            Text(
              text = stringResource(R.string.chat_message_hint),
              style = MaterialTheme.typography.bodyMedium,
              color = SlateGrey,
            )
          },
          maxLines = 4,
          shape = RoundedCornerShape(22.dp),
          keyboardOptions =
            KeyboardOptions(
              capitalization = KeyboardCapitalization.Sentences,
              imeAction = ImeAction.Send,
            ),
          keyboardActions =
            KeyboardActions(
              onSend = { if (canSend) onSend() }
            ),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedContainerColor = SoftWhite,
              unfocusedContainerColor = SoftWhite,
              focusedBorderColor = ElectricBlue,
              unfocusedBorderColor = DividerGrey,
              focusedTextColor = MidnightNavy,
              unfocusedTextColor = MidnightNavy,
            ),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
          modifier = Modifier.size(48.dp),
          shape = CircleShape,
          color = if (canSend) ElectricBlue else DividerGrey,
        ) {
          IconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier.fillMaxSize().testTag("send_message_button"),
          ) {
            if (isSending) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = PureWhite,
                strokeWidth = 2.dp,
              )
            } else {
              Icon(
                imageVector =
                  if (editingMessage != null) Icons.Filled.Done else Icons.AutoMirrored.Filled.Send,
                contentDescription = stringResource(R.string.cd_send_message),
                tint = if (canSend) PureWhite else SlateGrey,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ComposerContextBanner(
  title: String,
  snippet: String,
  tag: String,
  cancelCd: String,
  onCancel: () -> Unit,
) {
  Surface(
    color = SoftWhite,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag(tag),
    shape = RoundedCornerShape(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.width(3.dp).height(32.dp).background(ElectricBlue, RoundedCornerShape(2.dp))
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelMedium,
          color = ElectricBlue,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = snippet,
          style = MaterialTheme.typography.bodySmall,
          color = SlateGrey,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onCancel,
        modifier = Modifier.testTag("composer_cancel_banner_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = cancelCd,
          tint = SlateGrey,
        )
      }
    }
  }
}
