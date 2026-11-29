package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Non-PII public identity & E2EE key profile stored in /public_profiles/{uid}.
 * Never includes private PII such as email addresses or phone numbers.
 */
@Keep
@IgnoreExtraProperties
data class PublicProfile(
  @DocumentId val docId: String = "",
  val uid: String = "",
  val name: String = "",
  val nameLower: String = "",
  val profileImage: String = "",
  val about: String = UserProfile.DEFAULT_ABOUT,
  val publicKey: String = "",
  val keyFingerprint: String = "",
  val keyVersion: Int = 1,
  val discoverableByName: Boolean = false,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toUserProfile(): UserProfile =
    UserProfile(
      docId = docId,
      uid = uid.ifBlank { docId },
      name = name,
      email = "",
      phoneNumber = "",
      profileImage = profileImage,
      about = about.ifBlank { UserProfile.DEFAULT_ABOUT },
      publicKey = publicKey,
      keyFingerprint = keyFingerprint,
      keyVersion = keyVersion,
      discoverableByName = discoverableByName,
      updatedAt = updatedAt,
    )
}

data class DeviceContact(
  val contactId: String,
  val displayName: String,
  val rawPhone: String,
  val normalizedPhone: String,
)

data class MatchedContact(
  val contactName: String,
  val normalizedPhone: String,
  val profile: PublicProfile,
)

sealed interface DirectoryCallOutcome<out T> {
  data class Success<T>(val data: T) : DirectoryCallOutcome<T>

  data class BackendUnavailable(val message: String) : DirectoryCallOutcome<Nothing>

  data class RateLimited(val message: String) : DirectoryCallOutcome<Nothing>

  data class Error(val message: String) : DirectoryCallOutcome<Nothing>
}
