package com.example.ui.screens.chat

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.model.ChatMessage
import com.example.domain.model.LiveLocationPoint
import com.example.domain.model.TransferProgress
import com.example.domain.model.UiState
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun PhotoViewerDialog(
  message: ChatMessage,
  cachedFile: File?,
  downloadProgress: TransferProgress?,
  onDismiss: () -> Unit,
  onSaveToGallery: () -> Unit,
) {
  val attachment = message.attachment
  val fullBitmap by
    produceState<ImageBitmap?>(initialValue = null, cachedFile?.absolutePath) {
      value =
        withContext(Dispatchers.IO) {
          if (cachedFile != null && cachedFile.exists()) {
            runCatching {
              val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
              BitmapFactory.decodeFile(cachedFile.absolutePath, bounds)
              val longest = max(bounds.outWidth, bounds.outHeight)
              var sample = 1
              while (longest / sample > 2048) sample *= 2
              val opts = BitmapFactory.Options().apply { inSampleSize = sample }
              BitmapFactory.decodeFile(cachedFile.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
          } else {
            null
          }
        }
    }

  var scale by remember { mutableFloatStateOf(1f) }
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black)
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
              val updatedScale = (scale * zoom).coerceIn(1f, 4f)
              scale = updatedScale
              if (updatedScale > 1f) {
                offsetX += pan.x
                offsetY += pan.y
              } else {
                offsetX = 0f
                offsetY = 0f
              }
            }
          }
          .testTag("photo_viewer_dialog"),
    ) {
      if (fullBitmap != null) {
        Image(
          bitmap = fullBitmap!!,
          contentDescription = attachment?.fileName ?: "Photo preview",
          contentScale = ContentScale.Fit,
          modifier =
            Modifier.fillMaxSize()
              .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offsetX,
                translationY = offsetY,
              ),
        )
      } else {
        Column(
          modifier = Modifier.align(Alignment.Center),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (downloadProgress != null) {
            CircularProgressIndicator(
              progress = { downloadProgress.progress.coerceIn(0f, 1f) },
              color = PureWhite,
            )
          } else {
            CircularProgressIndicator(color = PureWhite)
          }
          Text(
            text =
              if (downloadProgress != null) {
                "Decrypting photo (${(downloadProgress.progress * 100).roundToInt()}%)…"
              } else {
                "Loading photo…"
              },
            style = MaterialTheme.typography.bodyMedium,
            color = PureWhite,
          )
        }
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .align(Alignment.TopCenter)
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(48.dp).testTag("photo_viewer_close_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Close photo viewer",
            tint = PureWhite,
          )
        }
        Text(
          text = attachment?.fileName?.ifBlank { "Photo" } ?: "Photo",
          style = MaterialTheme.typography.titleMedium,
          color = PureWhite,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        IconButton(
          onClick = onSaveToGallery,
          enabled = cachedFile != null,
          modifier = Modifier.size(48.dp).testTag("photo_viewer_save_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Download,
            contentDescription = "Save to gallery",
            tint = if (cachedFile != null) PureWhite else PureWhite.copy(alpha = 0.4f),
          )
        }
      }

      val caption = message.decryptedText.orEmpty().trim()
      if (caption.isNotEmpty()) {
        Surface(
          color = Color.Black.copy(alpha = 0.6f),
          modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
        ) {
          Text(
            text = caption,
            style = MaterialTheme.typography.bodyMedium,
            color = PureWhite,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
          )
        }
      }
    }
  }
}

