package com.example.ui.components

import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueLight
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OceanBlue
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun WowoBrandLogo(
  size: Dp = 56.dp,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.size(size),
    shape = RoundedCornerShape(size * 0.28f),
    color = MidnightNavy,
    shadowElevation = 4.dp,
  ) {
    Image(
      painter = painterResource(id = R.drawable.wowo_chat_icon),
      contentDescription = "WOWO Chat logo",
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize(),
    )
  }
}

@Composable
fun UserAvatar(
  name: String,
  photoUrl: String,
  size: Dp = 46.dp,
  modifier: Modifier = Modifier,
) {
  val initials =
    name
      .trim()
      .split(Regex("\\s+"))
      .filter { it.isNotEmpty() }
      .take(2)
      .joinToString("") { it.first().uppercase() }
      .ifEmpty { "W" }

  val imageModel: Any? =
    remember(photoUrl) {
      val trimmed = photoUrl.trim()
      when {
        trimmed.isEmpty() -> null
        trimmed.startsWith("data:image/", ignoreCase = true) -> {
          val marker = "base64,"
          val idx = trimmed.indexOf(marker, ignoreCase = true)
          if (idx >= 0) {
            try {
              Base64.decode(trimmed.substring(idx + marker.length), Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
              null
            }
          } else {
            null
          }
        }
        else -> trimmed
      }
    }

  Box(
    modifier =
      modifier
        .size(size)
        .clip(CircleShape)
        .background(ElectricBlueLight)
        .border(1.dp, DividerGrey, CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = initials,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = OceanBlue,
      maxLines = 1,
    )
    if (imageModel != null) {
      AsyncImage(
        model = imageModel,
        contentDescription = "$name avatar",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().clip(CircleShape),
      )
    }
  }
}

@Composable
fun SearchBarField(
  query: String,
  onQueryChange: (String) -> Unit,
  placeholder: String,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  OutlinedTextField(
    value = query,
    onValueChange = onQueryChange,
    modifier = modifier.fillMaxWidth().testTag(testTag),
    placeholder = {
      Text(
        text = placeholder,
        style = MaterialTheme.typography.bodyMedium,
        color = SlateGrey,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    },
    leadingIcon = {
      Icon(
        imageVector = Icons.Outlined.Search,
        contentDescription = "Search",
        tint = SlateGrey,
      )
    },
    trailingIcon = {
      if (query.isNotEmpty()) {
        IconButton(onClick = { onQueryChange("") }) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Clear search",
            tint = SlateGrey,
          )
        }
      }
    },
    singleLine = true,
    shape = RoundedCornerShape(16.dp),
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedContainerColor = PureWhite,
        unfocusedContainerColor = PureWhite,
        focusedBorderColor = ElectricBlue,
        unfocusedBorderColor = DividerGrey,
        focusedTextColor = MidnightNavy,
        unfocusedTextColor = MidnightNavy,
      ),
  )
}

@Composable
fun LoadingStateView(
  message: String = "Loading…",
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxSize().padding(24.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    CircularProgressIndicator(color = ElectricBlue)
    Spacer(modifier = Modifier.height(14.dp))
    Text(
      text = message,
      style = MaterialTheme.typography.bodyMedium,
      color = SlateGrey,
    )
  }
}

@Composable
fun EmptyStateView(
  icon: ImageVector,
  title: String,
  subtitle: String,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      modifier = Modifier.size(72.dp),
      shape = CircleShape,
      color = ElectricBlueLight,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = ElectricBlue,
          modifier = Modifier.size(34.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      color = MidnightNavy,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodyMedium,
      color = SlateGrey,
      textAlign = TextAlign.Center,
    )
    if (actionLabel != null && onAction != null) {
      Spacer(modifier = Modifier.height(20.dp))
      Button(
        onClick = onAction,
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(text = actionLabel)
      }
    }
  }
}

@Composable
fun ErrorStateView(
  message: String,
  onRetry: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(
      imageVector = Icons.Outlined.ErrorOutline,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.error,
      modifier = Modifier.size(44.dp),
    )
    Spacer(modifier = Modifier.height(12.dp))
    Text(
      text = "Something went wrong",
      style = MaterialTheme.typography.titleMedium,
      color = MidnightNavy,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = message,
      style = MaterialTheme.typography.bodyMedium,
      color = SlateGrey,
      textAlign = TextAlign.Center,
    )
    if (onRetry != null) {
      Spacer(modifier = Modifier.height(16.dp))
      Button(
        onClick = onRetry,
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
      ) {
        Text("Retry")
      }
    }
  }
}

@Composable
fun InfoBanner(
  text: String,
  isError: Boolean,
  modifier: Modifier = Modifier,
) {
  val bg = if (isError) MaterialTheme.colorScheme.errorContainer else ElectricBlueLight
  val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else OceanBlue
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = bg,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isError) {
        Icon(
          imageVector = Icons.Outlined.ErrorOutline,
          contentDescription = null,
          tint = fg,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
      }
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = fg,
      )
    }
  }
}

object TimestampFormatter {
  private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
  private val dateFormat = SimpleDateFormat("MMM d", Locale.getDefault())

  fun formatChatListTime(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return ""
    val nowCal = Calendar.getInstance()
    val msgCal = Calendar.getInstance().apply { time = date }
    return if (
      nowCal.get(Calendar.YEAR) == msgCal.get(Calendar.YEAR) &&
        nowCal.get(Calendar.DAY_OF_YEAR) == msgCal.get(Calendar.DAY_OF_YEAR)
    ) {
      timeFormat.format(date)
    } else {
      dateFormat.format(date)
    }
  }

  fun formatMessageTime(timestamp: Timestamp?): String {
    val date: Date = timestamp?.toDate() ?: return "Sending…"
    return timeFormat.format(date)
  }
}
