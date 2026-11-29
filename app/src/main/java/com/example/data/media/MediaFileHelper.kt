package com.example.data.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.domain.model.ChatAttachment
import com.example.domain.model.ChatMessage
import com.example.domain.model.OutgoingAttachmentRequest
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object MediaFileHelper {
  const val MAX_ATTACHMENT_BYTES = 12L * 1024L * 1024L
  private const val MAX_IMAGE_DIMENSION = 1600
  private const val THUMBNAIL_MAX_PX = 96

  fun isVideoUri(context: Context, uri: Uri): Boolean {
    val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
    if (mime.startsWith("video/")) return true
    val path = uri.toString().lowercase()
    return path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".mkv") || path.endsWith(".webm")
  }

  fun createTempCameraImageUri(context: Context): Pair<Uri, File> {
    val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
    val imageFile = File(cameraDir, "wowo_cam_${UUID.randomUUID()}.jpg")
    val uri =
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        imageFile,
      )
    return uri to imageFile
  }

  suspend fun prepareImage(
    context: Context,
    uri: Uri,
    caption: String = "",
  ): Result<OutgoingAttachmentRequest> =
    withContext(Dispatchers.IO) {
      var decoded: Bitmap? = null
      var scaled: Bitmap? = null
      var thumbBitmap: Bitmap? = null
      try {
        decoded =
          decodeBitmapBounded(context, uri, MAX_IMAGE_DIMENSION)
            ?: return@withContext Result.failure(
              IllegalStateException("Could not decode the selected photo.")
            )
        val longest = max(decoded.width, decoded.height).coerceAtLeast(1)
        scaled =
          if (longest > MAX_IMAGE_DIMENSION) {
            val ratio = MAX_IMAGE_DIMENSION.toFloat() / longest.toFloat()
            Bitmap.createScaledBitmap(
              decoded,
              (decoded.width * ratio).toInt().coerceAtLeast(1),
              (decoded.height * ratio).toInt().coerceAtLeast(1),
              true,
            )
          } else {
            decoded
          }

        val fullStream = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 84, fullStream)
        var jpegBytes = fullStream.toByteArray()
        if (jpegBytes.size > 3 * 1024 * 1024) {
          val tighter = ByteArrayOutputStream()
          scaled.compress(Bitmap.CompressFormat.JPEG, 70, tighter)
          jpegBytes = tighter.toByteArray()
        }
        if (jpegBytes.size > MAX_ATTACHMENT_BYTES) {
          return@withContext Result.failure(
            IllegalStateException("Photo is too large to send (max 12 MB).")
          )
        }

        val thumbRatio = THUMBNAIL_MAX_PX.toFloat() / max(scaled.width, scaled.height).coerceAtLeast(1)
        val thumbW = (scaled.width * thumbRatio).toInt().coerceAtLeast(1)
        val thumbH = (scaled.height * thumbRatio).toInt().coerceAtLeast(1)
        thumbBitmap = Bitmap.createScaledBitmap(scaled, thumbW, thumbH, true)
        val thumbB64 = bitmapToJpegBase64(thumbBitmap, quality = 52)

        val originalName = queryDisplayName(context, uri).ifBlank { "photo_${System.currentTimeMillis()}.jpg" }
        val fileName =
          if (originalName.contains('.')) originalName.substringBeforeLast('.') + ".jpg"
          else "$originalName.jpg"

        Result.success(
          OutgoingAttachmentRequest(
            messageType = ChatMessage.TYPE_IMAGE,
            fileName = fileName,
            mimeType = "image/jpeg",
            bytes = jpegBytes,
            width = scaled.width,
            height = scaled.height,
            thumbnailBase64 = thumbB64,
            caption = caption.trim(),
          )
        )
      } catch (e: Exception) {
        Result.failure(
          IllegalStateException(e.localizedMessage ?: "Failed to process selected photo.")
        )
      } finally {
        if (thumbBitmap != null && thumbBitmap !== scaled && thumbBitmap !== decoded) {
          thumbBitmap.recycle()
        }
        if (scaled != null && scaled !== decoded) {
          scaled.recycle()
        }
        decoded?.recycle()
      }
    }

  suspend fun prepareVideo(
    context: Context,
    uri: Uri,
    caption: String = "",
  ): Result<OutgoingAttachmentRequest> =
    withContext(Dispatchers.IO) {
      val retriever = MediaMetadataRetriever()
      var frame: Bitmap? = null
      var thumb: Bitmap? = null
      try {
        val (displayName, reportedSize) = queryNameAndSize(context, uri)
        if (reportedSize > MAX_ATTACHMENT_BYTES) {
          return@withContext Result.failure(
            IllegalStateException(
              "Video (${ChatAttachment.formatByteSize(reportedSize)}) exceeds the 12 MB encrypted upload limit."
            )
          )
        }

        val bytes =
          context.contentResolver.openInputStream(uri)?.use { stream ->
            readBoundedBytes(stream, MAX_ATTACHMENT_BYTES)
          }
            ?: return@withContext Result.failure(
              IllegalStateException("Could not read the selected video.")
            )

        if (bytes.size > MAX_ATTACHMENT_BYTES) {
          return@withContext Result.failure(
            IllegalStateException("Video exceeds the 12 MB encrypted upload limit.")
          )
        }

        var durationMs = 0L
        var width = 0
        var height = 0
        var thumbB64 = ""
        try {
          retriever.setDataSource(context, uri)
          durationMs =
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
              ?: 0L
          width =
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
              ?: 0
          height =
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
              ?: 0
          frame = retriever.getFrameAtTime(0L)
          if (frame != null) {
            val ratio = THUMBNAIL_MAX_PX.toFloat() / max(frame.width, frame.height).coerceAtLeast(1)
            thumb =
              Bitmap.createScaledBitmap(
                frame,
                (frame.width * ratio).toInt().coerceAtLeast(1),
                (frame.height * ratio).toInt().coerceAtLeast(1),
                true,
              )
            thumbB64 = bitmapToJpegBase64(thumb, quality = 55)
          }
        } catch (_: Exception) {
          // Best-effort metadata extraction; video bytes still upload cleanly
        }

        val mimeType = context.contentResolver.getType(uri).orEmpty().ifBlank { "video/mp4" }
        val safeName = displayName.ifBlank { "video_${System.currentTimeMillis()}.mp4" }
        Result.success(
          OutgoingAttachmentRequest(
            messageType = ChatMessage.TYPE_VIDEO,
            fileName = safeName,
            mimeType = mimeType,
            bytes = bytes,
            width = width,
            height = height,
            durationMs = durationMs,
            thumbnailBase64 = thumbB64,
            caption = caption.trim(),
          )
        )
      } catch (e: TooLargeException) {
        Result.failure(IllegalStateException("Video exceeds the 12 MB encrypted upload limit."))
      } catch (e: Exception) {
        Result.failure(
          IllegalStateException(e.localizedMessage ?: "Failed to prepare video for sending.")
        )
      } finally {
        if (thumb != null && thumb !== frame) thumb.recycle()
        frame?.recycle()
        try {
          retriever.release()
        } catch (_: Exception) {
        }
      }
    }

  suspend fun prepareDocument(
    context: Context,
    uri: Uri,
    caption: String = "",
  ): Result<OutgoingAttachmentRequest> =
    withContext(Dispatchers.IO) {
      try {
        val (displayName, reportedSize) = queryNameAndSize(context, uri)
        if (reportedSize > MAX_ATTACHMENT_BYTES) {
          return@withContext Result.failure(
            IllegalStateException(
              "File (${ChatAttachment.formatByteSize(reportedSize)}) exceeds the 12 MB encrypted limit."
            )
          )
        }

        val bytes =
          context.contentResolver.openInputStream(uri)?.use { stream ->
            readBoundedBytes(stream, MAX_ATTACHMENT_BYTES)
          }
            ?: return@withContext Result.failure(
              IllegalStateException("Unable to read the selected document.")
            )
        if (bytes.isEmpty()) {
          return@withContext Result.failure(IllegalStateException("Selected document is empty."))
        }

        val rawMime = context.contentResolver.getType(uri).orEmpty()
        val extFromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(rawMime).orEmpty()
        val fileName =
          when {
            displayName.isNotBlank() && displayName.contains('.') -> displayName
            displayName.isNotBlank() && extFromMime.isNotBlank() -> "$displayName.$extFromMime"
            displayName.isNotBlank() -> displayName
            extFromMime.isNotBlank() -> "document_${System.currentTimeMillis()}.$extFromMime"
            else -> "document_${System.currentTimeMillis()}.bin"
          }
        val inferredMime =
          rawMime.ifBlank {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
          }

        Result.success(
          OutgoingAttachmentRequest(
            messageType = ChatMessage.TYPE_DOCUMENT,
            fileName = fileName,
            mimeType = inferredMime,
            bytes = bytes,
            caption = caption.trim(),
          )
        )
      } catch (e: TooLargeException) {
        Result.failure(IllegalStateException("File exceeds the 12 MB encrypted limit."))
      } catch (e: Exception) {
        Result.failure(
          IllegalStateException(e.localizedMessage ?: "Failed to read the selected document.")
        )
      }
    }

  fun getCachedMediaFile(context: Context, messageId: String, attachment: ChatAttachment): File? {
    val file = mediaCacheFile(context, messageId, attachment)
    return if (file.exists() && file.length() > 0L) file else null
  }

  fun writeCachedMediaFile(
    context: Context,
    messageId: String,
    attachment: ChatAttachment,
    bytes: ByteArray,
  ): File {
    val target = mediaCacheFile(context, messageId, attachment)
    target.parentFile?.mkdirs()
    FileOutputStream(target).use { it.write(bytes) }
    return target
  }

  private fun mediaCacheFile(context: Context, messageId: String, attachment: ChatAttachment): File {
    val dir = File(context.cacheDir, "wowo_media")
    val safeName =
      attachment.fileName
        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        .ifBlank { defaultFileName(attachment) }
    val safeId = messageId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { attachment.mediaId }
    return File(dir, "${safeId}_$safeName")
  }

  suspend fun saveToDeviceStorage(
    context: Context,
    attachment: ChatAttachment,
    bytes: ByteArray,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val fileName =
          attachment.fileName.ifBlank { defaultFileName(attachment) }
        val mime = attachment.mimeType.ifBlank { defaultMimeType(attachment) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val (collection, relativePath) =
            when (attachment.type) {
              ChatMessage.TYPE_IMAGE ->
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI to
                  "${Environment.DIRECTORY_PICTURES}/WOWO Chat"
              ChatMessage.TYPE_VIDEO ->
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI to
                  "${Environment.DIRECTORY_MOVIES}/WOWO Chat"
              else ->
                MediaStore.Downloads.EXTERNAL_CONTENT_URI to
                  "${Environment.DIRECTORY_DOWNLOADS}/WOWO Chat"
            }

          val values =
            ContentValues().apply {
              put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
              put(MediaStore.MediaColumns.MIME_TYPE, mime)
              put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
              put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
          val resolver = context.contentResolver
          val itemUri =
            resolver.insert(collection, values)
              ?: throw IllegalStateException("Could not create destination file in MediaStore.")
          resolver.openOutputStream(itemUri)?.use { out -> out.write(bytes) }
            ?: throw IllegalStateException("Could not write file to device storage.")
          values.clear()
          values.put(MediaStore.MediaColumns.IS_PENDING, 0)
          resolver.update(itemUri, values, null, null)
          when (attachment.type) {
            ChatMessage.TYPE_IMAGE -> "Saved to Pictures/WOWO Chat"
            ChatMessage.TYPE_VIDEO -> "Saved to Movies/WOWO Chat"
            else -> "Saved to Downloads/WOWO Chat"
          }
        } else {
          val downloadsDir =
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
              ?: File(context.filesDir, "Download")
          downloadsDir.mkdirs()
          val outFile = File(downloadsDir, fileName)
          FileOutputStream(outFile).use { it.write(bytes) }
          "Saved as ${outFile.name}"
        }
      }
    }

  fun openFileExternally(context: Context, file: File, mimeType: String): Result<Unit> =
    runCatching {
      val contentUri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(contentUri, mimeType.ifBlank { "*/*" })
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      val chooser =
        Intent.createChooser(intent, "Open ${file.name}").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(chooser)
    }

  private fun defaultFileName(attachment: ChatAttachment): String =
    when (attachment.type) {
      ChatMessage.TYPE_IMAGE -> "wowo_photo_${System.currentTimeMillis()}.jpg"
      ChatMessage.TYPE_VIDEO -> "wowo_video_${System.currentTimeMillis()}.mp4"
      else -> "wowo_file_${System.currentTimeMillis()}"
    }

  private fun defaultMimeType(attachment: ChatAttachment): String =
    when (attachment.type) {
      ChatMessage.TYPE_IMAGE -> "image/jpeg"
      ChatMessage.TYPE_VIDEO -> "video/mp4"
      else -> "application/octet-stream"
    }

  private fun bitmapToJpegBase64(bitmap: Bitmap, quality: Int): String {
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
  }

  private fun decodeBitmapBounded(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val source = ImageDecoder.createSource(context.contentResolver, uri)
      return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val longest = max(info.size.width, info.size.height).coerceAtLeast(1)
        if (longest > maxDim) {
          val ratio = maxDim.toFloat() / longest.toFloat()
          decoder.setTargetSize(
            (info.size.width * ratio).toInt().coerceAtLeast(1),
            (info.size.height * ratio).toInt().coerceAtLeast(1),
          )
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
      sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
      BitmapFactory.decodeStream(it, null, opts)
    }
  }

  private fun queryDisplayName(context: Context, uri: Uri): String =
    queryNameAndSize(context, uri).first

  private fun queryNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
    var name = ""
    var size = -1L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (nameIdx >= 0) name = cursor.getString(nameIdx).orEmpty()
        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
      }
    }
    return name to size
  }

  private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Long): ByteArray {
    val buffer = ByteArrayOutputStream()
    val chunk = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
      val read = stream.read(chunk)
      if (read <= 0) break
      total += read
      if (total > maxBytes) {
        throw TooLargeException()
      }
      buffer.write(chunk, 0, read)
    }
    return buffer.toByteArray()
  }

  private class TooLargeException : RuntimeException()
}
