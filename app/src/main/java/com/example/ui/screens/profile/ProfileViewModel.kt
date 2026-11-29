package com.example.ui.screens.profile

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.toUserFriendlyFirestoreMessage
import com.example.domain.model.AuthUser
import com.example.domain.model.CountryCode
import com.example.domain.model.CountryCodes
import com.example.domain.model.PhoneVerificationState
import com.example.domain.model.UserProfile
import com.example.domain.repository.AuthCancelledException
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.PhoneVerificationCallbacks
import com.example.domain.repository.UserRepository
import com.example.domain.util.ValidationUtils
import com.example.ui.components.ProfileImageProcessor
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileActionState(
  val isSavingProfile: Boolean = false,
  val isUpdatingPhoto: Boolean = false,
  val isLinkingProvider: Boolean = false,
  val selectedCountry: CountryCode = CountryCodes.DEFAULT,
  val phoneLinkState: PhoneVerificationState = PhoneVerificationState.Idle,
  val dialogErrorMessage: String? = null,
  val linkSuccessCount: Int = 0,
  val statusMessage: String? = null,
  val errorMessage: String? = null,
)

class ProfileViewModel(
  private val authRepository: AuthRepository,
  private val userRepository: UserRepository,
  val currentUserId: String,
) : ViewModel() {

  private val _actionState = MutableStateFlow(ProfileActionState())
  val actionState: StateFlow<ProfileActionState> = _actionState.asStateFlow()

  val authUser: StateFlow<AuthUser?> =
    authRepository.authState.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = authRepository.currentUser(),
    )

  val userProfile: StateFlow<UserProfile?> =
    userRepository
      .observeCurrentUser(currentUserId)
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Error observing user profile", firestoreError ?: error)
        emit(null)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null,
      )

  private var phoneResendToken: PhoneAuthProvider.ForceResendingToken? = null
  private var phoneCooldownJob: Job? = null

  fun refreshAuthUser() {
    viewModelScope.launch {
      authRepository.reloadUser()
    }
  }

  fun clearMessages() {
    _actionState.update {
      it.copy(statusMessage = null, errorMessage = null, dialogErrorMessage = null)
    }
  }

  fun onCountrySelected(country: CountryCode) {
    _actionState.update { it.copy(selectedCountry = country, dialogErrorMessage = null) }
  }

  fun reportMissingActivity(action: String) {
    _actionState.update {
      it.copy(errorMessage = "Unable to launch $action from this context. Please reopen the app and try again.")
    }
  }

  fun uploadProfilePhoto(context: Context, uri: Uri) {
    if (_actionState.value.isUpdatingPhoto) return
    viewModelScope.launch {
      _actionState.update {
        it.copy(isUpdatingPhoto = true, statusMessage = null, errorMessage = null)
      }
      val encodedResult = ProfileImageProcessor.encodeAvatarFromUri(context, uri)
      val dataUri =
        encodedResult.getOrElse { err ->
          _actionState.update {
            it.copy(
              isUpdatingPhoto = false,
              errorMessage = err.message ?: "Failed to prepare profile picture.",
            )
          }
          return@launch
        }
      userRepository.updateProfileImage(currentUserId, dataUri).fold(
        onSuccess = {
          _actionState.update {
            it.copy(isUpdatingPhoto = false, statusMessage = "Profile picture updated.")
          }
        },
        onFailure = { err ->
          _actionState.update {
            it.copy(
              isUpdatingPhoto = false,
              errorMessage =
                err.toUserFriendlyFirestoreMessage("Could not save profile picture."),
            )
          }
        },
      )
    }
  }

  fun removeProfilePhoto() {
    if (_actionState.value.isUpdatingPhoto) return
    viewModelScope.launch {
      _actionState.update {
        it.copy(isUpdatingPhoto = true, statusMessage = null, errorMessage = null)
      }
      userRepository.updateProfileImage(currentUserId, "").fold(
        onSuccess = {
          _actionState.update {
            it.copy(isUpdatingPhoto = false, statusMessage = "Profile picture removed.")
          }
        },
        onFailure = { err ->
          _actionState.update {
            it.copy(
              isUpdatingPhoto = false,
              errorMessage =
                err.toUserFriendlyFirestoreMessage("Could not remove profile picture."),
            )
          }
        },
      )
    }
  }

  fun updateDisplayName(newName: String) {
    val trimmed = newName.trim()
    if (!ValidationUtils.isValidName(trimmed)) {
      _actionState.update { it.copy(errorMessage = "Name must be 1–60 characters.") }
      return
    }
    viewModelScope.launch {
      _actionState.update {
        it.copy(isSavingProfile = true, statusMessage = null, errorMessage = null)
      }
      userRepository.updateProfileName(currentUserId, trimmed).fold(
        onSuccess = {
          _actionState.update {
            it.copy(isSavingProfile = false, statusMessage = "Profile name updated.")
          }
        },
        onFailure = { err ->
          _actionState.update {
            it.copy(
              isSavingProfile = false,
              errorMessage = err.toUserFriendlyFirestoreMessage("Could not update profile name."),
            )
          }
        },
      )
    }
  }

  fun updateAbout(newAbout: String) {
    val trimmed = newAbout.trim()
    if (!ValidationUtils.isValidAbout(trimmed)) {
      _actionState.update {
        it.copy(errorMessage = "About bio must be ${ValidationUtils.MAX_ABOUT_LENGTH} characters or less.")
      }
      return
    }
    viewModelScope.launch {
      _actionState.update {
        it.copy(isSavingProfile = true, statusMessage = null, errorMessage = null)
      }
      userRepository.updateProfileAbout(currentUserId, trimmed).fold(
        onSuccess = {
          _actionState.update {
            it.copy(isSavingProfile = false, statusMessage = "About bio updated.")
          }
        },
        onFailure = { err ->
          _actionState.update {
            it.copy(
              isSavingProfile = false,
              errorMessage = err.toUserFriendlyFirestoreMessage("Could not update About bio."),
            )
          }
        },
      )
    }
  }

  fun toggleDiscoverableByName(discoverable: Boolean) {
    viewModelScope.launch {
      _actionState.update {
        it.copy(isSavingProfile = true, statusMessage = null, errorMessage = null)
      }
      userRepository.updateDiscoverableByName(currentUserId, discoverable).fold(
        onSuccess = {
          _actionState.update {
            it.copy(
              isSavingProfile = false,
              statusMessage =
                if (discoverable) {
                  "Display-name discovery enabled. Others can find your public profile by name."
                } else {
                  "Display-name discovery turned off. You can still be reached via exact verified lookup."
                },
            )
          }
        },
        onFailure = { err ->
          _actionState.update {
            it.copy(
              isSavingProfile = false,
              errorMessage =
                err.toUserFriendlyFirestoreMessage("Could not update discovery privacy setting."),
            )
          }
        },
      )
    }
  }

  fun sendEmailVerification() {
    viewModelScope.launch {
      _actionState.update { it.copy(statusMessage = null, errorMessage = null) }
      authRepository.sendEmailVerification().fold(
        onSuccess = {
          _actionState.update {
            it.copy(statusMessage = "Verification link sent to your email address.")
          }
        },
        onFailure = { err ->
          _actionState.update {
            it.copy(errorMessage = err.message ?: "Could not send verification email.")
          }
        },
      )
    }
  }

  fun linkGoogleAccount(activity: Activity) {
    if (_actionState.value.isLinkingProvider) return
    viewModelScope.launch {
      _actionState.update {
        it.copy(isLinkingProvider = true, statusMessage = null, errorMessage = null)
      }
      authRepository.signInWithGoogle(activity, linkToCurrent = true).fold(
        onSuccess = {
          _actionState.update {
            it.copy(
              isLinkingProvider = false,
              statusMessage = "Google account linked successfully.",
            )
          }
        },
        onFailure = { err ->
          if (err is AuthCancelledException) {
            _actionState.update { it.copy(isLinkingProvider = false) }
          } else {
            _actionState.update {
              it.copy(
                isLinkingProvider = false,
                errorMessage = err.message ?: "Could not link Google account.",
              )
            }
          }
        },
      )
    }
  }

  fun linkEmailPassword(email: String, password: String) {
    if (_actionState.value.isLinkingProvider) return
    if (!ValidationUtils.isValidEmail(email)) {
      _actionState.update { it.copy(dialogErrorMessage = "Enter a valid email address.") }
      return
    }
    if (!ValidationUtils.isValidPassword(password)) {
      _actionState.update { it.copy(dialogErrorMessage = "Password must be at least 6 characters.") }
      return
    }
    val currentName = userProfile.value?.name ?: authUser.value?.displayName.orEmpty()
    viewModelScope.launch {
      _actionState.update {
        it.copy(
          isLinkingProvider = true,
          dialogErrorMessage = null,
          statusMessage = null,
          errorMessage = null,
        )
      }
      authRepository
        .registerWithEmail(
          name = currentName,
          email = email,
          password = password,
          linkToCurrent = true,
        )
        .fold(
          onSuccess = {
            _actionState.update {
              it.copy(
                isLinkingProvider = false,
                dialogErrorMessage = null,
                linkSuccessCount = it.linkSuccessCount + 1,
                statusMessage = "Email & Password linked to your account.",
              )
            }
          },
          onFailure = { err ->
            _actionState.update {
              it.copy(
                isLinkingProvider = false,
                dialogErrorMessage = err.message ?: "Could not link Email & Password.",
              )
            }
          },
        )
    }
  }

  fun startPhoneLink(activity: Activity, rawPhone: String, isResend: Boolean = false) {
    val currentPhoneState = _actionState.value.phoneLinkState
    if (
      currentPhoneState is PhoneVerificationState.SendingCode ||
        currentPhoneState is PhoneVerificationState.Verifying
    ) {
      return
    }
    val previousCodeSent = currentPhoneState as? PhoneVerificationState.CodeSent
    val dialCode = _actionState.value.selectedCountry.dialCode
    val normalized = ValidationUtils.normalizePhoneNumber(rawPhone, dialCode)
    if (!ValidationUtils.isValidPhoneNumber(rawPhone, dialCode)) {
      _actionState.update {
        it.copy(
          dialogErrorMessage =
            if (dialCode == "+91") "Enter a valid 10-digit mobile number for +91."
            else "Enter a valid mobile number for ${_actionState.value.selectedCountry.name} ($dialCode)."
        )
      }
      return
    }
    _actionState.update {
      it.copy(
        phoneLinkState = PhoneVerificationState.SendingCode,
        dialogErrorMessage = null,
        errorMessage = null,
        statusMessage = null,
      )
    }
    authRepository.startPhoneVerification(
      activity = activity,
      rawPhoneNumber = normalized,
      resendToken = if (isResend) phoneResendToken else null,
      callbacks =
        object : PhoneVerificationCallbacks {
          override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            viewModelScope.launch {
              _actionState.update { it.copy(phoneLinkState = PhoneVerificationState.Verifying) }
              authRepository.signInWithPhoneCredential(credential, linkToCurrent = true).fold(
                onSuccess = {
                  phoneCooldownJob?.cancel()
                  _actionState.update {
                    it.copy(
                      phoneLinkState = PhoneVerificationState.Idle,
                      dialogErrorMessage = null,
                      linkSuccessCount = it.linkSuccessCount + 1,
                      statusMessage = "Mobile number linked successfully.",
                    )
                  }
                },
                onFailure = { err ->
                  _actionState.update {
                    it.copy(
                      phoneLinkState = PhoneVerificationState.Idle,
                      dialogErrorMessage = err.message ?: "Failed to link phone number.",
                    )
                  }
                },
              )
            }
          }

          override fun onVerificationFailed(message: String) {
            phoneCooldownJob?.cancel()
            _actionState.update {
              it.copy(
                phoneLinkState =
                  PhoneVerificationState.Error(
                    message = message,
                    verificationId = previousCodeSent?.verificationId,
                    phoneNumber = previousCodeSent?.phoneNumber.orEmpty(),
                    resendSecondsRemaining = 0,
                  ),
                dialogErrorMessage = message,
              )
            }
          }

          override fun onCodeSent(
            verificationId: String,
            resendToken: PhoneAuthProvider.ForceResendingToken?,
          ) {
            phoneResendToken = resendToken
            startPhoneLinkCooldown(verificationId, normalized)
          }

          override fun onCodeAutoRetrievalTimeOut(verificationId: String) {
            _actionState.update { current ->
              val sent = current.phoneLinkState as? PhoneVerificationState.CodeSent
              if (sent != null && sent.verificationId == verificationId) {
                current.copy(phoneLinkState = sent.copy(autoRetrievalTimedOut = true))
              } else {
                current
              }
            }
          }
        },
    )
  }

  fun verifyPhoneLinkOtp(code: String) {
    val phoneState = _actionState.value.phoneLinkState
    if (phoneState is PhoneVerificationState.Verifying) return
    val codeSent = phoneState as? PhoneVerificationState.CodeSent
    val errState = phoneState as? PhoneVerificationState.Error
    val verificationId = codeSent?.verificationId ?: errState?.verificationId ?: return
    val activePhone = codeSent?.phoneNumber ?: errState?.phoneNumber.orEmpty()
    val remainingSec = codeSent?.resendSecondsRemaining ?: errState?.resendSecondsRemaining ?: 0

    if (!ValidationUtils.isValidOtp(code)) {
      _actionState.update { it.copy(dialogErrorMessage = "Enter the 6-digit OTP code.") }
      return
    }
    viewModelScope.launch {
      _actionState.update {
        it.copy(phoneLinkState = PhoneVerificationState.Verifying, dialogErrorMessage = null)
      }
      authRepository.verifyPhoneOtp(verificationId, code, linkToCurrent = true).fold(
        onSuccess = {
          phoneCooldownJob?.cancel()
          _actionState.update {
            it.copy(
              phoneLinkState = PhoneVerificationState.Idle,
              dialogErrorMessage = null,
              linkSuccessCount = it.linkSuccessCount + 1,
              statusMessage = "Mobile number linked to your account.",
            )
          }
        },
        onFailure = { err ->
          _actionState.update {
            it.copy(
              phoneLinkState =
                PhoneVerificationState.CodeSent(
                  verificationId = verificationId,
                  phoneNumber = activePhone,
                  resendSecondsRemaining = remainingSec,
                ),
              dialogErrorMessage = err.message ?: "Invalid or expired OTP code.",
            )
          }
        },
      )
    }
  }

  fun resetPhoneLinkState() {
    phoneCooldownJob?.cancel()
    phoneResendToken = null
    _actionState.update {
      it.copy(
        phoneLinkState = PhoneVerificationState.Idle,
        dialogErrorMessage = null,
      )
    }
  }

  fun signOut(context: Context) {
    viewModelScope.launch { authRepository.signOut(context) }
  }

  private fun startPhoneLinkCooldown(verificationId: String, phoneNumber: String) {
    phoneCooldownJob?.cancel()
    phoneCooldownJob =
      viewModelScope.launch {
        for (sec in 60 downTo 0) {
          _actionState.update { current ->
            if (current.phoneLinkState is PhoneVerificationState.Verifying) {
              current
            } else {
              val timedOut =
                (current.phoneLinkState as? PhoneVerificationState.CodeSent)?.autoRetrievalTimedOut
                  ?: false
              current.copy(
                phoneLinkState =
                  PhoneVerificationState.CodeSent(
                    verificationId = verificationId,
                    phoneNumber = phoneNumber,
                    resendSecondsRemaining = sec,
                    autoRetrievalTimedOut = timedOut,
                  )
              )
            }
          }
          if (sec > 0) delay(1000L)
        }
      }
  }

  override fun onCleared() {
    super.onCleared()
    phoneCooldownJob?.cancel()
  }

  private companion object {
    const val TAG = "ProfileVM"
  }
}