@Composable
fun VideoPlayerDialog(
  message: ChatMessage,
  videoFile: File,
  onDismiss: () -> Unit,
  onSaveToMovies: () -> Unit,
) {
  var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
  var isPlaying by remember { mutableStateOf(false) }
  var durationMs by remember { mutableIntStateOf(0) }
  var positionMs by remember { mutableIntStateOf(0) }

  LaunchedEffect(videoViewRef, isPlaying) {
    while (isPlaying) {
      val vv = videoViewRef
      if (vv != null) {
        runCatching {
          positionMs = vv.currentPosition.coerceAtLeast(0)
          if (vv.duration > 0) durationMs = vv.duration
        }
      }
      delay(250L)
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      runCatching { videoViewRef?.stopPlayback() }
      videoViewRef = null
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black)
          .testTag("video_player_dialog"),
    ) {
      AndroidView(
        factory = { ctx ->
          VideoView(ctx).apply {
            setVideoURI(Uri.fromFile(videoFile))
            setOnPreparedListener { mp ->
              durationMs = mp.duration.coerceAtLeast(0)
              start()
              isPlaying = true
            }
            setOnCompletionListener {
              isPlaying = false
              positionMs = durationMs
            }
            videoViewRef = this
          }
        },
        modifier = Modifier.fillMaxSize().align(Alignment.Center),
      )

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .align(Alignment.TopCenter)
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(48.dp).testTag("video_player_close_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Close video player",
            tint = PureWhite,
          )
        }
        Text(
          text = message.attachment?.fileName?.ifBlank { "Video" } ?: "Video",
          style = MaterialTheme.typography.titleMedium,
          color = PureWhite,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        IconButton(
          onClick = onSaveToMovies,
          modifier = Modifier.size(48.dp).testTag("video_player_save_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Download,
            contentDescription = "Save video to Movies",
            tint = PureWhite,
          )
        }
      }

      Surface(
        color = Color.Black.copy(alpha = 0.68f),
        modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
      ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
          val caption = message.decryptedText.orEmpty().trim()
          if (caption.isNotEmpty()) {
            Text(
              text = caption,
              style = MaterialTheme.typography.bodyMedium,
              color = PureWhite,
              modifier = Modifier.padding(bottom = 6.dp),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            IconButton(
              onClick = {
                val vv = videoViewRef ?: return@IconButton
                if (vv.isPlaying) {
                  vv.pause()
                  isPlaying = false
                } else {
                  if (positionMs >= durationMs && durationMs > 0) {
                    vv.seekTo(0)
                  }
                  vv.start()
                  isPlaying = true
                }
              },
              modifier = Modifier.size(48.dp).testTag("video_player_play_pause_button"),
            ) {
              Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = PureWhite,
              )
            }
            Text(
              text = formatVideoDuration(positionMs.toLong()),
              style = MaterialTheme.typography.labelSmall,
              color = PureWhite,
            )
            Slider(
              value =
                if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                else 0f,
              onValueChange = { fraction ->
                if (durationMs > 0) {
                  val target = (fraction * durationMs).toInt()
                  positionMs = target
                  videoViewRef?.seekTo(target)
                }
              },
              colors =
                SliderDefaults.colors(
                  thumbColor = ElectricBlue,
                  activeTrackColor = ElectricBlue,
                  inactiveTrackColor = PureWhite.copy(alpha = 0.35f),
                ),
              modifier = Modifier.weight(1f),
            )
            Text(
              text = formatVideoDuration(durationMs.toLong()),
              style = MaterialTheme.typography.labelSmall,
              color = PureWhite,
            )
          }
        }
      }
    }
  }
}

