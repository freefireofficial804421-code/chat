package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val docId: String = "",
  val uid: String = "",
  val name: String = "",
  val email: String = "",
  val phoneNumber: String = "",
  val profileImage: String = "",
  val about: String = DEFAULT_ABOUT,
  val publicKey: String = "",
  val keyFingerprint: String = "",
  val keyVersion: Int = 1,
  val discoverableByName: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  companion object {
    const val DEFAULT_ABOUT = "Hey there! I am using WOWO Chat."
  }
}
