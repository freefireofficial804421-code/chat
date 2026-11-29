package com.example.data.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import android.util.Log
import com.example.domain.model.LiveLocationPoint
import com.example.domain.model.UserProfile
import com.example.domain.repository.ChatRepository
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ActiveLiveSessionInfo(
  val chatId: String,
  val senderUid: String,
  val expiresAtMs: Long,
)

class LiveLocationManager(
  context: Context,
  private val chatRepository: ChatRepository,
) {
  private val appContext = context.applicationContext
  private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private data class RunningSession(
    val chatId: String,
    val senderUid: String,
    val expiresAtMs: Long,
    val callback: LocationCallback,
    val expiryJob: Job,
  )

  private val runningSessions = ConcurrentHashMap<String, RunningSession>()
  private val _activeSessions = MutableStateFlow<Map<String, ActiveLiveSessionInfo>>(emptyMap())
  val activeSessions: StateFlow<Map<String, ActiveLiveSessionInfo>> = _activeSessions.asStateFlow()

  @SuppressLint("MissingPermission")
  suspend fun fetchCurrentLocation(): Result<LiveLocationPoint> =
    withContext(Dispatchers.IO) {
      runCatching {
        val tokenSource = CancellationTokenSource()
        val currentLoc =
          withTimeoutOrNull(12_000L) {
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token).await()
          } ?: fusedClient.lastLocation.await()
            ?: throw IllegalStateException(
              "Unable to determine your GPS location. Please enable device Location/GPS and try again."
            )

        val address = resolveAddress(currentLoc.latitude, currentLoc.longitude)
        LiveLocationPoint(
          latitude = currentLoc.latitude,
          longitude = currentLoc.longitude,
          accuracyMeters = currentLoc.accuracy,
          updatedAtMs = System.currentTimeMillis(),
          address = address,
        )
      }
    }

  @SuppressLint("MissingPermission")
  fun startLiveSession(
    chatId: String,
    sender: UserProfile,
    receiver: UserProfile,
    durationMinutes: Int,
    initialPoint: LiveLocationPoint,
  ): Long {
    stopSessionInternal(chatId = chatId, currentUserId = sender.uid, notifyServer = false)

    val expiresAtMs = System.currentTimeMillis() + durationMinutes.coerceIn(5, 480) * 60_000L

    val request =
      LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 8_000L)
        .setMinUpdateIntervalMillis(5_000L)
        .setMaxUpdateDelayMillis(12_000L)
        .build()

    val callback =
      object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
          val location: Location = result.lastLocation ?: return
          val nowMs = System.currentTimeMillis()
          if (nowMs >= expiresAtMs) {
            scope.launch {
              stopLiveSession(chatId, sender.uid)
            }
            return
          }
          scope.launch {
            val point =
              LiveLocationPoint(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy,
                updatedAtMs = nowMs,
                address = initialPoint.address,
              )
            chatRepository.publishLiveLocation(
              chatId = chatId,
              sender = sender,
              receiver = receiver,
              point = point,
              expiresAtMs = expiresAtMs,
            )
          }
        }
      }

    try {
      fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
    } catch (e: Exception) {
      Log.w(TAG, "Unable to register continuous location updates", e)
    }

    val expiryJob =
      scope.launch {
        val waitMs = (expiresAtMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
        delay(waitMs)
        stopLiveSession(chatId, sender.uid)
      }

    runningSessions[chatId] =
      RunningSession(
        chatId = chatId,
        senderUid = sender.uid,
        expiresAtMs = expiresAtMs,
        callback = callback,
        expiryJob = expiryJob,
      )
    _activeSessions.update { map ->
      map + (chatId to ActiveLiveSessionInfo(chatId, sender.uid, expiresAtMs))
    }
    return expiresAtMs
  }

  suspend fun stopLiveSession(chatId: String, currentUserId: String): Result<Unit> {
    return stopSessionInternal(chatId = chatId, currentUserId = currentUserId, notifyServer = true)
  }

  private fun stopSessionInternal(
    chatId: String,
    currentUserId: String,
    notifyServer: Boolean,
  ): Result<Unit> {
    runningSessions.remove(chatId)?.let { session ->
      session.expiryJob.cancel()
      try {
        fusedClient.removeLocationUpdates(session.callback)
      } catch (_: Exception) {
      }
    }
    _activeSessions.update { it - chatId }

    if (notifyServer) {
      scope.launch {
        chatRepository.stopLiveLocation(chatId = chatId, currentUserId = currentUserId)
      }
    }
    return Result.success(Unit)
  }

  @Suppress("DEPRECATION")
  private suspend fun resolveAddress(lat: Double, lng: Double): String {
    if (!Geocoder.isPresent()) return ""
    return runCatching {
      val geocoder = Geocoder(appContext, Locale.getDefault())
      val addresses =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          suspendCancellableCoroutine { cont ->
            geocoder.getFromLocation(lat, lng, 1) { list ->
              if (cont.isActive) cont.resumeWith(Result.success(list))
            }
          }
        } else {
          geocoder.getFromLocation(lat, lng, 1).orEmpty()
        }
      val first = addresses.firstOrNull() ?: return@runCatching ""
      listOfNotNull(
          first.featureName?.takeIf { it.isNotBlank() && it != first.subThoroughfare },
          first.thoroughfare,
          first.subLocality,
          first.locality,
          first.adminArea,
        )
        .distinct()
        .take(3)
        .joinToString(", ")
    }.getOrDefault("")
  }

  private companion object {
    const val TAG = "LiveLocationManager"
  }
}
