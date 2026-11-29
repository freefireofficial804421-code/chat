package com.example.domain.model

enum class AuthMethodTab {
  EMAIL,
  PHONE,
  GOOGLE,
}

data class AuthUser(
  val uid: String,
  val displayName: String,
  val email: String,
  val phoneNumber: String,
  val photoUrl: String,
  val linkedProviders: Set<String>,
  val emailVerified: Boolean = false,
)

sealed interface PhoneVerificationState {
  data object Idle : PhoneVerificationState

  data object SendingCode : PhoneVerificationState

  data class CodeSent(
    val verificationId: String,
    val phoneNumber: String,
    val resendSecondsRemaining: Int,
    val autoRetrievalTimedOut: Boolean = false,
    val canResend: Boolean = resendSecondsRemaining == 0,
  ) : PhoneVerificationState

  data object Verifying : PhoneVerificationState

  data class Error(
    val message: String,
    val verificationId: String? = null,
    val phoneNumber: String = "",
    val resendSecondsRemaining: Int = 0,
  ) : PhoneVerificationState
}
