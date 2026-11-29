package com.example.data.directory

import android.content.Context
import android.util.Log
import com.example.domain.model.CountryCodes
import com.example.domain.model.DirectoryCallOutcome
import com.example.domain.model.MatchedContact
import com.example.domain.model.PublicProfile
import com.google.firebase.auth.FirebaseAuth
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

interface DirectoryService {
  suspend fun syncVerifiedDirectory(): DirectoryCallOutcome<Unit>

  suspend fun unlinkDirectoryEntry(type: String): DirectoryCallOutcome<Unit>

  suspend fun matchPhoneContacts(
    normalizedPhones: List<String>,
    defaultDialCode: String = CountryCodes.DEFAULT.dialCode,
  ): DirectoryCallOutcome<List<MatchedContact>>

  suspend fun lookupExactUser(
    query: String,
    defaultDialCode: String = CountryCodes.DEFAULT.dialCode,
  ): DirectoryCallOutcome<PublicProfile?>
}

/**
 * Calls server-side HMAC-SHA256 Cloud Functions (Auth + App Check + Rate Limiting).
 * Never computes or stores directory HMAC secrets in the Android client.
 */
class CloudFunctionsDirectoryService(
  private val context: Context,
  private val auth: FirebaseAuth,
) : DirectoryService {

  private val projectId: String by lazy {
    val resId = context.resources.getIdentifier("project_id", "string", context.packageName)
    if (resId != 0) context.getString(resId) else ""
  }

  override suspend fun syncVerifiedDirectory(): DirectoryCallOutcome<Unit> {
    return when (val res = callFunction("syncVerifiedDirectory", JSONObject())) {
      is DirectoryCallOutcome.Success -> DirectoryCallOutcome.Success(Unit)
      is DirectoryCallOutcome.BackendUnavailable -> res
      is DirectoryCallOutcome.RateLimited -> res
      is DirectoryCallOutcome.Error -> res
    }
  }

  override suspend fun unlinkDirectoryEntry(type: String): DirectoryCallOutcome<Unit> {
    val payload = JSONObject().put("type", type)
    return when (val res = callFunction("unlinkDirectoryEntry", payload)) {
      is DirectoryCallOutcome.Success -> DirectoryCallOutcome.Success(Unit)
      is DirectoryCallOutcome.BackendUnavailable -> res
      is DirectoryCallOutcome.RateLimited -> res
      is DirectoryCallOutcome.Error -> res
    }
  }

  override suspend fun matchPhoneContacts(
    normalizedPhones: List<String>,
    defaultDialCode: String,
  ): DirectoryCallOutcome<List<MatchedContact>> {
    if (normalizedPhones.isEmpty()) return DirectoryCallOutcome.Success(emptyList())
    val aggregated = mutableListOf<MatchedContact>()

    for (chunk in normalizedPhones.distinct().chunked(MAX_BATCH_SIZE)) {
      val payload =
        JSONObject()
          .put("phoneNumbers", JSONArray(chunk))
          .put("defaultDialCode", defaultDialCode)

      when (val outcome = callFunction("matchPhoneContacts", payload)) {
        is DirectoryCallOutcome.Success -> {
          val matchesArray = outcome.data.optJSONArray("matches") ?: JSONArray()
          for (i in 0 until matchesArray.length()) {
            val item = matchesArray.optJSONObject(i) ?: continue
            val phone = item.optString("phone")
            val profileJson = item.optJSONObject("profile") ?: continue
            val profile = parsePublicProfile(profileJson) ?: continue
            aggregated +=
              MatchedContact(
                contactName = profile.name,
                normalizedPhone = phone,
                profile = profile,
              )
          }
        }
        is DirectoryCallOutcome.BackendUnavailable -> return outcome
        is DirectoryCallOutcome.RateLimited -> return outcome
        is DirectoryCallOutcome.Error -> return outcome
      }
    }
    return DirectoryCallOutcome.Success(aggregated)
  }

  override suspend fun lookupExactUser(
    query: String,
    defaultDialCode: String,
  ): DirectoryCallOutcome<PublicProfile?> {
    val payload = JSONObject().put("query", query.trim()).put("defaultDialCode", defaultDialCode)
    return when (val outcome = callFunction("lookupExactUser", payload)) {
      is DirectoryCallOutcome.Success -> {
        val profileJson = outcome.data.optJSONObject("profile")
        DirectoryCallOutcome.Success(profileJson?.let(::parsePublicProfile))
      }
      is DirectoryCallOutcome.BackendUnavailable -> outcome
      is DirectoryCallOutcome.RateLimited -> outcome
      is DirectoryCallOutcome.Error -> outcome
    }
  }

  private suspend fun callFunction(
    functionName: String,
    dataPayload: JSONObject,
  ): DirectoryCallOutcome<JSONObject> =
    withContext(Dispatchers.IO) {
      val currentUser =
        auth.currentUser
          ?: return@withContext DirectoryCallOutcome.Error("Please sign in first.")
      if (projectId.isBlank()) {
        return@withContext DirectoryCallOutcome.BackendUnavailable(
          "Firebase project ID not configured for Cloud Functions."
        )
      }
      return@withContext try {
        val idToken = currentUser.getIdToken(false).await()?.token.orEmpty()
        if (idToken.isBlank()) {
          return@withContext DirectoryCallOutcome.Error("Authentication token unavailable.")
        }

        val endpoint = URL("https://$REGION-$projectId.cloudfunctions.net/$functionName")
        val conn =
          (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $idToken")
          }

        try {
          val envelope = JSONObject().put("data", dataPayload).toString()
          conn.outputStream.use { os -> os.write(envelope.toByteArray(Charsets.UTF_8)) }

          val code = conn.responseCode
          val stream = if (code in 200..299) conn.inputStream else conn.errorStream
          val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

          if (code in 200..299) {
            val root = JSONObject(responseBody)
            val result = root.optJSONObject("result") ?: root.optJSONObject("data") ?: JSONObject()
            DirectoryCallOutcome.Success(result)
          } else {
            mapHttpFailure(code, responseBody)
          }
        } finally {
          conn.disconnect()
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: IOException) {
        Log.w(TAG, "Cloud Function $functionName unreachable: ${e.message}")
        DirectoryCallOutcome.BackendUnavailable(
          "Private HMAC directory service is unavailable right now. Deploy Firebase Cloud Functions (Blaze plan + App Check + Secret Manager) to enable exact phone/email matching."
        )
      } catch (e: Exception) {
        Log.w(TAG, "Cloud Function $functionName failed", e)
        DirectoryCallOutcome.Error(e.localizedMessage ?: "Directory lookup failed.")
      }
    }

  private fun mapHttpFailure(code: Int, body: String): DirectoryCallOutcome<Nothing> {
    val parsedError =
      try {
        JSONObject(body).optJSONObject("error")
      } catch (_: Exception) {
        null
      }
    val status = parsedError?.optString("status").orEmpty()
    val message = parsedError?.optString("message").orEmpty()

    return when {
      code == 404 || status == "NOT_FOUND" || status == "FAILED_PRECONDITION" ->
        DirectoryCallOutcome.BackendUnavailable(
          "Private HMAC directory backend is not deployed yet. Deploy /functions with DIRECTORY_HMAC_SECRET and App Check enabled."
        )
      code == 429 || status == "RESOURCE_EXHAUSTED" ->
        DirectoryCallOutcome.RateLimited(
          message.ifBlank { "Too many lookup requests. Please wait a few minutes." }
        )
      code == 401 || code == 403 || status == "UNAUTHENTICATED" || status == "PERMISSION_DENIED" ->
        DirectoryCallOutcome.BackendUnavailable(
          message.ifBlank {
            "App Check / Play Integrity verification required by the directory backend."
          }
        )
      else ->
        DirectoryCallOutcome.Error(
          message.ifBlank { "Directory request failed (HTTP $code)." }
        )
    }
  }

  private fun parsePublicProfile(json: JSONObject): PublicProfile? {
    val uid = json.optString("uid").trim()
    if (uid.isBlank()) return null
    val name = json.optString("name").trim().ifBlank { "WOWO User" }
    return PublicProfile(
      docId = uid,
      uid = uid,
      name = name,
      nameLower = name.lowercase(),
      profileImage = json.optString("profileImage"),
      about = json.optString("about"),
      publicKey = json.optString("publicKey"),
      keyFingerprint = json.optString("keyFingerprint"),
      keyVersion = json.optInt("keyVersion", 1),
      discoverableByName = json.optBoolean("discoverableByName", false),
    )
  }

  private companion object {
    const val TAG = "DirectoryApi"
    const val REGION = "us-central1"
    const val MAX_BATCH_SIZE = 250
  }
}
