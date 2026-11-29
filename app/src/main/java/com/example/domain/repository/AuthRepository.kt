package com.example.domain.repository

import android.app.Activity
import android.content.Context
import com.example.domain.model.AuthUser
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.flow.Flow

interface PhoneVerificationCallbacks {
  fun onVerificationCompleted(credential: PhoneAuthCredential)

  fun onVerificationFailed(message: String)

  fun onCodeSent(verificationId: String, resendToken: PhoneAuthProvider.ForceResendingToken?)

  fun onCodeAutoRetrievalTimeOut(verificationId: String) {}
}

class AuthCancelledException(message: String) : Exception(message)

interface AuthRepository {
  val authState: Flow<AuthUser?>

  fun currentUser(): AuthUser?

  suspend fun reloadUser(): Result<AuthUser?>

  suspend fun attemptSilentGoogleSignIn(context: Context): Result<AuthUser?>

  suspend fun signInWithGoogle(activity: Activity, linkToCurrent: Boolean = false): Result<AuthUser>

  suspend fun signInWithEmail(email: String, password: String): Result<AuthUser>

  suspend fun registerWithEmail(
    name: String,
    email: String,
    password: String,
    linkToCurrent: Boolean = false,
  ): Result<AuthUser>

  suspend fun sendEmailVerification(): Result<Unit>

  suspend fun sendPasswordReset(email: String): Result<Unit>

  fun startPhoneVerification(
    activity: Activity,
    rawPhoneNumber: String,
    resendToken: PhoneAuthProvider.ForceResendingToken?,
    callbacks: PhoneVerificationCallbacks,
  )

  suspend fun verifyPhoneOtp(
    verificationId: String,
    code: String,
    displayName: String? = null,
    linkToCurrent: Boolean = false,
  ): Result<AuthUser>

  suspend fun signInWithPhoneCredential(
    credential: PhoneAuthCredential,
    displayName: String? = null,
    linkToCurrent: Boolean = false,
  ): Result<AuthUser>

  suspend fun signOut(context: Context)
}
