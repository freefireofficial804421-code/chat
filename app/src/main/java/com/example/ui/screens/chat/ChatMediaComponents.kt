package com.example.ui.screens.chat

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ChatAttachment
import com.example.domain.model.ChatMessage
import com.example.domain.model.LiveLocationState
import com.example.domain.model.TransferProgress
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueLight
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ErrorSurface
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentMenuSheet(
  onDismiss: () -> Unit,
  onSelectGallery: () -> Unit,
  onSelectCamera: () -> Unit,
  onSelectDocument: () -> Unit,
  onSelectLocation: () -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = PureWhite,
    modifier = Modifier.testTag("attachment_menu_sheet"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = stringResource(R.string.attachment_menu_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MidnightNavy,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        AttachmentOptionTile(
          icon = Icons.Outlined.PhotoLibrary,
          label = stringResource(R.string.attachment_gallery),
          subtitle = "Photos & videos",
          accentColor = Color(0xFF7C3AED),
          bgColor = Color(0xFFF3E8FF),
          testTag = "attachment_option_gallery",
          modifier = Modifier.weight(1f),
          onClick = onSelectGallery,
        )
        AttachmentOptionTile(
          icon = Icons.Outlined.CameraAlt,
          label = stringResource(R.string.attachment_camera),
          subtitle = "Take photo",
          accentColor = Color(0xFF0D9488),
          bgColor = Color(0xFFCCFBF1),
          testTag = "attachment_option_camera",
          modifier = Modifier.weight(1f),
          onClick = onSelectCamera,
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        AttachmentOptionTile(
          icon = Icons.Outlined.Description,
          label = stringResource(R.string.attachment_document),
          subtitle = "PDF, Office, ZIP",
          accentColor = ElectricBlue,
          bgColor = ElectricBlueLight,
          testTag = "attachment_option_document",
          modifier = Modifier.weight(1f),
          onClick = onSelectDocument,
        )
        AttachmentOptionTile(
          icon = Icons.Outlined.LocationOn,
          label = stringResource(R.string.attachment_location),
          subtitle = "Current or Live",
          accentColor = OnlineGreen,
          bgColor = Color(0xFFDCFCE7),
          testTag = "attachment_option_location",
          modifier = Modifier.weight(1f),
          onClick = onSelectLocation,
        )
      }
    }
  }
}

@Composable
private fun AttachmentOptionTile(
  icon: ImageVector,
  label: String,
  subtitle: String,
  accentColor: Color,
  bgColor: Color,
  testTag: String,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = SoftWhite,
    border = BorderStroke(1.dp, DividerGrey),
    modifier =
      modifier
        .defaultMinSize(minHeight = 76.dp)
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).background(bgColor),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = label,
          tint = accentColor,
          modifier = Modifier.size(22.dp),
        )
      }
      Column {
        Text(
          text = label,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MidnightNavy,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = SlateGrey,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
fun UploadProgressStrip(
  uploads: List<TransferProgress>,
  onDismissError: (String) -> Unit,
) {
  if (uploads.isEmpty()) return
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    uploads.forEach { upload ->
      val hasError = !upload.error.isNullOrBlank()
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (hasError) ErrorSurface else SoftWhite,
        border = BorderStroke(1.dp, if (hasError) ErrorRed.copy(alpha = 0.35f) else DividerGrey),
        modifier = Modifier.fillMaxWidth().testTag("upload_progress_${upload.id}"),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = if (hasError) "${upload.label}: ${upload.error}" else "Sending ${upload.label}…",
              style = MaterialTheme.typography.labelMedium,
              color = if (hasError) ErrorRed else MidnightNavy,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            if (hasError) {
              IconButton(
                onClick = { onDismissError(upload.id) },
                modifier = Modifier.size(48.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Close,
                  contentDescription = "Dismiss upload error",
                  tint = ErrorRed,
                  modifier = Modifier.size(18.dp),
                )
              }
            } else {
              Text(
                text = "${(upload.progress * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricBlue,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
          if (!hasError) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
              progress = { upload.progress.coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
              color = ElectricBlue,
              trackColor = DividerGrey,
            )
          }
        }
      }
    }
  }
}

