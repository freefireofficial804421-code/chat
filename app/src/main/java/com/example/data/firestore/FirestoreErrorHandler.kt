package com.example.data.firestore

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write"),
}

fun handleFirestoreError(
  exception: Throwable,
  operationType: OperationType,
  path: String?,
  auth: FirebaseAuth = FirebaseAuth.getInstance(),
): String {
  val causes = generateSequence(exception) { it.cause }
  val rootError =
    causes.firstOrNull { it is FirebaseFirestoreException }
      ?: causes.firstOrNull { it !is CancellationException }
      ?: exception

  val currentUser = auth.currentUser
  val providerInfoList =
    currentUser?.providerData?.map { provider ->
      JSONObject().apply {
        put("providerId", provider.providerId)
        put("email", provider.email)
      }
    } ?: emptyList()

  val authInfoJson =
    JSONObject().apply {
      put("userId", currentUser?.uid)
      put("email", currentUser?.email)
      put("emailVerified", currentUser?.isEmailVerified)
      put("tenantId", currentUser?.tenantId)
      put("providerInfo", JSONArray(providerInfoList))
    }

  val errorInfoJson =
    JSONObject().apply {
      put("error", rootError.message ?: rootError.toString())
      put("operationType", operationType.value)
      put("path", path)
      put("authInfo", authInfoJson)
    }

  val jsonString = errorInfoJson.toString()
  Log.e("FirestoreError", "Firestore Error: $jsonString")
  return jsonString
}

fun Throwable.toUserFriendlyFirestoreMessage(fallback: String): String {
  val firestoreEx =
    generateSequence(this) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
  return when (firestoreEx?.code) {
    FirebaseFirestoreException.Code.PERMISSION_DENIED ->
      "$fallback (Permission denied — ensure you are signed in and Firestore rules are up to date.)"
    FirebaseFirestoreException.Code.UNAVAILABLE ->
      "Network unavailable. Please check your connection and try again."
    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
      "Daily database quota exceeded. Please try again later."
    else -> firestoreEx?.localizedMessage ?: localizedMessage ?: fallback
  }
}
