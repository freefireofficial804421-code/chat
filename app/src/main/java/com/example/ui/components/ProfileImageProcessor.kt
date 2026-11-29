package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.example.domain.util.ValidationUtils
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ProfileImageProcessor {
  private const val TARGET_SIZE_PX = 96
  private const val MAX_DECODE_DIMENSION = 512

  suspend fun encodeAvatarFromUri(context: Context, uri: Uri): Result<String> =
    withContext(Dispatchers.IO) {
      var rawBitmap: Bitmap? = null
      var croppedBitmap: Bitmap? = null
      var scaledBitmap: Bitmap? = null
      try {
        rawBitmap = decodeSampledBitmap(context, uri)
          ?: return@withContext Result.failure(
            IllegalStateException("Could not read the selected image. Please choose another photo.")
          )

        val side = min(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
        val offsetX = ((rawBitmap.width - side) / 2).coerceAtLeast(0)
        val offsetY = ((rawBitmap.height - side) / 2).coerceAtLeast(0)
        croppedBitmap = Bitmap.createBitmap(rawBitmap, offsetX, offsetY, side, side)
        scaledBitmap =
          if (croppedBitmap.width == TARGET_SIZE_PX && croppedBitmap.height == TARGET_SIZE_PX) {
            croppedBitmap
          } else {
            Bitmap.createScaledBitmap(croppedBitmap, TARGET_SIZE_PX, TARGET_SIZE_PX, true)
          }

        val qualities = intArrayOf(82, 70, 58, 45)
        for (quality in qualities) {
          val stream = ByteArrayOutputStream()
          scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
          val bytes = stream.toByteArray()
          val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
          val dataUri = "data:image/jpeg;base64,$base64"
          if (dataUri.length <= ValidationUtils.MAX_PROFILE_IMAGE_LENGTH) {
            return@withContext Result.success(dataUri)
          }
        }

        Result.failure(
          IllegalStateException("Selected image is still too large after compression. Please pick a simpler image.")
        )
      } catch (e: Exception) {
        Result.failure(
          IllegalStateException(e.localizedMessage ?: "Failed to process selected profile image.")
        )
      } finally {
        if (scaledBitmap != null && scaledBitmap !== croppedBitmap && scaledBitmap !== rawBitmap) {
          scaledBitmap.recycle()
        }
        if (croppedBitmap != null && croppedBitmap !== rawBitmap) {
          croppedBitmap.recycle()
        }
        if (rawBitmap != null) {
          rawBitmap.recycle()
        }
      }
    }

  private fun decodeSampledBitmap(context: Context, uri: Uri): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val source = ImageDecoder.createSource(context.contentResolver, uri)
      return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val maxSide = max(info.size.width, info.size.height).coerceAtLeast(1)
        if (maxSide > MAX_DECODE_DIMENSION) {
          val ratio = MAX_DECODE_DIMENSION.toFloat() / maxSide.toFloat()
          decoder.setTargetSize(
            (info.size.width * ratio).toInt().coerceAtLeast(1),
            (info.size.height * ratio).toInt().coerceAtLeast(1),
          )
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      }
    }

    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, boundsOpts)
    }
    var sampleSize = 1
    while (
      boundsOpts.outWidth / sampleSize > MAX_DECODE_DIMENSION ||
        boundsOpts.outHeight / sampleSize > MAX_DECODE_DIMENSION
    ) {
      sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, decodeOpts)
    }
  }
}
