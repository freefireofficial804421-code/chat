package com.example.domain.model

data class ChatAttachment(
  val type: String,
  val mediaId: String = "",
  val fileName: String = "",
  val mimeType: String = "",
  val byteSize: Long = 0L,
  val chunkCount: Int = 0,
  val mediaKeyBase64: String = "",
  val sha256: String = "",
  val width: Int = 0,
  val height: Int = 0,
  val durationMs: Long = 0L,
  val thumbnailBase64: String = "",
  val latitude: Double = 0.0,
  val longitude: Double = 0.0,
  val accuracyMeters: Float = 0f,
  val address: String = "",
  val liveDurationMinutes: Int = 0,
  val liveExpiresAtMs: Long = 0L,
) {
  fun summaryPreviewText(): String =
    when (type) {
      ChatMessage.TYPE_IMAGE -> "📷 Photo"
      ChatMessage.TYPE_VIDEO -> "🎥 Video"
      ChatMessage.TYPE_DOCUMENT -> "📄 ${fileName.ifBlank { "Document" }}"
      ChatMessage.TYPE_LOCATION -> "📍 ${address.ifBlank { "Current location" }}"
      ChatMessage.TYPE_LIVE_LOCATION -> "📡 Live location (${formatDurationMinutes(liveDurationMinutes)})"
      else -> "Attachment"
    }

  val isMediaFile: Boolean
    get() = type == ChatMessage.TYPE_IMAGE || type == ChatMessage.TYPE_VIDEO || type == ChatMessage.TYPE_DOCUMENT

  companion object {
    fun formatDurationMinutes(minutes: Int): String =
      when {
        minutes <= 0 -> "Live"
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0 -> "${minutes / 60}h"
        else -> "${minutes / 60}h ${minutes % 60}m"
      }

    fun formatByteSize(bytes: Long): String {
      if (bytes <= 0L) return "0 B"
      if (bytes < 1024L) return "$bytes B"
      val kb = bytes / 1024.0
      if (kb < 1024.0) return String.format(java.util.Locale.US, "%.0f KB", kb)
      val mb = kb / 1024.0
      return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
  }
}

data class LiveLocationPoint(
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Float = 0f,
  val updatedAtMs: Long = System.currentTimeMillis(),
  val address: String = "",
)

data class LiveLocationState(
  val uid: String,
  val isActive: Boolean,
  val expiresAtMs: Long,
  val updatedAtMs: Long,
  val point: LiveLocationPoint? = null,
)

data class EncryptedMediaChunk(
  val ciphertextBase64: String,
  val ivBase64: String,
)

data class OutgoingAttachmentRequest(
  val messageType: String,
  val fileName: String = "",
  val mimeType: String = "",
  val bytes: ByteArray = ByteArray(0),
  val width: Int = 0,
  val height: Int = 0,
  val durationMs: Long = 0L,
  val thumbnailBase64: String = "",
  val caption: String = "",
  val locationPoint: LiveLocationPoint? = null,
  val liveDurationMinutes: Int = 0,
  val liveExpiresAtMs: Long = 0L,
)

data class TransferProgress(
  val id: String,
  val label: String,
  val progress: Float,
  val isUpload: Boolean,
  val error: String? = null,
)