@Composable
fun CameraCaptionDialog(
  previewFile: File,
  onDismiss: () -> Unit,
  onSend: (String) -> Unit,
) {
  var caption by remember { mutableStateOf("") }
  val previewBitmap by
    produceState<ImageBitmap?>(initialValue = null, previewFile.absolutePath) {
      value =
        withContext(Dispatchers.IO) {
          runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(previewFile.absolutePath, bounds)
            val longest = max(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (longest / sample > 1200) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(previewFile.absolutePath, opts)?.asImageBitmap()
          }.getOrNull()
        }
    }

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = PureWhite,
      modifier = Modifier.fillMaxWidth().testTag("camera_caption_dialog"),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Send Camera Photo",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = MidnightNavy,
        )
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(220.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(SoftWhite),
          contentAlignment = Alignment.Center,
        ) {
          if (previewBitmap != null) {
            Image(
              bitmap = previewBitmap!!,
              contentDescription = "Captured photo preview",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            CircularProgressIndicator(color = ElectricBlue)
          }
        }
        OutlinedTextField(
          value = caption,
          onValueChange = { caption = it },
          label = { Text("Add a caption (optional)") },
          maxLines = 3,
          shape = RoundedCornerShape(12.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = ElectricBlue,
              unfocusedBorderColor = DividerGrey,
              focusedTextColor = MidnightNavy,
              unfocusedTextColor = MidnightNavy,
            ),
          modifier = Modifier.fillMaxWidth().testTag("camera_caption_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(
            onClick = onDismiss,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("camera_preview_cancel_button"),
          ) {
            Text("Cancel", color = SlateGrey)
          }
          Spacer(modifier = Modifier.width(8.dp))
          Button(
            onClick = { onSend(caption) },
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("camera_preview_send_button"),
          ) {
            Text("Send Photo")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationPickerSheet(
  locationState: UiState<LiveLocationPoint>?,
  onDismiss: () -> Unit,
  onRefreshLocation: () -> Unit,
  onSendCurrentLocation: (LiveLocationPoint) -> Unit,
  onShareLiveLocation: (LiveLocationPoint, Int) -> Unit,
) {
  var selectedDurationMinutes by remember { mutableIntStateOf(60) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = PureWhite,
    modifier = Modifier.testTag("location_picker_sheet"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Share Location",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = MidnightNavy,
        )
        IconButton(
          onClick = onRefreshLocation,
          modifier = Modifier.size(48.dp).testTag("location_refresh_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Refresh,
            contentDescription = "Refresh GPS location",
            tint = ElectricBlue,
          )
        }
      }

      when (locationState) {
        null,
        is UiState.Loading -> {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = SoftWhite,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(22.dp), color = ElectricBlue, strokeWidth = 2.5.dp)
              Text(
                text = "Getting your current GPS location…",
                style = MaterialTheme.typography.bodyMedium,
                color = MidnightNavy,
              )
            }
          }
        }
        is UiState.Error -> {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFFFEF2F2),
            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = locationState.message,
                style = MaterialTheme.typography.bodyMedium,
                color = ErrorRed,
              )
              OutlinedButton(
                onClick = onRefreshLocation,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
              ) {
                Text("Try Again")
              }
            }
          }
        }
        is UiState.Success -> {
          val point = locationState.data
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = SoftWhite,
            border = BorderStroke(1.dp, DividerGrey),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Box(
                modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0xFFDCFCE7)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Outlined.MyLocation,
                  contentDescription = null,
                  tint = OnlineGreen,
                )
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = point.address.ifBlank { "GPS Position Ready" },
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MidnightNavy,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text =
                    String.format(
                      Locale.US,
                      "%.5f, %.5f (±%.0fm)",
                      point.latitude,
                      point.longitude,
                      point.accuracyMeters,
                    ),
                  style = MaterialTheme.typography.labelSmall,
                  color = SlateGrey,
                )
              }
            }
          }

          Button(
            onClick = { onSendCurrentLocation(point) },
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier =
              Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("send_current_location_button"),
          ) {
            Icon(imageVector = Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Send Current Location", style = MaterialTheme.typography.labelLarge)
          }

          HorizontalDivider(color = DividerGrey)

          Text(
            text = "Share Real-Time Live Location",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MidnightNavy,
          )
          Text(
            text = "Encrypted location updates stop automatically after the selected duration or whenever you tap Stop.",
            style = MaterialTheme.typography.bodySmall,
            color = SlateGrey,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(15 to "15 min", 60 to "1 hour", 480 to "8 hours").forEach { (mins, label) ->
              val selected = selectedDurationMinutes == mins
              FilterChip(
                selected = selected,
                onClick = { selectedDurationMinutes = mins },
                label = { Text(label) },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFDCFCE7),
                    selectedLabelColor = OnlineGreen,
                  ),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("live_duration_$mins"),
              )
            }
          }

          OutlinedButton(
            onClick = { onShareLiveLocation(point, selectedDurationMinutes) },
            border = BorderStroke(1.dp, OnlineGreen),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = OnlineGreen),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier =
              Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("send_live_location_button"),
          ) {
            Icon(imageVector = Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Share Live Location", style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}