@Composable
fun ActiveLiveLocationBanner(
  myLive: LiveLocationState?,
  otherLive: LiveLocationState?,
  otherName: String,
  onStopSharing: () -> Unit,
  onOpenMaps: (Double, Double, String) -> Unit,
) {
  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(myLive, otherLive) {
    while (true) {
      nowMs = System.currentTimeMillis()
      delay(10_000L)
    }
  }

  val isMyActive = myLive != null && myLive.isActive && myLive.expiresAtMs > nowMs
  val isOtherActive = otherLive != null && otherLive.isActive && otherLive.expiresAtMs > nowMs
  if (!isMyActive && !isOtherActive) return

  val pulseTransition = rememberInfiniteTransition(label = "live_banner_pulse")
  val pulseAlpha by
    pulseTransition.animateFloat(
      initialValue = 0.4f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
      label = "live_dot",
    )

  Surface(
    color = Color(0xFFECFDF5),
    border = BorderStroke(1.dp, OnlineGreen.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth().testTag("active_live_location_banner"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier.size(10.dp).alpha(pulseAlpha).clip(CircleShape).background(OnlineGreen)
      )
      Column(modifier = Modifier.weight(1f)) {
        val statusText =
          when {
            isMyActive && isOtherActive -> "You & $otherName are sharing live location"
            isMyActive -> {
              val mins = ((myLive.expiresAtMs - nowMs) / 60_000L).coerceAtLeast(1L)
              "Sharing your live location (${mins}m remaining)"
            }
            else -> {
              val mins = ((otherLive!!.expiresAtMs - nowMs) / 60_000L).coerceAtLeast(1L)
              "$otherName is sharing live location (${mins}m left)"
            }
          }
        Text(
          text = statusText,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MidnightNavy,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val focusPoint = otherLive?.takeIf { isOtherActive }?.point ?: myLive?.takeIf { isMyActive }?.point
        if (focusPoint != null) {
          Text(
            text =
              focusPoint.address.ifBlank {
                String.format(Locale.US, "%.5f, %.5f", focusPoint.latitude, focusPoint.longitude)
              },
            style = MaterialTheme.typography.labelSmall,
            color = SlateGrey,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      val openPoint = otherLive?.takeIf { isOtherActive }?.point ?: myLive?.takeIf { isMyActive }?.point
      if (openPoint != null) {
        TextButton(
          onClick = {
            onOpenMaps(
              openPoint.latitude,
              openPoint.longitude,
              if (isOtherActive) "$otherName Live Location" else "My Live Location",
            )
          },
          modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
          Text("Map", color = OnlineGreen, fontWeight = FontWeight.SemiBold)
        }
      }
      if (isMyActive) {
        OutlinedButton(
          onClick = onStopSharing,
          shape = RoundedCornerShape(18.dp),
          border = BorderStroke(1.dp, ErrorRed),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
          modifier =
            Modifier.defaultMinSize(minHeight = 48.dp).testTag("live_location_banner_stop_button"),
        ) {
          Text("Stop", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
fun MediaBubbleContent(
  message: ChatMessage,
  attachment: ChatAttachment,
  isSentByMe: Boolean,
  textColor: Color,
  timeColor: Color,
  cachedFile: File?,
  downloadProgress: TransferProgress?,
  myLiveState: LiveLocationState?,
  otherLiveState: LiveLocationState?,
  onImageClick: () -> Unit,
  onVideoClick: () -> Unit,
  onDocumentOpen: () -> Unit,
  onDocumentSave: () -> Unit,
  onLocationOpenMaps: (Double, Double, String) -> Unit,
  onStopLiveLocation: () -> Unit,
) {
  val caption = message.decryptedText.orEmpty().trim()
  when (attachment.type) {
    ChatMessage.TYPE_IMAGE -> {
      ImageBubbleBody(
        messageId = message.messageId,
        attachment = attachment,
        cachedFile = cachedFile,
        downloadProgress = downloadProgress,
        isSentByMe = isSentByMe,
        timeColor = timeColor,
        onClick = onImageClick,
      )
      if (caption.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = caption, style = MaterialTheme.typography.bodyMedium, color = textColor)
      }
    }
    ChatMessage.TYPE_VIDEO -> {
      VideoBubbleBody(
        messageId = message.messageId,
        attachment = attachment,
        downloadProgress = downloadProgress,
        onClick = onVideoClick,
      )
      if (caption.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = caption, style = MaterialTheme.typography.bodyMedium, color = textColor)
      }
    }
    ChatMessage.TYPE_DOCUMENT -> {
      DocumentBubbleBody(
        messageId = message.messageId,
        attachment = attachment,
        isSentByMe = isSentByMe,
        textColor = textColor,
        timeColor = timeColor,
        cachedFile = cachedFile,
        downloadProgress = downloadProgress,
        onOpen = onDocumentOpen,
        onSave = onDocumentSave,
      )
      if (caption.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = caption, style = MaterialTheme.typography.bodyMedium, color = textColor)
      }
    }
    ChatMessage.TYPE_LOCATION -> {
      LocationBubbleBody(
        messageId = message.messageId,
        attachment = attachment,
        isSentByMe = isSentByMe,
        textColor = textColor,
        timeColor = timeColor,
        onOpenMaps = {
          onLocationOpenMaps(
            attachment.latitude,
            attachment.longitude,
            attachment.address.ifBlank { "Shared Location" },
          )
        },
      )
    }
    ChatMessage.TYPE_LIVE_LOCATION -> {
      LiveLocationBubbleBody(
        message = message,
        attachment = attachment,
        isSentByMe = isSentByMe,
        textColor = textColor,
        timeColor = timeColor,
        liveState = if (isSentByMe) myLiveState else otherLiveState,
        onOpenMaps = onLocationOpenMaps,
        onStopSharing = onStopLiveLocation,
      )
    }
    else -> {
      Text(
        text = message.displayContent,
        style = MaterialTheme.typography.bodyLarge,
        color = textColor,
      )
    }
  }
}

@Composable
private fun ImageBubbleBody(
  messageId: String,
  attachment: ChatAttachment,
  cachedFile: File?,
  downloadProgress: TransferProgress?,
  isSentByMe: Boolean,
  timeColor: Color,
  onClick: () -> Unit,
) {
  val bitmap = rememberAttachmentBitmap(cachedFile = cachedFile, thumbnailBase64 = attachment.thumbnailBase64)
  Box(
    modifier =
      Modifier.width(248.dp)
        .height(190.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(if (isSentByMe) MidnightNavy.copy(alpha = 0.25f) else SoftWhite)
        .clickable(onClick = onClick)
        .testTag("media_image_bubble_$messageId"),
    contentAlignment = Alignment.Center,
  ) {
    if (bitmap != null) {
      Image(
        bitmap = bitmap,
        contentDescription = attachment.fileName.ifBlank { "Encrypted photo" },
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
          imageVector = Icons.Outlined.PhotoLibrary,
          contentDescription = null,
          tint = timeColor,
          modifier = Modifier.size(34.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Tap to view photo",
          style = MaterialTheme.typography.labelSmall,
          color = timeColor,
        )
      }
    }

    if (downloadProgress != null) {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.65f),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          CircularProgressIndicator(
            progress = { downloadProgress.progress.coerceIn(0f, 1f) },
            modifier = Modifier.size(20.dp),
            color = PureWhite,
            strokeWidth = 2.5.dp,
          )
          Text(
            text = "${(downloadProgress.progress * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = PureWhite,
          )
        }
      }
    } else if (cachedFile == null && attachment.byteSize > 0L) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Black.copy(alpha = 0.62f),
        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Download,
            contentDescription = "Download photo",
            tint = PureWhite,
            modifier = Modifier.size(13.dp),
          )
          Text(
            text = ChatAttachment.formatByteSize(attachment.byteSize),
            style = MaterialTheme.typography.labelSmall,
            color = PureWhite,
          )
        }
      }
    }
  }
}

@Composable
private fun VideoBubbleBody(
  messageId: String,
  attachment: ChatAttachment,
  downloadProgress: TransferProgress?,
  onClick: () -> Unit,
) {
  val thumb = rememberAttachmentBitmap(cachedFile = null, thumbnailBase64 = attachment.thumbnailBase64)
  Box(
    modifier =
      Modifier.width(248.dp)
        .height(172.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(MidnightNavy)
        .clickable(onClick = onClick)
        .testTag("media_video_bubble_$messageId"),
    contentAlignment = Alignment.Center,
  ) {
    if (thumb != null) {
      Image(
        bitmap = thumb,
        contentDescription = attachment.fileName.ifBlank { "Encrypted video" },
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().alpha(0.86f),
      )
    }

    if (downloadProgress != null) {
      Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.7f)) {
        Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(
            progress = { downloadProgress.progress.coerceIn(0f, 1f) },
            modifier = Modifier.size(32.dp),
            color = PureWhite,
            strokeWidth = 3.dp,
          )
        }
      }
    } else {
      Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.62f),
        modifier = Modifier.size(52.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = "Play video",
            tint = PureWhite,
            modifier = Modifier.size(30.dp),
          )
        }
      }
    }

    Surface(
      shape = RoundedCornerShape(10.dp),
      color = Color.Black.copy(alpha = 0.65f),
      modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.Videocam,
          contentDescription = null,
          tint = PureWhite,
          modifier = Modifier.size(14.dp),
        )
        val durationPart =
          if (attachment.durationMs > 0L) formatVideoDuration(attachment.durationMs) else "Video"
        val sizePart =
          if (attachment.byteSize > 0L) " • ${ChatAttachment.formatByteSize(attachment.byteSize)}" else ""
        Text(
          text = "$durationPart$sizePart",
          style = MaterialTheme.typography.labelSmall,
          color = PureWhite,
        )
      }
    }
  }
}

