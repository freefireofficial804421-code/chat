package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.data.directory.DirectoryService
import com.example.data.firestore.toUserFriendlyFirestoreMessage
import com.example.domain.model.AuthUser
import com.example.domain.repository.AuthCancelledException
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.PhoneVerificationCallbacks
import com.example.domain.repository.UserRepository
import com.example.domain.util.ValidationUtils
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class FirebaseAuthRepository(
  private val auth: FirebaseAuth,
  private val userRepository: UserRepository,
  private val directoryService: DirectoryService? = null,
) : AuthRepository {

  override val authState: Flow<AuthUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
      trySend(firebaseAuth.currentUser?.toAuthUser())
    }
    val idTokenListener = FirebaseAuth.IdTokenListener { firebaseAuth ->
      trySend(firebaseAuth.currentUser?.toAuthUser())
    }
    auth.addAuthStateListener(listener)
    auth.addIdTokenListener(idTokenListener)
    awaitClose {
      auth.removeAuthStateListener(listener)
      auth.removeIdTokenListener(idTokenListener)
    }
  }

  override fun currentUser(): AuthUser? = auth.currentUser?.toAuthUser()

  override suspend fun reloadUser(): Result<AuthUser?> {
    val current = auth.currentUser ?: return Result.success(null)
    return try {
      current.reload().await()
      val refreshed = auth.currentUser?.toAuthUser()
      if (refreshed != null) {
        userRepository.ensureUserProfile(refreshed)
        syncVerifiedDirectoryBestEffort()
      }
      Result.success(refreshed)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(IllegalStateException(mapAuthException(e)))
    }
  }

  override suspend fun attemptSilentGoogleSignIn(context: Context): Result<AuthUser?> {
    val existing = auth.currentUser
    if (existing != null) {
      val authUser = existing.toAuthUser()
      userRepository.ensureUserProfile(authUser)
      return Result.success(authUser)
    }
    return try {
      val clientId = context.getString(R.string.default_web_client_id)
      val googleIdOption =
        GetGoogleIdOption.Builder()
          .setFilterByAuthorizedAccounts(true)
          .setServerClientId(clientId)
          .setAutoSelectEnabled(true)
          .build()
      val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
      val credentialManager = CredentialManager.create(context)
      val cred = credentialManager.getCredential(context, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        val authUser =
          result.user?.toAuthUser() ?: return Result.failure(IllegalStateException("Google user missing"))
        userRepository.ensureUserProfile(authUser)
        syncVerifiedDirectoryBestEffort()
        Result.success(authUser)
      } else {
        Result.success(null)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      Result.success(null)
    }
  }

  override suspend fun signInWithGoogle(activity: Activity, linkToCurrent: Boolean): Result<AuthUser> {
    val clientId =
      try {
        activity.getString(R.string.default_web_client_id)
      } catch (_: Exception) {
        return Result.failure(
          IllegalStateException("Google Sign-In configuration missing: default_web_client_id not found")
        )
      }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
    val credentialManager = CredentialManager.create(activity)

    return try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        val firebaseCred = GoogleAuthProvider.getCredential(token, null)
        authenticateOrLink(firebaseCred, linkToCurrent = linkToCurrent)
      } else {
        Result.failure(IllegalStateException("Unexpected credential type received from Google."))
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: GetCredentialCancellationException) {
      Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
      Result.failure(AuthCancelledException("Sign-in cancelled"))
    } catch (e: Exception) {
      Log.e(TAG, "Google Sign-In failed", e)
      Result.failure(IllegalStateException(mapAuthException(e)))
    }
  }

  override suspend fun signInWithEmail(email: String, password: String): Result<AuthUser> {
    val trimmedEmail = email.trim()
    return try {
      val result = auth.signInWithEmailAndPassword(trimmedEmail, password).await()
      val user =
        result.user?.toAuthUser() ?: return Result.failure(IllegalStateException("User not found"))
      userRepository.ensureUserProfile(user).getOrElse { profileErr ->
        return Result.failure(
          IllegalStateException(
            profileErr.toUserFriendlyFirestoreMessage(
              "Signed in, but could not load your WOWO Chat profile."
            )
          )
        )
      }
      syncVerifiedDirectoryBestEffort()
      Result.success(user)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Email sign-in failed", e)
      Result.failure(IllegalStateException(mapAuthException(e)))
    }
  }

  override suspend fun registerWithEmail(
    name: String,
    email: String,
    password: String,
    linkToCurrent: Boolean,
  ): Result<AuthUser> {
    val trimmedName = name.trim()
    val trimmedEmail = email.trim()
    return try {
      val activeUser = auth.currentUser
      val firebaseUser =
        if (linkToCurrent && activeUser != null) {
          val cred = EmailAuthProvider.getCredential(trimmedEmail, password)
          activeUser.linkWithCredential(cred).await().user ?: activeUser
        } else {
          auth.createUserWithEmailAndPassword(trimmedEmail, password).await().user
        }
          ?: return Result.failure(IllegalStateException("Registration failed. Please try again."))

      if (trimmedName.isNotEmpty() && firebaseUser.displayName.isNullOrBlank()) {
        val profileUpdates = UserProfileChangeRequest.Builder().setDisplayName(trimmedName).build()
        firebaseUser.updateProfile(profileUpdates).await()
        firebaseUser.reload().await()
      }
      if (!linkToCurrent && !firebaseUser.isEmailVerified) {
        try {
          firebaseUser.sendEmailVerification().await()
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.w(TAG, "Best-effort verification email failed: ${e.message}")
        }
      }
      val authUser = (auth.currentUser ?: firebaseUser).toAuthUser()
      userRepository.ensureUserProfile(authUser, fallbackName = trimmedName).getOrElse { profileErr ->
        return Result.failure(
          IllegalStateException(
            profileErr.toUserFriendlyFirestoreMessage(
              "Account created, but could not initialize your WOWO Chat profile."
            )
          )
        )
      }
      syncVerifiedDirectoryBestEffort()
      Result.success(authUser)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Email registration/linking failed", e)
      Result.failure(IllegalStateException(mapAuthException(e)))
    }
  }

  override suspend fun sendEmailVerification(): Result<Unit> {
    val current =
      auth.currentUser ?: return Result.failure(IllegalStateException("Please sign in first."))
    return try {
      current.sendEmailVerification().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(IllegalStateException(mapAuthException(e)))
    }
  }

  override suspend fun sendPasswordReset(email: String): Result<Unit> {
    return try {
      auth.sendPasswordResetEmail(email.trim()).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(IllegalStateException(mapAuthException(e)))
    }
  }

  override fun startPhoneVerification(
    activity: Activity,
    rawPhoneNumber: String,
    resendToken: PhoneAuthProvider.ForceResendingToken?,
    callbacks: PhoneVerificationCallbacks,
  ) {
    val normalizedPhone = ValidationUtils.normalizePhoneNumber(rawPhoneNumber)
    if (!ValidationUtils.isValidPhoneNumber(normalizedPhone)) {
      callbacks.onVerificationFailed(
        "Invalid phone number format. Select your country code and enter a valid mobile number."
      )
      return
    }
    val builder =
      PhoneAuthOptions.newBuilder(auth)
        .setPhoneNumber(normalizedPhone)
        .setTimeout(60L, TimeUnit.SECONDS)
        .setActivity(activity)
        .setCallbacks(
          object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
              callbacks.onVerificationCompleted(credential)
            }

            override fun onVerificationFailed(e: FirebaseException) {
              Log.e(TAG, "Phone verification failed: ${e.message}", e)
              callbacks.onVerificationFailed(mapPhoneAuthException(e))
            }

            override fun onCodeSent(
              verificationId: String,
              token: PhoneAuthProvider.ForceResendingToken,
            ) {
              callbacks.onCodeSent(verificationId, token)
            }

            override fun onCodeAutoRetrievalTimeOut(verificationId: String) {
              callbacks.onCodeAutoRetrievalTimeOut(verificationId)
            }
          }
        )
    if (resendToken != null) {
      builder.setForceResendingToken(resendToken)
    }
    PhoneAuthProvider.verifyPhoneNumber(builder.build())
  }

  override suspend fun verifyPhoneOtp(
    verificationId: String,
    code: String,
    displayName: String?,
    linkToCurrent: Boolean,
  ): Result<AuthUser> {
    val credential = PhoneAuthProvider.getCredential(verificationId, code.trim())
    return signInWithPhoneCredential(credential, displayName, linkToCurrent)
  }

  override suspend fun signInWithPhoneCredential(
    credential: PhoneAuthCredential,
    displayName: String?,
    linkToCurrent: Boolean,
  ): Result<AuthUser> {
    return authenticateOrLink(credential, displayName = displayName, linkToCurrent = linkToCurrent)
  }

  override suspend fun signOut(context: Context) {
    withContext(NonCancellable) {
      try {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w(TAG, "Failed to clear credential state: ${e.message}")
      } finally {
        auth.signOut()
      }
    }
  }

  private suspend fun authenticateOrLink(
    credential: AuthCredential,
    displayName: String? = null,
    linkToCurrent: Boolean = false,
  ): Result<AuthUser> {
    return try {
      val current = auth.currentUser
      val result =
        if (linkToCurrent && current != null) {
          current.linkWithCredential(credential).await()
        } else {
          auth.signInWithCredential(credential).await()
        }
      val firebaseUser =
        result.user ?: return Result.failure(IllegalStateException("Authentication returned no user"))

      val trimmedName = displayName?.trim().orEmpty()
      if (trimmedName.isNotEmpty() && firebaseUser.displayName.isNullOrBlank()) {
        val updates = UserProfileChangeRequest.Builder().setDisplayName(trimmedName).build()
        firebaseUser.updateProfile(updates).await()
        firebaseUser.reload().await()
      }

      val authUser = (auth.currentUser ?: firebaseUser).toAuthUser()
      userRepository
        .ensureUserProfile(authUser, fallbackName = trimmedName.ifBlank { null })
        .getOrElse { profileErr ->
          return Result.failure(
            IllegalStateException(
              profileErr.toUserFriendlyFirestoreMessage(
                "Signed in, but could not sync your WOWO Chat profile."
              )
            )
          )
        }
      syncVerifiedDirectoryBestEffort()
      Result.success(authUser)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Authentication or provider linking failed", e)
      Result.failure(IllegalStateException(mapAuthException(e)))
    }
  }

  private fun FirebaseUser.toAuthUser(): AuthUser =
    AuthUser(
      uid = uid,
      displayName = displayName.orEmpty(),
      email = email.orEmpty(),
      phoneNumber = phoneNumber.orEmpty(),
      photoUrl = photoUrl?.toString().orEmpty(),
      linkedProviders = providerData.map { it.providerId }.filter { it != "firebase" }.toSet(),
      emailVerified = isEmailVerified,
    )

  private fun mapAuthException(e: Exception): String {
    if (e is FirebaseNetworkException) {
      return "Network error. Please check your internet connection and try again."
    }
    if (e is FirebaseAuthWeakPasswordException) {
      return "Password is too weak. Please choose at least 6 characters."
    }
    if (e is FirebaseAuthUserCollisionException) {
      return "This email or phone number already belongs to another WOWO Chat account. Sign in with your existing method or link accounts from Profile."
    }
    if (e is FirebaseAuthInvalidUserException) {
      return "No account found for those credentials. Please register first."
    }
    if (e is FirebaseTooManyRequestsException) {
      return "Too many attempts right now. Please wait a moment and try again."
    }
    if (e is FirebaseAuthInvalidCredentialsException) {
      return when (e.errorCode) {
        "ERROR_INVALID_VERIFICATION_CODE" ->
          "Incorrect 6-digit OTP code. Please verify the SMS code and try again."
        "ERROR_SESSION_EXPIRED" ->
          "This OTP code has expired. Tap Resend OTP to request a new code."
        "ERROR_INVALID_PHONE_NUMBER" ->
          "Invalid mobile number. Select the correct country code and check the digits."
        "ERROR_INVALID_EMAIL" ->
          "Please enter a valid email address."
        "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
          "Incorrect email or password. Please check your credentials or use Forgot password."
        else -> e.localizedMessage ?: "Invalid credentials. Please check your input."
      }
    }
    val rawMessage = e.localizedMessage.orEmpty()
    if (
      rawMessage.contains("17006") ||
        (e is FirebaseAuthException && e.errorCode == "ERROR_OPERATION_NOT_ALLOWED")
    ) {
      return if (rawMessage.contains("17006")) {
        "Firebase rejected this phone/auth request (code 17006). Check Authentication -> Settings -> SMS region policy in Firebase Console, verify SHA-256 is registered for com.aistudio.wowochat, or test with a Firebase Console test phone number."
      } else {
        "This sign-in operation is currently blocked by Firebase project settings (OPERATION_NOT_ALLOWED). Check Sign-in providers and SMS region policy in Firebase Console."
      }
    }
    if (
      rawMessage.contains("Integrity API error", ignoreCase = true) ||
        rawMessage.contains("recaptcha", ignoreCase = true) ||
        rawMessage.contains("BILLING_NOT_ENABLED", ignoreCase = true)
    ) {
      return "App verification (Play Integrity / reCAPTCHA) could not complete. Register SHA-256 in Firebase Console, ensure Chrome/Custom Tabs is available on device, or use a Firebase test phone number."
    }
    if (e is FirebaseAuthException) {
      return when (e.errorCode) {
        "ERROR_MISSING_CLIENT_IDENTIFIER", "ERROR_APP_NOT_AUTHORIZED" ->
          "App verification failed (Play Integrity / SHA-256). Register both SHA-1 & SHA-256 in Firebase Console."
        else -> rawMessage.ifBlank { "Authentication failed. Please try again." }
      }
    }
    return rawMessage.ifBlank { "Authentication failed. Please try again." }
  }

  private fun mapPhoneAuthException(e: FirebaseException): String {
    if (e is FirebaseNetworkException) {
      return "Network unavailable. Check your internet connection before requesting an OTP."
    }
    if (e is FirebaseTooManyRequestsException) {
      return "SMS quota or rate limit reached for this device/number. Wait before retrying or use a Firebase test phone number."
    }
    if (e is FirebaseAuthInvalidCredentialsException) {
      return when (e.errorCode) {
        "ERROR_INVALID_PHONE_NUMBER" ->
          "Invalid mobile number format. Check your selected country code and digits."
        else -> e.localizedMessage ?: "Invalid phone number or verification parameters."
      }
    }
    val rawMessage = e.localizedMessage.orEmpty()
    if (
      rawMessage.contains("17006") ||
        (e is FirebaseAuthException && e.errorCode == "ERROR_OPERATION_NOT_ALLOWED")
    ) {
      return "Firebase rejected the SMS request (code 17006 / OPERATION_NOT_ALLOWED). Check Firebase Console -> Authentication -> Settings -> SMS region policy for this country code, ensure SHA-256 is registered, or test with a Firebase Console test phone number."
    }
    if (
      rawMessage.contains("BILLING_NOT_ENABLED", ignoreCase = true)
    ) {
      return "Real SMS delivery is restricted without Blaze billing (BILLING_NOT_ENABLED). Use a Firebase Console test phone number for emulator/dev testing or upgrade the Firebase billing plan."
    }
    if (
      rawMessage.contains("Integrity API error", ignoreCase = true) ||
        rawMessage.contains("recaptcha", ignoreCase = true) ||
        rawMessage.contains("Chrome", ignoreCase = true)
    ) {
      return "Play Integrity / reCAPTCHA check could not finish on this device. Register SHA-256 in Firebase Console, ensure Chrome is enabled for reCAPTCHA fallback, or use a Firebase test phone number."
    }
    if (e is FirebaseAuthException) {
      return when (e.errorCode) {
        "ERROR_MISSING_CLIENT_IDENTIFIER", "ERROR_APP_NOT_AUTHORIZED" ->
          "Play Integrity / reCAPTCHA verification failed. Register SHA-1 and SHA-256 in Firebase Console for com.aistudio.wowochat."
        "ERROR_QUOTA_EXCEEDED" ->
          "Daily Firebase SMS quota exceeded. Wait before retrying or use configured Firebase test phone numbers."
        else -> rawMessage.ifBlank { "Phone verification failed (${e.errorCode})." }
      }
    }
    return rawMessage.ifBlank {
      "Phone verification could not start. Check SMS region policy, SHA-256, and network connectivity."
    }
  }

  private suspend fun syncVerifiedDirectoryBestEffort() {
    try {
      directoryService?.syncVerifiedDirectory()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.d(TAG, "Deferred verified directory sync: ${e.message}")
    }
  }

  private companion object {
    const val TAG = "Auth"
  }
}