@Composable
private fun DocumentBubbleBody(
  messageId: String,
  attachment: ChatAttachment,
  isSentByMe: Boolean,
  textColor: Color,
  timeColor: Color,
  cachedFile: File?,
  downloadProgress: TransferProgress?,
  onOpen: () -> Unit,
  onSave: () -> Unit,
) {
  val ext = attachment.fileName.substringAfterLast('.', "").uppercase(Locale.US).ifBlank { "FILE" }
  val badgeColor =
    when (ext) {
      "PDF" -> ErrorRed
      "DOC", "DOCX" -> ElectricBlue
      "XLS", "XLSX", "CSV" -> OnlineGreen
      "PPT", "PPTX" -> Color(0xFFD97706)
      "ZIP", "RAR", "7Z" -> Color(0xFF7C3AED)
      else -> SlateGrey
    }

  val cardBg = if (isSentByMe) PureWhite.copy(alpha = 0.14f) else SoftWhite
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = cardBg,
    modifier = Modifier.fillMaxWidth().testTag("media_document_bubble_$messageId"),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = badgeColor,
          modifier = Modifier.size(44.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            if (ext.length <= 4) {
              Text(
                text = ext,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = PureWhite,
              )
            } else {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                contentDescription = null,
                tint = PureWhite,
                modifier = Modifier.size(22.dp),
              )
            }
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = attachment.fileName.ifBlank { "Document" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${ChatAttachment.formatByteSize(attachment.byteSize)} • $ext",
            style = MaterialTheme.typography.labelSmall,
            color = timeColor,
          )
        }
      }

      if (downloadProgress != null) {
        LinearProgressIndicator(
          progress = { downloadProgress.progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
          color = if (isSentByMe) PureWhite else ElectricBlue,
          trackColor = if (isSentByMe) PureWhite.copy(alpha = 0.25f) else DividerGrey,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onOpen,
          enabled = downloadProgress == null,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, if (isSentByMe) PureWhite.copy(alpha = 0.45f) else DividerGrey),
          colors =
            ButtonDefaults.outlinedButtonColors(
              contentColor = if (isSentByMe) PureWhite else ElectricBlue
            ),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
          modifier =
            Modifier.weight(1f)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("doc_open_button_$messageId"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (cachedFile != null) "Open" else "Download",
            style = MaterialTheme.typography.labelMedium,
          )
        }
        OutlinedButton(
          onClick = onSave,
          enabled = downloadProgress == null,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, if (isSentByMe) PureWhite.copy(alpha = 0.45f) else DividerGrey),
          colors =
            ButtonDefaults.outlinedButtonColors(
              contentColor = if (isSentByMe) PureWhite else MidnightNavy
            ),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
          modifier =
            Modifier.weight(1f)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("doc_save_button_$messageId"),
        ) {
          Icon(imageVector = Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = "Save", style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}

@Composable
private fun LocationBubbleBody(
  messageId: String,
  attachment: ChatAttachment,
  isSentByMe: Boolean,
  textColor: Color,
  timeColor: Color,
  onOpenMaps: () -> Unit,
) {
  Column(
    modifier = Modifier.width(244.dp).testTag("media_location_bubble_$messageId"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    LocationMapCanvasCard(isLive = false, isActive = true)
    Text(
      text =
        attachment.address.ifBlank {
          String.format(Locale.US, "%.5f, %.5f", attachment.latitude, attachment.longitude)
        },
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = textColor,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text =
        buildString {
          append(String.format(Locale.US, "%.5f, %.5f", attachment.latitude, attachment.longitude))
          if (attachment.accuracyMeters > 0f) {
            append(" (±${attachment.accuracyMeters.roundToInt()}m)")
          }
        },
      style = MaterialTheme.typography.labelSmall,
      color = timeColor,
    )
    OutlinedButton(
      onClick = onOpenMaps,
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, if (isSentByMe) PureWhite.copy(alpha = 0.45f) else ElectricBlue),
      colors =
        ButtonDefaults.outlinedButtonColors(
          contentColor = if (isSentByMe) PureWhite else ElectricBlue
        ),
      modifier =
        Modifier.fillMaxWidth()
          .defaultMinSize(minHeight = 48.dp)
          .testTag("location_open_maps_$messageId"),
    ) {
      Icon(imageVector = Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(text = "Open in Maps", style = MaterialTheme.typography.labelMedium)
    }
  }
}

@Composable
private fun LiveLocationBubbleBody(
  message: ChatMessage,
  attachment: ChatAttachment,
  isSentByMe: Boolean,
  textColor: Color,
  timeColor: Color,
  liveState: LiveLocationState?,
  onOpenMaps: (Double, Double, String) -> Unit,
  onStopSharing: () -> Unit,
) {
  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(message.messageId, liveState) {
    while (true) {
      nowMs = System.currentTimeMillis()
      delay(10_000L)
    }
  }

  val msgCreatedAtMs = message.timestamp?.toDate()?.time ?: 0L
  val explicitlyStopped =
    liveState != null && !liveState.isActive && liveState.updatedAtMs >= msgCreatedAtMs
  val matchesLiveSession =
    liveState != null &&
      liveState.isActive &&
      (attachment.liveExpiresAtMs == 0L || abs(liveState.expiresAtMs - attachment.liveExpiresAtMs) < 120_000L)
  val effectiveExpiresAtMs =
    if (matchesLiveSession) liveState.expiresAtMs else attachment.liveExpiresAtMs
  val isCurrentlyActive = !explicitlyStopped && effectiveExpiresAtMs > nowMs

  val livePoint = if (matchesLiveSession) liveState.point else null
  val displayLat = livePoint?.latitude ?: attachment.latitude
  val displayLng = livePoint?.longitude ?: attachment.longitude
  val displayAddr = livePoint?.address?.takeIf { it.isNotBlank() } ?: attachment.address

  Column(
    modifier = Modifier.width(248.dp).testTag("media_live_location_bubble_${message.messageId}"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    LocationMapCanvasCard(isLive = true, isActive = isCurrentlyActive)

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color =
          if (isCurrentlyActive) OnlineGreen
          else if (isSentByMe) PureWhite.copy(alpha = 0.22f)
          else DividerGrey,
      ) {
        Text(
          text = if (isCurrentlyActive) "LIVE" else "ENDED",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = if (isCurrentlyActive || isSentByMe) PureWhite else SlateGrey,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
      }
      val statusLabel =
        if (isCurrentlyActive) {
          val remainingMins = ((effectiveExpiresAtMs - nowMs) / 60_000L).coerceAtLeast(1L)
          "${remainingMins}m remaining"
        } else {
          "Live location ended"
        }
      Text(
        text = statusLabel,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = textColor,
      )
    }

    Text(
      text =
        displayAddr.ifBlank {
          String.format(Locale.US, "%.5f, %.5f", displayLat, displayLng)
        },
      style = MaterialTheme.typography.bodyMedium,
      color = textColor,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    if (matchesLiveSession && isCurrentlyActive) {
      val secsAgo = ((nowMs - liveState.updatedAtMs) / 1000L).coerceAtLeast(0L)
      Text(
        text =
          if (secsAgo < 60L) "Updated ${secsAgo}s ago"
          else "Updated ${secsAgo / 60L}m ago",
        style = MaterialTheme.typography.labelSmall,
        color = timeColor,
      )
    }

    OutlinedButton(
      onClick = {
        onOpenMaps(displayLat, displayLng, displayAddr.ifBlank { "Live Location" })
      },
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, if (isSentByMe) PureWhite.copy(alpha = 0.45f) else ElectricBlue),
      colors =
        ButtonDefaults.outlinedButtonColors(
          contentColor = if (isSentByMe) PureWhite else ElectricBlue
        ),
      modifier =
        Modifier.fillMaxWidth()
          .defaultMinSize(minHeight = 48.dp)
          .testTag("live_location_open_maps_${message.messageId}"),
    ) {
      Icon(imageVector = Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(text = "Open in Maps", style = MaterialTheme.typography.labelMedium)
    }

    if (isSentByMe && isCurrentlyActive) {
      OutlinedButton(
        onClick = onStopSharing,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.7f)),
        colors =
          ButtonDefaults.outlinedButtonColors(
            containerColor = ErrorRed.copy(alpha = 0.85f),
            contentColor = PureWhite,
          ),
        modifier =
          Modifier.fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .testTag("live_location_stop_button_${message.messageId}"),
      ) {
        Icon(imageVector = Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = "Stop Sharing", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun LocationMapCanvasCard(
  isLive: Boolean,
  isActive: Boolean,
) {
  val accent = if (isLive && isActive) OnlineGreen else ElectricBlue
  Box(
    modifier =
      Modifier.fillMaxWidth()
        .height(104.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(Color(0xFFE0F2FE)),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val gridColor = Color(0xFFBAE6FD)
      val stepX = size.width / 6f
      val stepY = size.height / 4f
      for (i in 1..5) {
        drawLine(gridColor, Offset(stepX * i, 0f), Offset(stepX * i, size.height), strokeWidth = 2f)
      }
      for (j in 1..3) {
        drawLine(gridColor, Offset(0f, stepY * j), Offset(size.width, stepY * j), strokeWidth = 2f)
      }
      val center = Offset(size.width / 2f, size.height / 2f)
      drawCircle(
        color = accent.copy(alpha = 0.16f),
        radius = size.minDimension * 0.36f,
        center = center,
      )
      drawCircle(
        color = accent.copy(alpha = 0.38f),
        radius = size.minDimension * 0.22f,
        center = center,
        style = Stroke(width = 3f),
      )
      drawCircle(
        color = PureWhite,
        radius = 16f,
        center = center,
      )
      drawCircle(
        color = accent,
        radius = 11f,
        center = center,
      )
    }
  }
}

@Composable
private fun rememberAttachmentBitmap(
  cachedFile: File?,
  thumbnailBase64: String,
): ImageBitmap? {
  val decoded by
    produceState<ImageBitmap?>(initialValue = null, cachedFile?.absolutePath, thumbnailBase64) {
      value =
        withContext(Dispatchers.IO) {
          val fromFile =
            if (cachedFile != null && cachedFile.exists()) {
              runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(cachedFile.absolutePath, bounds)
                val maxDim = max(bounds.outWidth, bounds.outHeight)
                var sample = 1
                while (maxDim / sample > 800) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(cachedFile.absolutePath, opts)?.asImageBitmap()
              }.getOrNull()
            } else {
              null
            }
          fromFile
            ?: if (thumbnailBase64.isNotBlank()) {
              runCatching {
                val raw = Base64.decode(thumbnailBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
              }.getOrNull()
            } else {
              null
            }
        }
    }
  return decoded
}

fun formatVideoDuration(durationMs: Long): String {
  val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.US, "%d:%02d", minutes, seconds)
  }
}
